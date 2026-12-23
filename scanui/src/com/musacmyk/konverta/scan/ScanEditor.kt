package com.musacmyk.konverta.scan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.musacmyk.konverta.convert.Corners
import com.musacmyk.konverta.convert.DocScanner
import com.musacmyk.konverta.convert.Paper
import com.musacmyk.konverta.convert.ScanQuality
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

enum class ScanOutput { PDF, JPG }

private val FILTER_NAMES = mapOf(
    DocScanner.Mode.ORIGINAL to "Asli",
    DocScanner.Mode.COLOR to "Warna bersih",
    DocScanner.Mode.BW to "Hitam-putih",
    DocScanner.Mode.GRAY to "Abu-abu",
)

/** "Atur scan": check the result, drag the corners, choose a filter, then save as PDF or JPG. */
@Composable
fun <T> ScanEditor(model: ScanModel<T>, onSave: (ScanOutput) -> Unit, onClose: () -> Unit, onAddPhoto: (() -> Unit)? = null) {
    val page = model.page ?: return
    val options = model.options
    var editCorners by remember { mutableStateOf(false) }

    LaunchedEffect(page) {
        editCorners = false
        // Nothing recognised: go straight to the corners, that is what needs doing.
        if (!model.open()) editCorners = true
    }
    val ready = model.photoBitmap != null
    // While a corner is being dragged only the photo is shown, so nothing is recalculated then.
    LaunchedEffect(page, ready, editCorners, page.corners, page.turns, options.mode) {
        if (ready && !editCorners) model.renderResult()
    }
    LaunchedEffect(page, ready, editCorners, page.corners, page.turns) {
        if (ready && !editCorners) model.renderFilters()
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Atur scan", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("Tutup") }
            }

            Box(
                Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val photo = model.photoBitmap
                val result = model.result
                when {
                    model.error != null -> Text(model.error ?: "", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(24.dp))
                    photo == null -> CircularProgressIndicator()
                    editCorners -> CornerPicker(photo, page.corners ?: Corners.FULL, model::moveCorner)
                    result == null -> CircularProgressIndicator()
                    else -> Image(result, "Hasil scan", Modifier.fillMaxSize().padding(10.dp), contentScale = ContentScale.Fit)
                }
            }

            if (editCorners) {
                Text(
                    if (!page.found && !page.byHand) "Tepi kertas tidak ditemukan. Geser 4 titik ke sudut kertas."
                    else "Geser 4 titik ke sudut kertas.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                ScrollRow {
                    Button(onClick = { editCorners = false }) { Text("Selesai") }
                    if (page.found) OutlinedButton(onClick = model::autoCorners) { Text("Otomatis") }
                    OutlinedButton(onClick = model::wholePhoto) { Text("Seluruh foto") }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 330.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (model.pages.size > 1) PageBar(model)
                    ScrollRow {
                        OutlinedButton(onClick = { editCorners = true }, enabled = ready) { Text("Atur sudut") }
                        OutlinedButton(onClick = { model.rotate(false) }, enabled = ready) { Text("↺ Kiri") }
                        OutlinedButton(onClick = { model.rotate(true) }, enabled = ready) { Text("↻ Kanan") }
                        if (onAddPhoto != null) OutlinedButton(onClick = onAddPhoto) { Text("+ Halaman") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DocScanner.Mode.entries.forEach { mode ->
                            FilterTile(FILTER_NAMES.getValue(mode), model.results[mode], mode == options.mode, Modifier.weight(1f)) {
                                model.change(options.copy(mode = mode))
                            }
                        }
                    }
                    ChoiceRow("Kertas", Paper.entries, options.paper, { it.label }) { model.change(options.copy(paper = it)) }
                    ChoiceRow("Kualitas", ScanQuality.entries, options.quality, { it.label }) { model.change(options.copy(quality = it)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Teks PDF bisa dicari & disalin", style = MaterialTheme.typography.bodyMedium)
                            Text("Dibaca dengan OCR, jadi menyimpan sedikit lebih lama.", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                        }
                        Switch(checked = options.searchable, onCheckedChange = { model.change(options.copy(searchable = it)) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { onSave(ScanOutput.PDF) }, modifier = Modifier.weight(1f)) {
                        Text(if (model.pages.size > 1) "Simpan PDF (${model.pages.size} hal.)" else "Simpan PDF")
                    }
                    OutlinedButton(onClick = { onSave(ScanOutput.JPG) }) { Text("Simpan JPG") }
                }
            }
        }
    }
}

@Composable
private fun ScrollRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun <T> PageBar(model: ScanModel<T>) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { model.index-- }, enabled = model.index > 0) { Text("‹") }
        Text("Halaman ${model.index + 1} dari ${model.pages.size}", style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 10.dp).weight(1f))
        OutlinedButton(onClick = { model.index++ }, enabled = model.index < model.pages.size - 1) { Text("›") }
    }
    ScrollRow {
        TextButton(onClick = { model.shift(-1) }, enabled = model.index > 0) { Text("Geser ke depan") }
        TextButton(onClick = { model.shift(1) }, enabled = model.index < model.pages.size - 1) { Text("Geser ke belakang") }
        TextButton(onClick = model::removePage) { Text("Hapus halaman", color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun FilterTile(name: String, image: ImageBitmap?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(if (selected) 3.dp else 1.dp, if (selected) scheme.primary else scheme.outline.copy(alpha = 0.4f)),
            color = scheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().height(76.dp),
        ) {
            if (image != null) Image(image, null, Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit)
        }
        Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, color = if (selected) scheme.primary else scheme.onSurface)
    }
}

