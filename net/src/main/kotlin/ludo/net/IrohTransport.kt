package ludo.net

import computer.iroh.Endpoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor

/**
 * What the host's and the guest's side of the network have in common: an
 * endpoint that runs between [connect] and [pause], and its [status].
 *
 * Runs on the JVM and on Android alike. On Android the app must call
 * `IrohAndroid.installAndroidContext` before the first [connect].
 */
abstract class IrohTransport internal constructor(
    private val secretKey: ByteArray,
    /** Where listener callbacks run, for example the main thread. */
    protected val callbacks: Executor,
    protected val log: (String) -> Unit,
) {
    protected val mutableStatus = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = mutableStatus

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runLock = lockFor(secretKey)
    private val controlLock = Any()
    private var runJob: Job? = null

    @Volatile
    private var endpoint: Endpoint? = null

    @Volatile
    protected var closed = false
        private set

    /** Serve or dial until cancelled. True asks to go on with a fresh endpoint. */
    internal abstract suspend fun serve(ep: Endpoint): Boolean

    /** Hang up every line once its queue is empty, and wait for that. */
    protected abstract suspend fun finishLines()

    open fun connect() {
        synchronized(controlLock) {
            if (closed || runJob?.isActive == true) return
            runJob = scope.launch { run() }
        }
    }

    /**
     * Drop every connection and shut the endpoint down, keeping this object
     * usable. Android tears sockets down in the background, so the app calls
     * this when it leaves the foreground and [connect] when it returns.
     */
    fun pause() {
        synchronized(controlLock) {
            if (closed) return
            runJob?.cancel()
            runJob = null
        }
    }

    /** Tell iroh the device changed networks. Android does not tell native code. */
    fun networkChanged() {
        val ep = endpoint ?: return
        scope.launch {
            try {
                ep.networkChange()
            } catch (_: Throwable) {
                // The endpoint was shut down in the meantime.
            }
        }
    }

    open fun close() {
        val running = synchronized(controlLock) {
            if (closed) return
            closed = true
            runJob
        }
        scope.launch {
            withTimeoutOrNull(LINGER_MS * 2) { finishLines() }
            running?.cancel()
            running?.join()
            scope.cancel()
        }
    }

    private suspend fun run() = runLock.withLock {
        var ep: Endpoint? = null
        try {
            mutableStatus.value = Status.Starting
            while (true) {
                ep = bindEndpoint(secretKey, log)
                endpoint = ep
                if (!serve(ep)) break
                endpoint = null
                shutDown(ep)
            }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            log("transport stopped: ${describe(t)}")
            mutableStatus.value = Status.Failed(describe(t))
        } finally {
            endpoint = null
            shutDown(ep)
            if (mutableStatus.value !is Status.Failed) mutableStatus.value = Status.Idle
        }
    }
}
