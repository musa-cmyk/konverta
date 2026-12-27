package com.musacmyk.konverta.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.MenuBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.musacmyk.konverta.desktop.engine.Action
import com.musacmyk.konverta.desktop.engine.Clip
import com.musacmyk.konverta.desktop.engine.DesktopConverters
import com.musacmyk.konverta.desktop.engine.DesktopImages
import com.musacmyk.konverta.desktop.engine.Outcome
import com.musacmyk.konverta.desktop.standar.PrefsStore
import com.musacmyk.konverta.desktop.standar.kredit
import com.musacmyk.konverta.scan.ScanEditor
import com.musacmyk.konverta.scan.ScanModel
import com.musacmyk.konverta.scan.ScanOutput
import com.musacmyk.konverta.splash.WithSplash
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.util.prefs.Preferences
import com.musacmyk.konverta.desktop.engine.InputFile
import com.musacmyk.konverta.desktop.engine.Kind
import com.musacmyk.konverta.convert.KONVERTA
import com.musacmyk.konverta.desktop.standar.APP_VERSION
import com.musacmyk.konverta.desktop.standar.AboutSheet
import com.musacmyk.konverta.desktop.standar.BagikanSheet
import com.musacmyk.konverta.desktop.standar.BellButton
import com.musacmyk.konverta.desktop.standar.ShareButton
import com.musacmyk.konverta.desktop.standar.WINDOWS_COMPONENTS
import com.musacmyk.konverta.desktop.standar.DonateSheet
import com.musacmyk.konverta.desktop.standar.DonationAskDialog
import com.musacmyk.konverta.desktop.standar.Panel
import com.musacmyk.konverta.desktop.standar.ImportantDialog
import com.musacmyk.konverta.desktop.standar.NotificationsSheet
import com.musacmyk.konverta.desktop.standar.StandarModel
import com.musacmyk.konverta.desktop.ui.Donut
import com.musacmyk.konverta.desktop.ui.KonvertaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.awt.dnd.DropTargetEvent
import java.io.File
import java.util.Locale

// ---------------------------------------------------------------------------------------------- state

data class UiState(
    val files: List<InputFile> = emptyList(),
    val actions: List<Action> = emptyList(),
    val working: Boolean = false,
    val progress: Float = 0f,
    val status: String = "",
    val running: Action? = null,
    val results: List<File> = emptyList(),
    val errors: List<String> = emptyList(),
    val notice: String? = null,
    val trimOn: Boolean = false,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val dragging: Boolean = false,
) {
    val trimmable: Boolean
        get() = files.size == 1 && files[0].durationMs >= 1000L && (files[0].kind == Kind.VIDEO || files[0].kind == Kind.AUDIO)
}

class AppModel {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var job: Job? = null

    fun setDragging(on: Boolean) = _state.update { it.copy(dragging = on) }

    /** The open "Atur scan" screen, or null; [lastScan] keeps its settings for the same photos. */
    var scan by mutableStateOf<ScanModel<InputFile>?>(null)
        private set
    private var lastScan: ScanModel<InputFile>? = null
    private val scanStore = PrefsStore(Preferences.userRoot().node("konverta/scan"))

    fun closeScan() {
        scan = null
    }

    fun addScanPages(files: List<File>) {
        val open = scan ?: return
        scope.launch {
            val new = withContext(Dispatchers.IO) { files.filter { it.isFile }.map { DesktopConverters.describe(it) } }.filter { it.kind == Kind.IMAGE }
            _state.update { it.copy(files = it.files + new) }
            open.addPages(new)
        }
    }

    fun saveScan(output: ScanOutput) {
        val open = scan ?: return
        scan = null
        val files = open.pages.map { it.source }
        val plans = open.pages.map { it.plan() }
        work(Action.SCAN) { progress -> DesktopConverters.scan(files, plans, open.options, output == ScanOutput.PDF, progress) }
    }

    fun setInputs(files: List<File>) {
        val list = files.filter { it.isFile }.distinctBy { it.absolutePath }
        if (list.isEmpty() || _state.value.working) return
        // Files dropped on the open scan screen become extra pages.
        if (scan != null) {
            addScanPages(list)
            return
        }
        lastScan = null
        scope.launch {
            val described = withContext(Dispatchers.IO) { list.map { DesktopConverters.describe(it) } }
            val actions = Action.forFiles(described)
            val notice = when {
                actions.isNotEmpty() -> null
                described.size > 1 -> "Pilih file yang sejenis (semua video, semua gambar, dst.)"
                else -> "Format \"${described.first().name}\" belum didukung"
            }
            val duration = described.singleOrNull()?.durationMs ?: 0L
            _state.update {
                it.copy(files = described, actions = actions, notice = notice, errors = emptyList(), progress = 0f,
                    status = "", trimOn = false, trimStartMs = 0L, trimEndMs = duration)
            }
        }
    }

