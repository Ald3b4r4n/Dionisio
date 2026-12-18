package app.dionisio.ui

import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.dionisio.android.AppContext
import app.dionisio.codec.Photo
import app.dionisio.codec.Photos
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Pedido de fotos em andamento: a galeria fica aberta enquanto houver um. */
object GalleryState {
    class Request(val title: String, val multiple: Boolean, val files: () -> Unit, val done: (List<Uri>) -> Unit)

    var request by mutableStateOf<Request?>(null)
}

private const val THUMB = 320

/** Miniaturas já lidas, até 48 MB. */
private val thumbs = object : LruCache<String, ImageBitmap>(48 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height / 256
}

private val monthName = DateTimeFormatter.ofPattern("LLLL 'de' yyyy", Locale.forLanguageTag("pt-BR"))

/** As fotos do aparelho dentro do Dionisio, por álbum e por mês. */
@Composable
fun GalleryScreen(r: GalleryState.Request) {
    val close = { GalleryState.request = null }
    BackHandler(onBack = close)
    var access by remember { mutableStateOf(Photos.access) }
    var refresh by remember { mutableIntStateOf(0) }
    var photos by remember { mutableStateOf<List<Photo>?>(null) }
    var album by remember { mutableStateOf<String?>(null) }
    var many by remember { mutableStateOf(false) }
    val marked = remember { mutableStateListOf<Uri>() }

    fun ask() {
        val act = AppContext.activity ?: return
        act.askPhotos { blocked ->
            access = Photos.access
            refresh++
            // Depois de duas recusas o Android não pergunta mais: só a tela de permissões do app resolve.
            if (blocked) runCatching { act.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", act.packageName, null))) }
        }
    }
    // Primeira abertura: o próprio Android pergunta, sem mais um toque.
    LaunchedEffect(Unit) { if (access == Photos.Access.NONE && AppContext.activity?.askedPhotos == false) ask() }
    // Fotos novas e permissão trocada nas configurações aparecem sem reabrir a galeria.
    DisposableEffect(Unit) {
        val seen = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(self: Boolean) { refresh++ } }
        AppContext.app.contentResolver.registerContentObserver(Photos.collection, true, seen)
        AppContext.activity?.onBack = { access = Photos.access; refresh++ }
        onDispose { AppContext.app.contentResolver.unregisterContentObserver(seen); AppContext.activity?.onBack = null }
    }
    LaunchedEffect(refresh, access) {
        if (access == Photos.Access.NONE) return@LaunchedEffect
        if (photos != null) delay(400)
        photos = withContext(Dispatchers.IO) { runCatching { Photos.list() }.getOrDefault(emptyList()) }
    }

    Column(Modifier.fillMaxSize().background(pal.panel).blockInput()) {
        Row(Modifier.fillMaxWidth().height(56.dp).background(pal.chrome).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.Outlined.Close, "Fechar a galeria", size = 48.dp, iconSize = 24.dp, onClick = close)
            Text("Galeria", Modifier.weight(1f).hint("Galeria"), style = MaterialTheme.typography.titleMedium)
            if (r.multiple && access != Photos.Access.NONE) IconBtn(Icons.Outlined.Checklist, "Marcar várias", selected = many, size = 44.dp, iconSize = 22.dp) { many = !many; marked.clear() }
            IconBtn(Icons.Outlined.FolderOpen, "Procurar em arquivos", size = 44.dp, iconSize = 22.dp) { close(); r.files() }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))
        if (access == Photos.Access.NONE) return@Column NoAccess({ ask() }) { close(); r.files() }
        if (access == Photos.Access.SOME) {
            Row(Modifier.fillMaxWidth().background(pal.ice).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Aparecem só as fotos que você liberou.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                AppButton("Liberar todas as fotos", kind = Btn.PRIMARY) { ask() }
            }
        }
        val all = photos
        if (all == null) return@Column Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = pal.accent, trackColor = pal.ice, strokeWidth = 3.dp) }
        val albums = remember(all) { all.groupingBy { it.album }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value } }
        if (albums.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            (listOf<Pair<String?, Int>>(null to all.size) + albums).forEach { (name, n) ->
                val on = album == name
                Text(
                    "${name ?: "Todas"} · $n",
                    Modifier.hint(name ?: "Todas", Guide["Álbuns"]).clip(RoundedCornerShape(50)).background(if (on) pal.accent else pal.ice).clickable { album = name }.padding(horizontal = 13.dp, vertical = 9.dp),
                    color = if (on) pal.onAccent else pal.ink, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                )
            }
        }
        val shown = remember(all, album) { all.filter { album == null || it.album == album } }
        if (shown.isEmpty()) return@Column Text("Nenhuma foto por aqui.", Modifier.fillMaxWidth().padding(40.dp), color = pal.soft, textAlign = TextAlign.Center)
        val months = remember(shown) { shown.groupBy { YearMonth.from(Instant.ofEpochMilli(it.taken).atZone(ZoneId.systemDefault())) } }
        key(album, access) {
            LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                months.forEach { (m, list) ->
                    item(key = "$m", span = { GridItemSpan(maxLineSpan) }, contentType = "mês") {
                        Text(m.format(monthName).replaceFirstChar { it.uppercase() }, Modifier.padding(start = 6.dp, top = 10.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = pal.soft)
                    }
                    items(list, key = { it.uri.toString() }, contentType = { "foto" }) { p ->
                        Cell(p, marked.indexOf(p.uri).takeIf { many }) {
                            if (many) { if (!marked.remove(p.uri)) marked += p.uri } else { close(); r.done(listOf(p.uri)) }
                        }
                    }
                }
            }
        }
        if (many) Row(Modifier.fillMaxWidth().background(pal.chrome).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton("Cancelar", Modifier.weight(1f)) { many = false; marked.clear() }
            AppButton(if (marked.size < 2) "Abrir" else "Abrir ${marked.size} fotos", Modifier.weight(1f), kind = Btn.PRIMARY, enabled = marked.isNotEmpty(), help = Guide["Marcar várias"]) { close(); r.done(marked.toList()) }
        }
    }
}

