package com.musacmyk.konverta.desktop.standar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.musacmyk.standar.AppIdentity

/** One bundled component and its licence, for the About screen. */
data class Component(val name: String, val license: String, val url: String)

/** Windows build: what ships inside the installer. */
val WINDOWS_COMPONENTS = listOf(
    Component("FFmpeg (build BtbN, kode sumber: ffmpeg.org)", "GPL-3.0-or-later", "https://github.com/BtbN/FFmpeg-Builds"),
    Component("Apache PDFBox", "Apache-2.0", "https://pdfbox.apache.org"),
    Component("Tesseract OCR + Tess4J", "Apache-2.0", "https://github.com/nguyenq/tess4j"),
    Component("TwelveMonkeys ImageIO", "BSD-3-Clause", "https://github.com/haraldk/TwelveMonkeys"),
    Component("jai-imageio-core", "BSD-3-Clause", "https://github.com/jai-imageio/jai-imageio-core"),
    Component("metadata-extractor", "Apache-2.0", "https://github.com/drewnoakes/metadata-extractor"),
    Component("Compose Multiplatform, Kotlin", "Apache-2.0", "https://github.com/JetBrains/compose-multiplatform"),
    Component("Java runtime (OpenJDK)", "GPL-2.0 + Classpath Exception", "https://openjdk.org"),
    Component("Ide awal: Filee oleh KnifeLemon", "MIT", "https://github.com/KnifeLemon/Filee"),
)

/** "Tentang": name, version, the attribution (GPL-3.0 §7b), links, licences and the update check. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutSheet(
    app: AppIdentity,
    version: String,
    components: List<Component>,
    onCheckUpdate: () -> Unit,
    onDonate: () -> Unit,
    onClose: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(app.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("Versi $version", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                Text(kredit(app.createdBy, app), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("Gratis, tanpa iklan, open source.", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = onCheckUpdate, modifier = Modifier.fillMaxWidth()) { Text("Periksa pembaruan") }
            OutlinedButton(onClick = onDonate, modifier = Modifier.fillMaxWidth()) { Text("☕ Dukung Pengembang") }
            HorizontalDivider()
            LinkRow("Kode sumber", app.repoUrl) { openUrl(it) }
            LinkRow("Donasi", app.saweria) { openUrl(it) }
            LinkRow("Lisensi: GPL-3.0-or-later", app.licenseUrl) { openUrl(it) }
            LinkRow("Ketentuan tambahan & pihak ketiga (NOTICE)", app.noticeUrl) { openUrl(it) }
            HorizontalDivider()
            Text("Komponen pihak ketiga", style = MaterialTheme.typography.titleSmall)
            components.forEach { c ->
                TextButton(onClick = { openUrl(c.url) }) {
                    Text("${c.name} · ${c.license}", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(
                "Program ini perangkat lunak bebas: kamu boleh membagikan dan mengubahnya menurut GNU GPL versi 3 atau " +
                    "yang lebih baru, tanpa jaminan apa pun. Salinan dan turunan wajib tetap menampilkan atribusi di atas " +
                    "beserta tautan ke repositori asli.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun LinkRow(label: String, url: String, open: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        TextButton(onClick = { open(url) }) {
            Column {
                Text(label, style = MaterialTheme.typography.labelLarge)
                Text(url.removePrefix("https://"), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
