package com.musacmyk.konverta.standar

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.musacmyk.konverta.R
import com.musacmyk.standar.Donation
import java.io.File

/** "☕ Dukung Pengembang": thanks, Saweria (+ Trakteer / GitHub Sponsors only when set) and the QRIS code. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DonateSheet(donation: Donation, onClose: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("☕ Dukung Pengembang", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(donation.message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Text(
                "Semua fitur tetap gratis, dengan atau tanpa donasi.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
            Spacer(Modifier.height(4.dp))
            Button(onClick = { openUrl(context, donation.saweria) }, modifier = Modifier.fillMaxWidth()) {
                Text("Dukung lewat Saweria")
            }
            donation.trakteer?.let { url ->
                OutlinedButton(onClick = { openUrl(context, url) }, modifier = Modifier.fillMaxWidth()) { Text("Dukung lewat Trakteer") }
            }
            donation.github?.let { url ->
                OutlinedButton(onClick = { openUrl(context, url) }, modifier = Modifier.fillMaxWidth()) { Text("GitHub Sponsors") }
            }
            Spacer(Modifier.height(4.dp))
            Text("Atau pindai kode QR (QRIS lewat Saweria):", style = MaterialTheme.typography.labelLarge)
            Image(
                painterResource(R.drawable.donasi_qr),
                contentDescription = "Kode QR donasi Saweria",
                modifier = Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)),
            )
            TextButton(onClick = { saveQr(context) }) { Text("Simpan gambar QR") }
        }
    }
}

/** The gentle one-time ask after 10 successful conversions. Closing it counts as "Nanti saja". */
@Composable
fun DonationAskDialog(onSupport: () -> Unit, onLater: () -> Unit, onNever: () -> Unit) {
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text("Konverta membantu? ☕") },
        text = {
            Text(
                "Kamu sudah 10 kali berhasil mengonversi file. Konverta gratis, tanpa iklan, dan semua fiturnya tetap terbuka. " +
                    "Kalau mau, kamu bisa mentraktir kopi pengembangnya.",
            )
        },
        confirmButton = { Button(onClick = onSupport) { Text("Dukung") } },
        dismissButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onLater) { Text("Nanti saja") }
                TextButton(onClick = onNever) { Text("Jangan tampilkan lagi") }
            }
        },
    )
}

/** Copies the bundled QR picture to Pictures/Konverta so it can be opened from an e-wallet app. */
private fun saveQr(context: Context) {
    val ok = runCatching {
        val name = "Konverta-donasi-QR.png"
        context.resources.openRawResource(R.drawable.donasi_qr).use { input ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Konverta")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("no uri")
                context.contentResolver.openOutputStream(uri)!!.use { input.copyTo(it) }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Konverta").apply { mkdirs() }
                File(dir, name).outputStream().use { input.copyTo(it) }
            }
        }
    }.isSuccess
    Toast.makeText(context, if (ok) "QR disimpan di Pictures/Konverta" else "Gagal menyimpan QR", Toast.LENGTH_SHORT).show()
}
