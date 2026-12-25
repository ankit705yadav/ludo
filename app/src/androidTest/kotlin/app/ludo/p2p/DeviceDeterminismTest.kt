package app.ludo.p2p

import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import ludo.core.match.DeterminismCheck
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Plays the same fixed games the unit test plays on the build machine and
 * expects the same number. Network play depends on it: every phone works out
 * each state for itself. `./gradlew :app:connectedDebugAndroidTest`
 */
@RunWith(AndroidJUnit4::class)
class DeviceDeterminismTest {
    @Test
    fun thisDeviceComputesTheGoldenValue() {
        val actual = DeterminismCheck.run()
        val abi = Build.SUPPORTED_ABIS.firstOrNull()
        Log.i("LUDO_TEST", "determinism abi=$abi sdk=${Build.VERSION.SDK_INT} value=$actual golden=${DeterminismCheck.GOLDEN}")
        assertEquals("This device ($abi) plays differently from the build machine", DeterminismCheck.GOLDEN, actual)
    }
}
