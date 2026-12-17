package app.dionisio.support

import app.dionisio.BuildInfo
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val GITHUB_REPO = "Ald3b4r4n/Dionisio"

/** Consulta a última release do GitHub, baixa o instalador, confere o SHA-256 e o executa. */
class Updater(private val scope: CoroutineScope, private val onQuit: () -> Unit) {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class UpToDate(val latest: String) : State
        data class Available(val release: ReleaseInfo, val asset: ReleaseAsset?) : State
        data class Downloading(val release: ReleaseInfo, val progress: Float?) : State
        data class Ready(val release: ReleaseInfo, val file: File) : State
        data class Failed(val message: String, val release: ReleaseInfo? = null) : State
    }

    private val client = ReleaseClient(GITHUB_REPO, "Dionisio/${BuildInfo.VERSION}")
    private val dir get() = File(Paths.dataDir, "updates").apply { mkdirs() }
    private var job: Job? = null
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    val currentVersion: String get() = BuildInfo.VERSION
    val repoUrl: String get() = "https://github.com/$GITHUB_REPO"

    /** Só a versão instalada se atualiza sozinha; a portátil aponta para a página da release. */
    private fun pick(r: ReleaseInfo): ReleaseAsset? =
        if (Paths.isWindows && Paths.installed) r.asset { it.endsWith("-windows-setup.exe") } else null

    fun check(silent: Boolean = false) {
        val s = _state.value
        if (s is State.Checking || s is State.Downloading || s is State.Ready) return
        job = scope.launch {
            if (!silent) _state.value = State.Checking
            val result = withContext(Dispatchers.IO) { runCatching { client.latest() } }
            val release = result.getOrNull()
            val current = SemVer.parse(currentVersion)
            _state.value = when {
                release == null -> if (silent) State.Idle else State.Failed(if (result.isFailure) "Sem conexão com o GitHub" else "Nenhuma versão publicada ainda")
                current != null && release.version > current -> State.Available(release, pick(release))
                else -> if (silent) State.Idle else State.UpToDate(release.version.toString())
            }
        }
    }

    fun download(release: ReleaseInfo) {
        val asset = pick(release) ?: run {
            _state.value = State.Failed("Baixe esta versão pela página do GitHub", release)
            return
        }
        job?.cancel()
        job = scope.launch {
            _state.value = State.Downloading(release, null)
            try {
                val file = withContext(Dispatchers.IO) {
                    cleanup()
                    val target = File(dir, asset.name)
                    val ctx = coroutineContext
                    client.download(asset, target, isCancelled = { !ctx.isActive }) { _state.value = State.Downloading(release, it) }
                    client.verifySha256(release, asset, target)
                    target
                }
                _state.value = State.Ready(release, file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.value = State.Failed(e.message ?: "Falha no download", release)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        cleanup()
        _state.value = State.Idle
    }

    /** O chamador já confirmou o que fazer com documentos não salvos. */
    fun install(file: File) {
        runCatching { ProcessBuilder(file.absolutePath).directory(file.parentFile).start() }
            .onSuccess { onQuit() }
            .onFailure { _state.value = State.Failed(it.message ?: "Não foi possível abrir o instalador") }
    }

    fun cleanup() {
        runCatching { dir.listFiles()?.forEach { it.delete() } }
    }
}