    fun clearInputs() {
        if (_state.value.working) return
        lastScan = null
        _state.update { UiState(results = it.results) }
    }

    fun setTrimOn(on: Boolean) {
        if (!_state.value.working) _state.update { it.copy(trimOn = on) }
    }

    fun setTrim(start: Long, end: Long) {
        if (!_state.value.working) _state.update { it.copy(trimStartMs = start, trimEndMs = end) }
    }

    fun convert(action: Action) {
        val cur = _state.value
        if (cur.working || cur.files.isEmpty()) return
        if (action == Action.SCAN) {
            scan = lastScan ?: ScanModel(
                cur.files, scanStore,
                load = { f, side -> DesktopImages.picture(f.file, side) },
                readability = DesktopImages::readability,
                toBitmap = { DesktopImages.image(it).toComposeImageBitmap() },
            )
            lastScan = scan
            return
        }
        work(action) { progress ->
            val clip = if (cur.trimmable && cur.trimOn && cur.trimEndMs - cur.trimStartMs >= 500L) {
                Clip(cur.trimStartMs, if (cur.trimEndMs >= cur.files[0].durationMs) null else cur.trimEndMs)
            } else null
            DesktopConverters.run(action, cur.files, clip, progress)
        }
    }

    /** Runs one job with progress, results and cancel. */
    private fun work(action: Action, block: suspend ((Float, String) -> Unit) -> Outcome) {
        _state.update { it.copy(working = true, running = action, progress = 0f, status = "Menyiapkan…", errors = emptyList(), notice = null) }
        job = scope.launch {
            try {
                val outcome = withContext(Dispatchers.Default) {
                    block { p, label -> _state.update { it.copy(progress = p, status = label) } }
                }
                _state.update {
                    it.copy(working = false, running = null, progress = 1f, status = "", results = outcome.results + it.results, errors = outcome.errors)
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(working = false, running = null, progress = 0f, status = "", notice = "Dibatalkan") }
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }
}

// ---------------------------------------------------------------------------------------------- window

fun main() = application {
    val model = remember { AppModel() }
    val standar = remember { StandarModel() }
    val windowState = rememberWindowState(size = DpSize(560.dp, 860.dp))
    @Suppress("DEPRECATION")
    val icon = painterResource("konverta.png")
    Window(onCloseRequest = ::exitApplication, title = "Konverta", icon = icon, state = windowState) {
        MenuBar {
            Menu("Bantuan", mnemonic = 'B') {
                Item("Notifikasi", onClick = { standar.panel = Panel.BELL })
                Item("Periksa pembaruan", onClick = { standar.checkNow(); standar.panel = Panel.BELL })
                Separator()
                Item("Bagikan aplikasi", onClick = { standar.panel = Panel.SHARE })
                Item("☕ Dukung Pengembang", onClick = { standar.panel = Panel.DONATE })
                Item("Tentang Konverta", onClick = { standar.panel = Panel.ABOUT })
            }
        }
        // Drop files anywhere on the window, as in Filee.
        DisposableEffect(Unit) {
            val target = object : DropTarget() {
                @Synchronized
                override fun dragEnter(e: DropTargetDragEvent) {
                    model.setDragging(true)
                }

                @Synchronized
                override fun dragExit(e: DropTargetEvent) {
                    model.setDragging(false)
                }

                @Synchronized
                override fun drop(e: DropTargetDropEvent) {
                    model.setDragging(false)
                    e.acceptDrop(DnDConstants.ACTION_COPY)
                    @Suppress("UNCHECKED_CAST")
                    val files = runCatching { e.transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File> }.getOrDefault(emptyList())
                    e.dropComplete(files.isNotEmpty())
                    model.setInputs(expand(files))
                }
            }
            window.contentPane.dropTarget = target
            onDispose { window.contentPane.dropTarget = null }
        }
        KonvertaTheme {
            fun choose(): List<File> {
                val dialog = FileDialog(null as Frame?, "Pilih file", FileDialog.LOAD).apply { isMultipleMode = true }
                dialog.isVisible = true
                return dialog.files?.toList().orEmpty()
            }
            WithSplash(play = true) { opening ->
                val scan = model.scan
                if (scan != null) {
                    ScanEditor(scan, onSave = model::saveScan, onClose = model::closeScan, onAddPhoto = { model.addScanPages(choose()) })
                } else {
                    App(model, standar, popups = !opening) { model.setInputs(choose()) }
                }
            }
        }
    }
}

/** A dropped folder means the files directly in it. */
private fun expand(files: List<File>): List<File> =
    files.flatMap { f -> if (f.isDirectory) f.listFiles()?.filter { it.isFile }?.sortedBy { it.name.lowercase(Locale.ROOT) }.orEmpty() else listOf(f) }

// ---------------------------------------------------------------------------------------------- screen

@Composable
fun App(model: AppModel, standar: StandarModel, popups: Boolean = true, onPick: () -> Unit) {
    val state by model.state.collectAsState()
    val ui by standar.state.collectAsState()
    when (standar.panel) {
        Panel.BELL -> NotificationsSheet(ui, onCheck = standar::checkNow, onClose = { standar.panel = null; standar.markAllRead() })
        Panel.SHARE -> BagikanSheet(onClose = { standar.panel = null })
        Panel.DONATE -> DonateSheet(ui.donation, onClose = { standar.panel = null })
        Panel.ABOUT -> AboutSheet(
            app = KONVERTA, version = APP_VERSION, components = WINDOWS_COMPONENTS,
            onCheckUpdate = { standar.checkNow(); standar.panel = Panel.BELL },
            onDonate = { standar.panel = Panel.DONATE },
            onClose = { standar.panel = null },
        )
        null -> {}
    }
    if (popups) ui.important?.let { ImportantDialog(it, onClose = standar::dismissImportant) }
    if (ui.askDonation && standar.panel != Panel.DONATE) {
        DonationAskDialog(
            onSupport = { standar.donateSupported(); standar.panel = Panel.DONATE },
            onLater = standar::donateLater,
            onNever = standar::donateNever,
        )
    }
    // Each finished file counts as one successful conversion (for the one-time donation ask).
    var seenResults by remember { mutableStateOf(state.results.size) }
    LaunchedEffect(state.results.size) {
        val now = state.results.size
        repeat((now - seenResults).coerceAtLeast(0)) { standar.recordSuccess() }
        seenResults = now
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item { Header(ui.unread, onBell = { standar.panel = Panel.BELL }, onShare = { standar.panel = Panel.SHARE }) }
                if (state.files.isEmpty()) {
                    item { DropCard(state.dragging, onPick) }
                } else {
                    item { FilesCard(state.files, !state.working, onPick, model::clearInputs) }
                    if (state.trimmable && state.actions.isNotEmpty()) {
                        item {
                            TrimCard(state.files[0].durationMs, state.trimOn, state.trimStartMs, state.trimEndMs, !state.working, model::setTrimOn, model::setTrim)
                        }
                    }
                    if (state.actions.isNotEmpty()) {
                        item {
                            Donut(
                                actions = state.actions,
                                enabled = !state.working,
                                progress = if (state.working) state.progress else null,
                                running = state.running,
                                centerTitle = if (state.working) "${(state.progress * 100).toInt()}%" else "${state.files.size}",
                                centerSub = if (state.working) state.running?.let { it.label + if (it.sub.isNotEmpty()) " " + it.sub else "" } ?: ""
                                else "file · klik format",
                                onPick = model::convert,
                                modifier = Modifier.padding(horizontal = 40.dp),
                            )
                        }
                        item { Hints(state.actions, state.working, state.status, model::cancel) }
                    }
                }
                state.notice?.let { n -> item { Text(n, color = MaterialTheme.colorScheme.error) } }
                if (state.errors.isNotEmpty()) item { ErrorCard(state.errors) }
                if (state.results.isNotEmpty()) {
                    item { Text("Hasil · disimpan di sebelah file asli", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                    items(state.results) { ResultRow(it) }
                }
                item { Footer(onDonate = { standar.panel = Panel.DONATE }, onAbout = { standar.panel = Panel.ABOUT }) }
            }
        }
    }
}

@Composable
private fun Header(unread: Int, onBell: () -> Unit, onShare: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Konverta", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            ShareButton(onShare)
            BellButton(unread, onBell)
        }
        Text(kredit(KONVERTA.byline, KONVERTA), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        Text("Seret file ke sini, klik format, selesai. Semua file diproses di komputer ini, tidak pernah diunggah.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
    }
}

@Composable
private fun DropCard(dragging: Boolean, onPick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (dragging) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else MaterialTheme.colorScheme.primaryContainer
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (dragging) "Lepaskan di sini" else "Seret file atau folder ke jendela ini",
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Button(onClick = onPick) { Text("Pilih file") }
            Text(
                "Video & audio → MP3, M4A, MP4, kompres, WhatsApp, GIF, potong\n" +
                    "Foto → JPG, PNG, WEBP, PDF, scan dokumen, teks (OCR)\n" +
                    "PDF → DOCX, TXT, gambar · gabung, pisah, kompres PDF\n" +
                    "TXT → PDF/DOCX · DOCX → PDF/TXT",
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
            )
        }
    }
}

