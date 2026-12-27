package com.musacmyk.konverta.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musacmyk.konverta.MainViewModel
import com.musacmyk.konverta.convert.KONVERTA
import com.musacmyk.konverta.standar.ANDROID_COMPONENTS
import com.musacmyk.konverta.standar.AboutSheet
import com.musacmyk.konverta.standar.BagikanSheet
import com.musacmyk.konverta.standar.BellButton
import com.musacmyk.konverta.standar.DonateSheet
import com.musacmyk.konverta.standar.DonationAskDialog
import com.musacmyk.konverta.standar.ImportantDialog
import com.musacmyk.konverta.standar.NotificationsSheet
import com.musacmyk.konverta.standar.ShareButton
import com.musacmyk.konverta.standar.StandarViewModel
import com.musacmyk.konverta.convert.MediaConvert
import com.musacmyk.konverta.convert.OutputStore
import com.musacmyk.konverta.model.Action
import com.musacmyk.konverta.scan.ScanEditor
import com.musacmyk.konverta.model.InputFile
import com.musacmyk.konverta.model.Kind
import com.musacmyk.konverta.model.ResultItem
import com.musacmyk.konverta.standar.kredit

@Composable
fun KonvertaApp(vm: MainViewModel, standar: StandarViewModel, onPickFiles: () -> Unit, onCamera: () -> Unit, popups: Boolean = true) {
    val state by vm.state.collectAsState()
    val ui by standar.state.collectAsState()
    var showBell by remember { mutableStateOf(false) }
    if (showBell) {
        NotificationsSheet(ui, onCheck = standar::checkNow, onClose = { showBell = false; standar.markAllRead() })
    }
    if (popups) ui.important?.let { ImportantDialog(it, onClose = standar::dismissImportant) }
    var showDonate by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    if (showShare) BagikanSheet(standar.version, onClose = { showShare = false })
    if (showDonate) DonateSheet(ui.donation, onClose = { showDonate = false })
    if (showAbout) {
        AboutSheet(
            app = KONVERTA, version = standar.version, components = ANDROID_COMPONENTS,
            onCheckUpdate = { showAbout = false; standar.checkNow(); showBell = true },
            onDonate = { showAbout = false; showDonate = true },
            onClose = { showAbout = false },
        )
    }
    if (ui.askDonation && !showDonate) {
        DonationAskDialog(
            onSupport = { standar.donateSupported(); showDonate = true },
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
    val view = LocalView.current
    DisposableEffect(state.working) {
        view.keepScreenOn = state.working
        onDispose { view.keepScreenOn = false }
    }

    if (vm.cameraOpen) {
        CameraScreen(vm.cameraShots, vm.autoShutter, vm::useAutoShutter, onDone = vm::addPhotos, onClose = vm::closeCamera)
        return
    }
    vm.scan?.let { scan ->
        BackHandler { vm.closeScan() }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.systemBarsPadding()) {
                ScanEditor(scan, onSave = vm::saveScan, onClose = vm::closeScan, onAddPhoto = onCamera)
            }
        }
        return
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().systemBarsPadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Header(unread = ui.unread, onBell = { showBell = true }, onShare = { showShare = true }) }

            if (state.files.isEmpty()) {
                item { PickCard(onPickFiles, onCamera) }
            } else {
                item {
                    FilesCard(
                        files = state.files,
                        enabled = !state.working,
                        onChange = onPickFiles,
                        onClear = vm::clearInputs,
                        onCamera = onCamera,
                    )
                }
                if (state.trimmable && state.actions.isNotEmpty()) {
                    item {
                        TrimCard(
                            durationMs = state.files[0].durationMs,
                            on = state.trimOn,
                            startMs = state.trimStartMs,
                            endMs = state.trimEndMs,
                            enabled = !state.working,
                            onToggle = vm::setTrimOn,
                            onChange = vm::setTrim,
                        )
                    }
                }
                if (state.actions.isNotEmpty()) {
                    item {
                        val centerTitle = if (state.working) "${(state.progress * 100).toInt()}%" else "${state.files.size}"
                        val centerSub = when {
                            state.working -> state.running?.let { it.label + if (it.sub.isNotEmpty()) " " + it.sub else "" } ?: ""
                            state.files.size == 1 -> "file · ketuk format"
                            else -> "file · ketuk format"
                        }
                        Donut(
                            actions = state.actions,
                            enabled = !state.working,
                            progress = if (state.working) state.progress else null,
                            running = state.running,
                            centerTitle = centerTitle,
                            centerSub = centerSub,
                            onPick = vm::convert,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                    item { Hints(state.actions, state.working, state.status, vm::cancel) }
                }
            }

            state.notice?.let { notice ->
                item {
                    Text(notice, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (state.errors.isNotEmpty()) {
                item { ErrorCard(state.errors) }
            }

            if (state.results.isNotEmpty()) {
                item {
                    Text(
                        "Hasil · Download/${OutputStore.FOLDER}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                items(state.results) { ResultRow(it) }
            }

            item { Footer(onDonate = { showDonate = true }, onAbout = { showAbout = true }) }
        }
    }
}

@Composable
private fun Header(unread: Int, onBell: () -> Unit, onShare: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Konverta",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            ShareButton(onShare)
            BellButton(unread, onBell)
        }
        Text(kredit(KONVERTA.byline, KONVERTA), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        Text(
            "Pilih file, ketuk format, selesai. Semua file diproses di HP, tidak pernah diunggah.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
        )
    }
}

@Composable
private fun PickCard(onPickFiles: () -> Unit, onCamera: () -> Unit) {
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Mau ubah file apa?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onPickFiles) { Text("Pilih file") }
                FilledTonalButton(onClick = onCamera) { Text("📷 Scan kamera") }
            }
            Text(
                "Atau dari Galeri / File Manager: tekan Bagikan → Konverta.\n" +
                    "Video & audio → MP3, M4A, MP4, kompres, WhatsApp, GIF, potong\n" +
                    "Foto → JPG, PNG, WEBP, HEIC, PDF, scan dokumen\n" +
                    "PDF → DOCX, TXT, gambar · gabung, pisah, kompres PDF\n" +
                    "TXT → PDF/DOCX · DOCX → PDF/TXT",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
            )
        }
    }
}

