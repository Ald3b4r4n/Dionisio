package app.dionisio.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallDesktop
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.dionisio.BuildInfo
import app.dionisio.support.Format
import app.dionisio.support.Updater

private const val SITE = "https://antoniorafael.com.br"
private const val GITHUB = "https://github.com/Ald3b4r4n"
private const val LINKEDIN = "https://www.linkedin.com/in/antonio-rafael-souza-cruz-de-noronha-249539111/"

private class License(val name: String, val license: String, val use: String, val url: String)

private val licenses = listOf(
    License("ImageMagick 7.1.2", "Licença ImageMagick", "leitura e gravação de AVIF, TIFF, PSD, EXR, JPEG 2000 e outros; as licenças das bibliotecas incluídas (libheif, libde265, aom…) acompanham o aplicativo", "https://imagemagick.org/license/"),
    License("libjxl 0.13", "BSD de 3 cláusulas", "JPEG XL", "https://github.com/libjxl/libjxl/blob/main/LICENSE"),
    License("Apache PDFBox 3.0", "Apache 2.0", "PDF", "https://pdfbox.apache.org/"),
    License("ONNX Runtime 1.32", "MIT", "motor da IA que remove o fundo, sem internet", "https://github.com/microsoft/onnxruntime"),
    License("IS-Net (DIS)", "Apache 2.0", "modelo que reconhece pessoas e objetos, na versão do projeto rembg", "https://github.com/xuebinqin/DIS"),
    License("Skia e Skiko", "BSD e Apache 2.0", "pintura e filtros", "https://skia.org/"),
    License("Compose Multiplatform e Kotlin", "Apache 2.0", "interface", "https://github.com/JetBrains/compose-multiplatform"),
    License("Java Native Access 5", "Apache 2.0 ou LGPL 2.1", "integração com o Windows", "https://github.com/java-native-access/jna"),
)

/** Tela "Sobre": quem desenvolve, o aplicativo, atualização, links e licenças. */
@Composable
fun AboutScreen(ed: Editor, modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    fun open(url: String) = runCatching { uri.openUri(url) }
    val photo = remember { resourceImage("about_photo.jpg") }
    val white = Color(0xFFFFFDF8)
    Box(modifier.fillMaxSize().background(pal.panel), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.widthIn(max = 780.dp).fillMaxWidth().clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)).background(heroBrush)) {
                Box(Modifier.padding(12.dp).hint("Voltar", shortcut = "Esc").size(38.dp).clip(CircleShape).clickable { ed.about = false }, contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar", tint = white)
                }
                Column(Modifier.fillMaxWidth().padding(top = 36.dp, bottom = 28.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(photo, "Antônio Rafael", Modifier.size(116.dp).clip(CircleShape).border(3.dp, Color(0xFFF3EDE0), CircleShape), contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
                    Spacer(Modifier.height(14.dp))
                    Text("Antônio Rafael", style = MaterialTheme.typography.headlineMedium, color = white)
                    Text("Desenvolvedor Android e Desktop", style = MaterialTheme.typography.titleMedium, color = white.copy(alpha = 0.92f))
                    Spacer(Modifier.height(3.dp))
                    Text("CEO — A&R Software Development", color = white.copy(alpha = 0.8f))
                }
            }
            Column(Modifier.widthIn(max = 780.dp).fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                UpdateCard(ed)
                Text(
                    "Projeto e desenvolvo aplicativos Android, nativos em Kotlin e multiplataforma em Flutter, e softwares para desktop em C++, C# e Python. Arquitetura sólida, desempenho e qualidade, do protótipo à entrega.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    "Engenheiro de Software, policial militar, casado e pai. Fundei a A&R Software Development para construir produtos digitais que resolvem problemas reais do dia a dia.",
                    color = pal.soft,
                )
                AppCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Logo(64.dp)
                        Column(Modifier.padding(start = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Sobre o Dionisio", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Editor de imagens para Windows: as ferramentas do Paint com camadas, 16 bits por canal, JPEG XL, AVIF e HEIC, além de PDF, Word e impressão. Grátis, de código aberto, sem conta e sem anúncios. As imagens não saem do seu computador.",
                                color = pal.soft,
                            )
                        }
                    }
                }
                Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    StackCard(Icons.Rounded.PhoneAndroid, "Android", "Apps nativos e multiplataforma, offline-first.", listOf("Kotlin", "Jetpack Compose", "Flutter", "Dart", "Room"), Modifier.weight(1f).fillMaxHeight())
                    StackCard(Icons.Rounded.Computer, "Desktop", "Software para Windows, do utilitário ao runtime nativo.", listOf("C++", "C#", "Python", "Kotlin", "Compose Multiplatform", "CMake"), Modifier.weight(1f).fillMaxHeight())
                }
                SectionTitle("Links", Modifier.padding(top = 6.dp))
                LinkRow(Icons.Rounded.Language, "Site e portfólio", "antoniorafael.com.br") { open(SITE) }
                LinkRow(Icons.Rounded.Code, "Repositório do Dionisio", ed.updater.repoUrl.removePrefix("https://")) { open(ed.updater.repoUrl) }
                LinkRow(Icons.Rounded.Code, "GitHub", "github.com/Ald3b4r4n") { open(GITHUB) }
                LinkRow(Icons.Rounded.Work, "LinkedIn", "Antônio Rafael Souza Cruz de Noronha") { open(LINKEDIN) }
                SectionTitle("Licenças", Modifier.padding(top = 6.dp))
                AppCard(Modifier.fillMaxWidth()) {
                    Text("O Dionisio usa a licença MIT e se apoia nestes projetos:", Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp), color = pal.soft)
                    licenses.forEach { l ->
                        Row(Modifier.hint(l.name, Guide["Licença"]).fillMaxWidth().clickable { open(l.url) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${l.name} · ${l.license}", fontWeight = FontWeight.SemiBold)
                                Text(l.use, style = MaterialTheme.typography.bodySmall, color = pal.soft)
                            }
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(15.dp), tint = pal.faint)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Logo(38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Dionisio ${BuildInfo.VERSION}", style = MaterialTheme.typography.titleSmall)
                        Text("Kotlin + Compose · Skia, ImageMagick, libjxl, PDFBox", style = MaterialTheme.typography.bodySmall, color = pal.soft)
                    }
                }
                Text("Feito no Brasil por Antônio Rafael", Modifier.fillMaxWidth().padding(bottom = 24.dp), style = MaterialTheme.typography.labelSmall, color = pal.faint, textAlign = TextAlign.Center)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StackCard(icon: ImageVector, title: String, lead: String, tech: List<String>, modifier: Modifier) {
    AppCard(modifier) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(pal.ice), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(21.dp), tint = pal.accent) }
                Column(Modifier.padding(start = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(lead, style = MaterialTheme.typography.bodySmall, color = pal.soft)
                }
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tech.forEach {
                    Text(it, Modifier.clip(RoundedCornerShape(8.dp)).background(pal.ice.copy(alpha = 0.7f)).padding(horizontal = 9.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = pal.accent)
                }
            }
        }
    }
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(Modifier.hint(title).fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(21.dp), tint = pal.accent)
            Column(Modifier.weight(1f).padding(start = 15.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = pal.soft)
            }
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp), tint = pal.faint)
        }
    }
}