/** [order]: null fora da escolha de várias; -1 quando ainda não foi marcada. */
@Composable
private fun Cell(p: Photo, order: Int?, onClick: () -> Unit) {
    var tried by remember(p.version) { mutableStateOf(false) }
    val img by produceState(thumbs[p.version], p.version) {
        value = thumbs[p.version] ?: withContext(Dispatchers.IO) { (Photos.thumbnail(p.uri, THUMB) ?: Photos.ownThumbnail(p, THUMB))?.asImageBitmap() }?.also { thumbs.put(p.version, it) }
        tried = true
    }
    val on = order != null && order >= 0
    Box(Modifier.aspectRatio(1f).hint(p.name, Guide["Galeria"]).clip(RoundedCornerShape(6.dp)).background(pal.ice).clickable(onClick = onClick)) {
        img?.let { Image(it, p.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (img == null && tried) Text(p.name.substringAfterLast('.', "?").uppercase(), Modifier.align(Alignment.Center), color = pal.soft, style = MaterialTheme.typography.labelMedium)
        if (on) Box(Modifier.fillMaxSize().background(pal.accent.copy(alpha = 0.3f)).border(3.dp, pal.accent, RoundedCornerShape(6.dp)))
        if (order != null) Box(
            Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(if (on) pal.accent else Color.Black.copy(alpha = 0.25f)).border(1.5.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (on) Text("${order!! + 1}", color = pal.onAccent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun NoAccess(ask: () -> Unit, files: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(52.dp), tint = pal.accent)
        Text("Ver todas as suas fotos aqui", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text("Na pergunta do Android, escolha Permitir tudo. O Dionisio só abre as fotos que você tocar, e nenhuma sai do aparelho.", Modifier.widthIn(max = 420.dp), color = pal.soft, textAlign = TextAlign.Center)
        AppButton("Permitir acesso às fotos", kind = Btn.PRIMARY, onClick = ask)
        AppButton("Procurar em arquivos", kind = Btn.GHOST, onClick = files)
    }
}
