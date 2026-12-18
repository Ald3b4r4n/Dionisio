package app.dionisio.android

import android.app.Application
import android.os.Handler
import android.os.Looper

/** O aplicativo e a tela aberta, para o código que não recebe um Context. */
object AppContext {
    lateinit var app: Application
    @Volatile var activity: MainActivity? = null
    private val main = Handler(Looper.getMainLooper())

    fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }
}

class DionisioApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContext.app = this
    }
}
