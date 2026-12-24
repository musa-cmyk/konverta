package com.musacmyk.konverta.standar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.musacmyk.konverta.convert.KONVERTA
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens "Bagikan aplikasi", next to the bell. */
@Composable
fun ShareButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.Outlined.Share, contentDescription = "Bagikan aplikasi") }
}

@Composable
private fun Option(title: String, note: String, enabled: Boolean = true, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(note, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** "Bagikan aplikasi": the installed APK itself, or a link to the newest one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BagikanSheet(version: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val mb = remember { (Bagikan.apkSize(context) + 524_288) / 1_048_576 }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Bagikan ${KONVERTA.name}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Option(
                "Kirim aplikasinya (.apk)",
                "$mb MB, versi $version. Lewat Quick Share atau Bluetooth bisa tanpa internet; bisa juga lewat WhatsApp.",
                enabled = !busy,
            ) {
                busy = true
                error = null
                scope.launch {
                    try {
                        val apk = withContext(Dispatchers.IO) { Bagikan.prepareApk(context, version) }
                        Bagikan.sendApk(context, apk)
                        onClose()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Bagikan.StorageFull) {
                        error = "Penyimpanan HP penuh. Kosongkan sekitar ${mb + 5} MB dulu, atau kirim linknya saja."
                    } catch (e: Exception) {
                        error = "Aplikasi tidak bisa disiapkan. Coba lagi, atau kirim linknya saja."
                    }
                    busy = false
                }
            }
            Option(
                "Kirim link unduhan",
                "Ringan, dan teman selalu mendapat versi terbaru. Begitu diketuk, aplikasinya langsung terunduh.",
                enabled = !busy,
            ) {
                Bagikan.sendLink(context)
                onClose()
            }
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Menyiapkan aplikasi…", style = MaterialTheme.typography.bodyMedium)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Text(
                "Yang terkirim hanya aplikasinya. Login, file, dan pengaturanmu tidak ikut terkirim.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
            )
        }
    }
}