/** Cartão do atualizador: verificar, baixar com progresso e instalar a release do GitHub. */
@Composable
private fun UpdateCard(ed: Editor) {
    val updater = ed.updater
    val state by updater.state.collectAsState()
    val uri = LocalUriHandler.current
    val strong = state is Updater.State.Available || state is Updater.State.Downloading || state is Updater.State.Ready
    @Composable
    fun header(icon: ImageVector, title: String, subtitle: String) = Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(26.dp), tint = pal.accent)
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = pal.soft)
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (strong) pal.ice else pal.card).border(1.dp, if (strong) pal.iceStrong else pal.line, RoundedCornerShape(16.dp)).animateContentSize().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        when (val s = state) {
            Updater.State.Idle -> {
                header(Icons.Rounded.SystemUpdate, "Versão ${updater.currentVersion}", "Atualizações pelo GitHub Releases")
                AppButton("Verificar atualização", kind = Btn.PRIMARY) { updater.check() }
            }
            Updater.State.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(21.dp), color = pal.accent, trackColor = pal.ice, strokeWidth = 2.5.dp)
                Text("Consultando o GitHub…", Modifier.padding(start = 14.dp))
            }
            is Updater.State.UpToDate -> {
                header(Icons.Rounded.CheckCircle, "Você está na versão mais recente", "Instalada: ${updater.currentVersion} · Última: ${s.latest}")
                AppButton("Verificar de novo") { updater.check() }
            }
            is Updater.State.Available -> {
                val size = s.asset?.size?.takeIf { it > 0 }?.let { " · ${Format.bytes(it)}" } ?: ""
                header(Icons.Rounded.NewReleases, "Nova versão ${s.release.version}", "Instalada: ${updater.currentVersion}$size")
                if (s.release.notes.isNotBlank()) Text(
                    s.release.notes.lines().filterNot { it.startsWith("|") || it.startsWith("---") }.joinToString("\n").trim(),
                    Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.asset != null) AppButton("Baixar e instalar", icon = Icons.Rounded.CloudDownload, kind = Btn.PRIMARY) { updater.download(s.release) }
                    AppButton("Ver no GitHub", kind = if (s.asset == null) Btn.PRIMARY else Btn.GHOST) { runCatching { uri.openUri(s.release.pageUrl) } }
                }
            }
            is Updater.State.Downloading -> {
                header(Icons.Rounded.CloudDownload, "Baixando ${s.release.version}…", s.progress?.let { "${(it * 100).toInt()}%" } ?: "Iniciando…")
                LinearProgressIndicator({ s.progress ?: 0f }, Modifier.fillMaxWidth(), color = pal.accent, trackColor = pal.card)
                AppButton("Cancelar", kind = Btn.GHOST) { updater.cancel() }
            }
            is Updater.State.Ready -> {
                header(Icons.Rounded.InstallDesktop, "Pronto para instalar ${s.release.version}", "O Dionisio fecha e o instalador assume")
                AppButton("Instalar agora", icon = Icons.Rounded.InstallDesktop, kind = Btn.PRIMARY) { ed.requestExit { updater.install(s.file) } }
            }
            is Updater.State.Failed -> {
                header(Icons.Rounded.ErrorOutline, "Não foi possível atualizar", s.message)
                AppButton("Tentar de novo", kind = Btn.PRIMARY) { s.release?.let { updater.download(it) } ?: updater.check() }
            }
        }
    }
}
