package com.musacmyk.konverta.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.musacmyk.konverta.convert.AutoShutter
import com.musacmyk.konverta.convert.Corners
import com.musacmyk.konverta.convert.DocScanner
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Konverta's own document camera: outlines the paper live and, with "Otomatis" on, takes the picture once the page
 * lies still. Several pages can be shot in a row; [shots] survives turning the phone.
 */
@Composable
fun CameraScreen(shots: MutableList<Uri>, auto: Boolean, onAuto: (Boolean) -> Unit, onDone: (List<Uri>) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    fun allowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(allowed()) }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    BackHandler { onClose() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            Finder(shots, auto, onAuto, onDone, onClose)
        } else if (asked) {
            Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Konverta perlu izin kamera untuk memotret dokumen. Foto hanya diproses di HP ini.", color = Color.White, textAlign = TextAlign.Center)
                Button(onClick = { ask.launch(Manifest.permission.CAMERA) }) { Text("Izinkan kamera") }
                TextButton(onClick = {
                    // After a second "no" Android stops asking; only the settings page helps then.
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                    onClose()
                }) { Text("Buka pengaturan izin") }
                TextButton(onClick = onClose) { Text("Kembali") }
            }
        }
    }
}

@Composable
private fun Finder(shots: MutableList<Uri>, auto: Boolean, onAuto: (Boolean) -> Unit, onDone: (List<Uri>) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val owner = LocalLifecycleOwner.current
    val autoNow by rememberUpdatedState(auto)
    var corners by remember { mutableStateOf<Corners?>(null) }
    var readiness by remember { mutableStateOf(0f) }
    var ratio by remember { mutableStateOf(3f / 4f) }
    var busy by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val shutter = remember { AutoShutter() }
    val fourThree = remember {
        ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
    }
    val capture = remember { ImageCapture.Builder().setResolutionSelector(fourThree).build() }
    val main = remember { ContextCompat.getMainExecutor(context) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    fun shoot() {
        if (busy) return
        busy = true
        val file = newPhotoFile(context)
        capture.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), main, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                busy = false
                shots += FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                message = "Halaman ${shots.size} tersimpan"
            }

            override fun onError(e: ImageCaptureException) {
                busy = false
                file.delete()
                message = "Gagal memotret, coba lagi"
            }
        })
    }
    val shootNow by rememberUpdatedState(::shoot)

    DisposableEffect(owner) {
        val worker = Executors.newSingleThreadExecutor()
        var provider: ProcessCameraProvider? = null
        var gone = false
        val analysis = ImageAnalysis.Builder().setResolutionSelector(fourThree)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        analysis.setAnalyzer(worker) { frame ->
            val found = runCatching { frame.use { findCorners(it) } }.getOrNull()
            if (found != null) main.execute {
                if (gone) return@execute
                ratio = found.second
                corners = found.first
                val fire = autoNow && !busy && shutter.onFrame(found.first, SystemClock.elapsedRealtime())
                readiness = if (autoNow) shutter.readiness else 0f
                if (fire) shootNow()
            }
        }
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (gone) return@addListener
            runCatching {
                val p = future.get()
                provider = p
                val preview = Preview.Builder().setResolutionSelector(fourThree).build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val back = if (p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA
                else CameraSelector.DEFAULT_FRONT_CAMERA
                p.unbindAll()
                camera = p.bindToLifecycle(owner, back, preview, capture, analysis)
            }.onFailure { message = "Kamera tidak bisa dibuka. Tutup aplikasi lain yang memakai kamera, lalu coba lagi." }
        }, main)
        onDispose {
            gone = true
            analysis.clearAnalyzer()
            provider?.unbind(capture, analysis)
            provider?.unbindAll()
            worker.shutdown()
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onClose) { Text("Batal", color = Color.White) }
            Box(Modifier.weight(1f))
            val chip = FilterChipDefaults.filterChipColors(labelColor = Color.White)
            FilterChip(selected = auto, onClick = { onAuto(!auto) }, label = { Text("Jepret otomatis") }, colors = chip)
            if (camera?.cameraInfo?.hasFlashUnit() == true) {
                FilterChip(selected = torch, onClick = { torch = !torch; camera?.cameraControl?.enableTorch(torch) },
                    label = { Text("Senter") }, colors = chip)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(ratio)) {
                AndroidView({ previewView }, Modifier.fillMaxSize())
                val c = corners
                if (c != null) Canvas(Modifier.fillMaxSize()) {
                    val color = lerp(Violet400, Teal500, readiness)
                    val path = Path().apply {
                        moveTo((c.x[0] * size.width).toFloat(), (c.y[0] * size.height).toFloat())
                        for (i in 1..3) lineTo((c.x[i] * size.width).toFloat(), (c.y[i] * size.height).toFloat())
                        close()
                    }
                    drawPath(path, color.copy(alpha = 0.2f + 0.2f * readiness))
                    drawPath(path, color, style = Stroke(4.dp.toPx()))
                }
            }
        }
        Text(
            when {
                busy -> "Memotret…"
                corners == null -> message ?: "Arahkan ke kertas. Tepi paling mudah dikenali di atas alas gelap."
                auto && readiness > 0f -> "Tahan sebentar…"
                else -> message ?: if (auto) "Kertas ditemukan, tahan HP diam" else "Kertas ditemukan"
            },
            color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (shots.isNotEmpty()) TextButton(onClick = { shots.removeAt(shots.lastIndex); message = "Foto terakhir dihapus" }, enabled = !busy) {
                    Text("Hapus terakhir", color = Color.White, textAlign = TextAlign.Center)
                }
            }
            Box(
                Modifier.size(74.dp).border(4.dp, Color.White, CircleShape).padding(8.dp).clip(CircleShape)
                    .background(if (busy) Color.Gray else Color.White)
                    .semantics { contentDescription = "Potret" }
                    .clickable(enabled = !busy) { shutter.onManualShot(); shoot() },
            )
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (shots.isNotEmpty()) Button(onClick = { onDone(shots.toList()) }, enabled = !busy) { Text("Lanjut (${shots.size})") }
            }
        }
    }
}

/** Paper corners in an upright view of the frame, and that view's width/height ratio. */
private fun findCorners(frame: ImageProxy): Pair<Corners?, Float> {
    val plane = frame.planes[0]
    val buffer = plane.buffer
    val row = plane.rowStride
    val pixel = plane.pixelStride
    val w = frame.width
    val h = frame.height
    val turn = frame.imageInfo.rotationDegrees
    val sideways = turn == 90 || turn == 270
    val uw = if (sideways) h else w
    val uh = if (sideways) w else h
    val quad = DocScanner.findPage(uw, uh) { x, y ->
        val sx: Int
        val sy: Int
        when (turn) {
            90 -> { sx = y; sy = h - 1 - x }
            180 -> { sx = w - 1 - x; sy = h - 1 - y }
            270 -> { sx = w - 1 - y; sy = x }
            else -> { sx = x; sy = y }
        }
        buffer.get(sy * row + sx * pixel).toInt() and 255
    }
    return quad?.let { Corners.of(it, uw, uh) } to uw.toFloat() / uh
}

private fun newPhotoFile(context: Context): File {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    // Old shots are only needed while they are being converted.
    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24L * 3600 * 1000 }?.forEach { it.delete() }
    val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm.ss.SSS", Locale.ROOT).format(Date())
    return File(dir, "Foto Konverta $stamp.jpg")
}