private fun kindLabel(kind: Kind) = when (kind) {
    Kind.VIDEO -> "Video"; Kind.AUDIO -> "Audio"; Kind.IMAGE -> "Foto"; Kind.PDF -> "PDF"
    Kind.TEXT -> "Teks"; Kind.DOCX -> "DOCX"; Kind.OTHER -> "?"
}

private fun sizeText(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.ROOT, "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Locale.ROOT, "%.1f MB", bytes / (1L shl 20).toDouble())
    else -> "${(bytes + 1023) / 1024} KB"
}

@Composable
private fun FilesCard(files: List<InputFile>, enabled: Boolean, onChange: () -> Unit, onClear: () -> Unit) {
    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            files.take(6).forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(kindLabel(f.kind), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(56.dp))
                    Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(sizeText(f.size), style = MaterialTheme.typography.labelSmall)
                }
            }
            if (files.size > 6) Text("dan ${files.size - 6} file lainnya", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                FilledTonalButton(onClick = onChange, enabled = enabled) { Text("Ganti file") }
                TextButton(onClick = onClear, enabled = enabled) { Text("Kosongkan") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrimCard(durationMs: Long, on: Boolean, startMs: Long, endMs: Long, enabled: Boolean, onToggle: (Boolean) -> Unit, onChange: (Long, Long) -> Unit) {
    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Potong dulu", fontWeight = FontWeight.SemiBold)
                    Text(if (on) "${clock(startMs)} – ${clock(endMs)} (${clock(endMs - startMs)})" else "Ambil sebagian saja dari ${clock(durationMs)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                }
                Switch(checked = on, onCheckedChange = onToggle, enabled = enabled)
            }
            if (on) {
                RangeSlider(
                    value = startMs.toFloat()..endMs.toFloat(),
                    onValueChange = { r -> onChange(r.start.toLong(), r.endInclusive.toLong()) },
                    valueRange = 0f..durationMs.toFloat(),
                    enabled = enabled,
                )
            }
        }
    }
}

