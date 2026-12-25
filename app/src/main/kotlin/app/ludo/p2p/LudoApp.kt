package app.ludo.p2p

import android.app.Application
import computer.iroh.IrohAndroid

class LudoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // iroh reads the system DNS servers through JNI and needs the app
        // context before the first endpoint is created.
        IrohAndroid.installAndroidContext(this)
    }
}