@Composable
private fun FilesCard(files: List<InputFile>, enabled: Boolean, onChange: () -> Unit, onClear: () -> Unit, onCamera: () -> Unit) {
    val context = LocalContext.current
    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            files.take(4).forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(kindLabel(f.kind), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(56.dp))
                    Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (f.size > 0) {
                        Spacer(Modifier.width(8.dp))
                        Text(Formatter.formatShortFileSize(context, f.size), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (files.size > 4) Text("dan ${files.size - 4} file lainnya", style = MaterialTheme.typography.bodySmall)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                FilledTonalButton(onClick = onChange, enabled = enabled) { Text("Ganti file") }
                if (files.all { it.kind == Kind.IMAGE }) {
                    // Next page of a multi-page scan.
                    TextButton(onClick = onCamera, enabled = enabled) { Text("📷 Tambah foto") }
                }
                TextButton(onClick = onClear, enabled = enabled) { Text("Kosongkan") }
            }
        }
    }
}

@Composable
private fun Hints(actions: List<Action>, working: Boolean, status: String, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (working) {
            Text(status, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onCancel) { Text("Batal") }
        } else {
            val notes = buildList {
                if (Action.GIF in actions) add("GIF: ${MediaConvert.GIF_MAX_SECONDS} detik pertama (atau bagian yang dipotong, maks. ${MediaConvert.GIF_MAX_CLIP_SECONDS} detik), ${MediaConvert.GIF_FPS} fps.")
                if (Action.COMPRESS in actions) add("Kompres: maks. 720p, ±1,5 Mbps. WhatsApp: total ±15 MB.")
                if (Action.PDF_DOCX in actions) add("PDF → DOCX/TXT: halaman hasil scan dibaca dengan OCR (Arab, Indonesia, Inggris; ±3–8 detik per halaman). Hasil OCR perlu dicek ulang.")
                if (Action.IMAGE_OCR_TXT in actions) add("Teks/DOCX (OCR): mengambil tulisan dari foto atau scan (Arab, Indonesia, Inggris).")
                if (Action.PDF_COMPRESS in actions) add("Kompres PDF mengecilkan gambar di dalamnya; PDF yang isinya hanya teks tidak banyak berubah.")
                if (Action.PDF_MERGE in actions) add("Gabung PDF mengikuti urutan file yang dipilih.")
                if (Action.IMAGES_PDF in actions) add("PDF menggabungkan semua foto sesuai urutan pilih.")
                if (Action.SCAN in actions) add("Scan: kertas diluruskan dan dibersihkan. Sudut, filter, ukuran kertas, dan kualitas bisa diatur sebelum disimpan.")
                if (Action.DOCX_PDF in actions) add("DOCX: hanya teksnya, tanpa gambar & format.")
            }
            notes.forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), textAlign = TextAlign.Center)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrimCard(
    durationMs: Long,
    on: Boolean,
    startMs: Long,
    endMs: Long,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onChange: (Long, Long) -> Unit,
) {
    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Potong dulu", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (on) "${clock(startMs)} – ${clock(endMs)} (${clock(endMs - startMs)})" else "Ambil sebagian saja dari ${clock(durationMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    )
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
                Row(Modifier.fillMaxWidth()) {
                    Text("0:00", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    Text(clock(durationMs), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

private fun clock(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) + 500) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
private fun ErrorCard(errors: List<String>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Ada yang gagal", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
            errors.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer) }
        }
    }
}

@Composable
private fun ResultRow(item: ResultItem) {
    val context = LocalContext.current
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextButton(onClick = { open(context, item) }) { Text("Buka") }
            TextButton(onClick = { share(context, item) }) { Text("Bagikan") }
        }
    }
}

@Composable
private fun Footer(onDonate: () -> Unit, onAbout: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row {
            TextButton(onClick = onDonate) { Text("☕ Dukung Pengembang") }
            TextButton(onClick = onAbout) { Text("Tentang") }
        }
        Text(
            "Hasil disimpan di Download/${OutputStore.FOLDER}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            kredit("${KONVERTA.createdBy} · GPL-3.0-or-later", KONVERTA),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
        )
    }
}

private fun kindLabel(kind: Kind) = when (kind) {
    Kind.VIDEO -> "Video"
    Kind.AUDIO -> "Audio"
    Kind.IMAGE -> "Foto"
    Kind.PDF -> "PDF"
    Kind.TEXT -> "Teks"
    Kind.DOCX -> "DOCX"
    Kind.OTHER -> "?"
}

private fun open(context: Context, item: ResultItem) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(item.uri, item.mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Tidak ada aplikasi untuk membuka file ini", Toast.LENGTH_SHORT).show()
    }
}

private fun share(context: Context, item: ResultItem) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(item.mime)
        .putExtra(Intent.EXTRA_STREAM, item.uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Bagikan ${item.name}"))
}
