package app.dionisio.android

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.lifecycleScope
import app.dionisio.codec.Photos
import app.dionisio.codec.Vault
import app.dionisio.support.Settings
import app.dionisio.ui.CanvasInput
import app.dionisio.ui.Editor
import app.dionisio.ui.PhoneApp
import java.io.File
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var editor: Editor? = null
    private val incoming = Channel<List<Uri>>(Channel.UNLIMITED)

    private var onOpen: ((List<Uri>) -> Unit)? = null
    private var onCreate: ((Uri?) -> Unit)? = null
    private var onTree: ((Uri?) -> Unit)? = null
    private var onPhoto: ((Boolean) -> Unit)? = null

    private var onPhotos: (() -> Unit)? = null
    private var onConfirm: ((Boolean) -> Unit)? = null

    /** A galeria já pediu a permissão nesta abertura do app. */
    var askedPhotos = false
        private set
    /** Avisa a galeria quando a pessoa volta ao Dionisio, por exemplo das configurações. */
    var onBack: (() -> Unit)? = null

    private val openMany = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { onOpen?.invoke(it); onOpen = null }
    private val openOne = registerForActivityResult(ActivityResultContracts.OpenDocument()) { onOpen?.invoke(listOfNotNull(it)); onOpen = null }
    private val create = registerForActivityResult(CreateNamed()) { onCreate?.invoke(it); onCreate = null }
    private val tree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { onTree?.invoke(it); onTree = null }
    private val photo = registerForActivityResult(ActivityResultContracts.TakePicture()) { onPhoto?.invoke(it); onPhoto = null }

    private val photos = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onPhotos?.invoke(); onPhotos = null }
    private val confirm = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { onConfirm?.invoke(it.resultCode == RESULT_OK); onConfirm = null }

    /** "Salvar como": o nome sugerido e o tipo do arquivo mudam a cada pedido. */
    private class CreateNamed : ActivityResultContract<Pair<String, String>, Uri?>() {
        override fun createIntent(context: Context, input: Pair<String, String>) =
            Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(input.second).putExtra(Intent.EXTRA_TITLE, input.first)
        override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.data.takeIf { resultCode == RESULT_OK }
    }

    // Todos os arquivos: JPEG XL, PSD e projetos .dion costumam vir sem tipo definido.
    fun pickOpen(multiple: Boolean, done: (List<Uri>) -> Unit) {
        onOpen = done
        runCatching { if (multiple) openMany.launch(arrayOf("*/*")) else openOne.launch(arrayOf("*/*")) }.onFailure { onOpen = null }
    }

    fun pickCreate(name: String, mime: String, done: (Uri?) -> Unit) {
        onCreate = done
        create.launch(name to mime)
    }

    fun pickTree(done: (Uri?) -> Unit) {
        onTree = done
        tree.launch(null)
    }

    fun takePhoto(target: Uri, done: (Boolean) -> Unit) {
        onPhoto = done
        runCatching { photo.launch(target) }.onFailure { onPhoto = null; done(false) }
    }

    /** Pede acesso às fotos. [done] recebe true quando o Android nem chegou a perguntar. */
    fun askPhotos(done: (Boolean) -> Unit) {
        val first = !askedPhotos
        askedPhotos = true
        val could = shouldShowRequestPermissionRationale(Photos.permissions[0])
        onPhotos = {
            val still = shouldShowRequestPermissionRationale(Photos.permissions[0])
            done(!first && Photos.access == Photos.Access.NONE && !could && !still)
        }
        runCatching { photos.launch(Photos.permissions) }.onFailure { onPhotos = null }
    }

    /** Confirmação do próprio Android, como a de alterar uma foto que é de outro app. */
    fun askSystem(sender: IntentSender, done: (Boolean) -> Unit) {
        onConfirm = done
        runCatching { confirm.launch(IntentSenderRequest.Builder(sender).build()) }.onFailure { onConfirm = null; done(false) }
    }

    override fun onResume() {
        super.onResume()
        onBack?.invoke()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AppContext.activity = this
        val settings = Settings(File(filesDir, "preferencias.properties"))
        receive(intent)
        // Builds de teste: adb shell am start ... --ez autoteste true. A versão publicada não tem o autoteste.
        if (intent?.getBooleanExtra("autoteste", false) == true) {
            Thread { runCatching { Class.forName("app.dionisio.android.SelfTest").let { it.getMethod("run").invoke(it.getField("INSTANCE").get(null)) } }.onFailure { android.util.Log.e("DIONISIO_TESTE", "autoteste", it) } }.start()
        }
        setContent {
            val scope = rememberCoroutineScope()
            val ed = remember { Editor(settings, scope).also { editor = it; it.onExit = { finish() } } }
            val input = remember { CanvasInput(ed) }
            LaunchedEffect(Unit) {
                ed.updater.cleanup()
                if (settings.flag("atualizar", true)) ed.updater.check(silent = true)
                ed.startAutosave()
                for (uris in incoming) {
                    val files = uris.mapNotNull { u -> runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Vault.open(u, persist = false) } }.getOrNull() }
                    ed.about = false
                    if (files.isNotEmpty()) ed.open(files) else ed.toast("Não foi possível ler o arquivo recebido")
                }
            }
            PhoneApp(ed, input)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    /** Imagens abertas de outro aplicativo ou compartilhadas com o Dionisio. */
    private fun receive(i: Intent?) {
        i ?: return
        val uris = when (i.action) {
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> listOfNotNull(i.data)
            Intent.ACTION_SEND -> listOfNotNull(if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()
            else -> emptyList()
        }
        if (uris.isNotEmpty()) incoming.trySend(uris)
        i.action = null
    }

    /** Ao sair da tela, guarda a recuperação das imagens não salvas. */
    override fun onStop() {
        super.onStop()
        val ed = editor ?: return
        lifecycleScope.launch { ed.tabs.toList().forEach { ed.autosave(it) } }
    }

    override fun onDestroy() {
        if (AppContext.activity === this) AppContext.activity = null
        super.onDestroy()
    }
}