@Composable
private fun <V> ChoiceRow(title: String, values: List<V>, selected: V, label: (V) -> String, onPick: (V) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(68.dp))
        values.forEach { v -> FilterChip(selected = v == selected, onClick = { onPick(v) }, label = { Text(label(v)) }) }
    }
}

/** The photo with four draggable corners, and a magnifier while dragging because the finger covers the corner. */
@Composable
private fun CornerPicker(photo: ImageBitmap, corners: Corners, onMove: (Int, Double, Double) -> Unit) {
    val current by rememberUpdatedState(corners)
    var dragged by remember { mutableStateOf(-1) }
    val line = MaterialTheme.colorScheme.primary
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val boxW = constraints.maxWidth.toFloat()
        val boxH = constraints.maxHeight.toFloat()
        // Room around the photo so corners at its very edge can still be grabbed.
        Canvas(
            Modifier.fillMaxSize().pointerInput(photo, boxW, boxH) {
                val pad = PAD.dp.toPx()
                val s = min((boxW - 2 * pad) / photo.width, (boxH - 2 * pad) / photo.height)
                val ox = (boxW - photo.width * s) / 2
                val oy = (boxH - photo.height * s) / 2
                var at = Offset.Zero
                detectDragGestures(
                    onDragStart = { p ->
                        val i = (0 until 4).minByOrNull { k ->
                            hypot(ox + current.x[k] * photo.width * s - p.x, oy + current.y[k] * photo.height * s - p.y)
                        } ?: return@detectDragGestures
                        dragged = i
                        at = Offset((ox + current.x[i] * photo.width * s).toFloat(), (oy + current.y[i] * photo.height * s).toFloat())
                    },
                    onDragEnd = { dragged = -1 },
                    onDragCancel = { dragged = -1 },
                ) { change, delta ->
                    change.consume()
                    at += delta
                    if (dragged >= 0) {
                        onMove(dragged, ((at.x - ox) / (photo.width * s)).toDouble(), ((at.y - oy) / (photo.height * s)).toDouble())
                    }
                }
            },
        ) {
            val pad = PAD.dp.toPx()
            val s = min((size.width - 2 * pad) / photo.width, (size.height - 2 * pad) / photo.height)
            val origin = Offset((size.width - photo.width * s) / 2, (size.height - photo.height * s) / 2)
            drawImage(photo, dstOffset = IntOffset(origin.x.roundToInt(), origin.y.roundToInt()),
                dstSize = IntSize((photo.width * s).roundToInt(), (photo.height * s).roundToInt()))
            val pts = (0 until 4).map {
                Offset(origin.x + (corners.x[it] * photo.width * s).toFloat(), origin.y + (corners.y[it] * photo.height * s).toFloat())
            }
            val path = Path().apply { moveTo(pts[0].x, pts[0].y); for (i in 1..3) lineTo(pts[i].x, pts[i].y); close() }
            drawPath(path, line.copy(alpha = 0.18f))
            drawPath(path, line, style = Stroke(2.5.dp.toPx()))
            pts.forEachIndexed { i, p ->
                drawCircle(Color.White, (if (i == dragged) 15 else 11).dp.toPx(), p)
                drawCircle(line, (if (i == dragged) 15 else 11).dp.toPx(), p, style = Stroke(3.dp.toPx()))
            }
            if (dragged >= 0) magnifier(photo, corners.x[dragged], corners.y[dragged], pts[dragged], line)
        }
    }
}

private fun DrawScope.magnifier(photo: ImageBitmap, x: Double, y: Double, finger: Offset, line: Color) {
    val side = 120.dp.toPx()
    val gap = 8.dp.toPx()
    // In the top corner on the side away from the finger.
    val left = if (finger.x < size.width / 2) size.width - side - gap else gap
    val span = (min(photo.width, photo.height) / 6).coerceAtLeast(20)
    val cx = (x * photo.width).roundToInt()
    val cy = (y * photo.height).roundToInt()
    val sx = (cx - span / 2).coerceIn(0, (photo.width - span).coerceAtLeast(0))
    val sy = (cy - span / 2).coerceIn(0, (photo.height - span).coerceAtLeast(0))
    drawRect(Color.Black, Offset(left, gap), Size(side, side))
    drawImage(photo, srcOffset = IntOffset(sx, sy), srcSize = IntSize(span, span),
        dstOffset = IntOffset(left.roundToInt(), gap.roundToInt()), dstSize = IntSize(side.roundToInt(), side.roundToInt()))
    drawRect(line, Offset(left, gap), Size(side, side), style = Stroke(2.dp.toPx()))
    val px = left + (cx - sx) * side / span
    val py = gap + (cy - sy) * side / span
    val arm = 14.dp.toPx()
    drawLine(line, Offset(px - arm, py), Offset(px + arm, py), 2.dp.toPx())
    drawLine(line, Offset(px, py - arm), Offset(px, py + arm), 2.dp.toPx())
}

private const val PAD = 22
