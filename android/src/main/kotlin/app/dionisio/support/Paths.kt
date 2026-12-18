package app.dionisio.support

import android.content.Intent
import android.os.Environment
import androidx.core.content.FileProvider
import app.dionisio.android.AppContext
import java.io.File

object Paths {
    const val isWindows = false
    val dataDir: File get() = AppContext.app.filesDir
    val pictures: File get() = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
    val appExe: String? = null

    /** O APK sempre pode se atualizar: o Android pede a confirmação da pessoa. */
    const val installed = true
}

fun updateAsset(r: ReleaseInfo): ReleaseAsset? = r.asset { it.endsWith("-android.apk") }

/** Entrega o APK ao instalador do Android. O Dionisio continua aberto até a pessoa confirmar. */
fun installUpdate(file: File): Result<Boolean> = runCatching {
    val ctx = AppContext.activity ?: AppContext.app
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
    val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    ctx.startActivity(i)
    false
}
