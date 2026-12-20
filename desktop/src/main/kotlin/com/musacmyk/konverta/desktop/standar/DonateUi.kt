package com.musacmyk.konverta.desktop.standar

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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.musacmyk.standar.Donation
import java.io.File

/** "☕ Dukung Pengembang": thanks, Saweria (+ Trakteer / GitHub Sponsors only when set) and the QRIS code. */
@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DonateSheet(donation: Donation, onClose: () -> Unit) {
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
            Button(onClick = { openUrl(donation.saweria) }, modifier = Modifier.fillMaxWidth()) {
                Text("Dukung lewat Saweria")
            }
            donation.trakteer?.let { url ->
                OutlinedButton(onClick = { openUrl(url) }, modifier = Modifier.fillMaxWidth()) { Text("Dukung lewat Trakteer") }
            }
            donation.github?.let { url ->
                OutlinedButton(onClick = { openUrl(url) }, modifier = Modifier.fillMaxWidth()) { Text("GitHub Sponsors") }
            }
            Spacer(Modifier.height(4.dp))
            Text("Atau pindai kode QR (QRIS lewat Saweria):", style = MaterialTheme.typography.labelLarge)
            Image(
                painterResource("standar/donasi_qr.png"),
                contentDescription = "Kode QR donasi Saweria",
                modifier = Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)),
            )
            TextButton(onClick = { saveQr() }) { Text("Simpan gambar QR") }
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

/** Saves the bundled QR picture wherever the user chooses. */
private fun saveQr() {
    val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Simpan gambar QR", java.awt.FileDialog.SAVE).apply {
        file = "Konverta-donasi-QR.png"
        isVisible = true
    }
    val name = dialog.file ?: return
    val target = File(dialog.directory, if (name.endsWith(".png", true)) name else "$name.png")
    runCatching {
        Thread.currentThread().contextClassLoader.getResourceAsStream("standar/donasi_qr.png")!!.use { input ->
            target.outputStream().use { input.copyTo(it) }
        }
    }
}