private fun clock(ms: Long): String {
    val t = (ms.coerceAtLeast(0L) + 500) / 1000
    val h = t / 3600
    val m = (t % 3600) / 60
    val s = t % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}

@Composable
private fun Hints(actions: List<Action>, working: Boolean, status: String, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (working) {
            Text(status, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            OutlinedButton(onClick = onCancel) { Text("Batal") }
        } else {
            val notes = buildList {
                if (Action.GIF in actions) add("GIF: ${DesktopConverters.GIF_MAX_SECONDS} detik pertama (atau bagian yang dipotong, maks. ${DesktopConverters.GIF_MAX_CLIP_SECONDS} detik).")
                if (Action.COMPRESS in actions) add("Kompres: maks. 720p, ±1,5 Mbps. WhatsApp: total ±15 MB.")
                if (Action.PDF_DOCX in actions) add("PDF → DOCX/TXT: halaman hasil scan dibaca dengan OCR (Arab, Indonesia, Inggris). Hasil OCR perlu dicek ulang.")
                if (Action.IMAGE_OCR_TXT in actions) add("Teks/DOCX (OCR): mengambil tulisan dari foto atau scan.")
                if (Action.IMAGES_PDF in actions) add("PDF menggabungkan semua foto sesuai urutan pilih.")
                if (Action.SCAN in actions) add("Scan: kertas diluruskan dan dibersihkan. Sudut, filter, ukuran kertas, dan kualitas bisa diatur sebelum disimpan.")
                if (Action.DOCX_PDF in actions) add("DOCX → PDF: hanya teksnya, tanpa gambar & format.")
            }
            notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), textAlign = TextAlign.Center) }
        }
    }
}

@Composable
private fun ErrorCard(errors: List<String>) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Ada yang gagal", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
            errors.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer) }
        }
    }
}

@Composable
private fun ResultRow(file: File) {
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(file.name, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextButton(onClick = { runCatching { Desktop.getDesktop().open(file) } }) { Text("Buka") }
            TextButton(onClick = { showInFolder(file) }) { Text("Folder") }
        }
    }
}

private fun showInFolder(file: File) {
    val windows = System.getProperty("os.name").lowercase(Locale.ROOT).contains("win")
    runCatching {
        if (windows) ProcessBuilder("explorer.exe", "/select,", file.absolutePath).start()
        else Desktop.getDesktop().open(file.parentFile)
    }
}

@Composable
private fun Footer(onDonate: () -> Unit, onAbout: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row {
            TextButton(onClick = onDonate) { Text("☕ Dukung Pengembang") }
            TextButton(onClick = onAbout) { Text("Tentang") }
        }
        Text(kredit("${KONVERTA.createdBy} · GPL-3.0-or-later", KONVERTA),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
        Spacer(Modifier.height(2.dp))
    }
}
