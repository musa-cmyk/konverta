package com.musacmyk.konverta.desktop.standar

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.musacmyk.konverta.convert.KONVERTA
import java.net.URLEncoder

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

/** What a friend receives: always the newest installer, plus the phone version. */
internal val SHARE_TEXT = "${KONVERTA.name}, aplikasi gratis untuk mengubah format video, audio, foto, dan PDF, juga scan dokumen.\n\n" +
    "Unduh untuk Windows:\n${KONVERTA.installerLink}\n\n" +
    "Kalau Windows memperingatkan, pilih \"More info\" lalu \"Run anyway\".\n\n" +
    "Unduh untuk HP Android:\n${KONVERTA.apkLink}"

/** "Bagikan aplikasi" on Windows: only links, there is no APK to hand over. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BagikanSheet(onClose: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Bagikan ${KONVERTA.name}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Option(
                if (copied) "Link sudah disalin ✓" else "Salin link unduhan",
                "Tempel di mana saja. Teman selalu mendapat versi terbaru, untuk Windows dan HP Android.",
            ) {
                clipboard.setText(AnnotatedString(SHARE_TEXT))
                copied = true
            }
            Option("Kirim link lewat WhatsApp", "Membuka WhatsApp dengan pesan yang sudah terisi.") {
                openUrl("https://wa.me/?text=" + URLEncoder.encode(SHARE_TEXT, "UTF-8").replace("+", "%20"))
                onClose()
            }
            Text(
                "Yang terkirim hanya link. Login, file, dan pengaturanmu tidak ikut terkirim.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
            )
        }
    }
}
