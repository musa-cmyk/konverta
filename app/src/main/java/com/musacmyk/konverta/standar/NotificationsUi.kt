package com.musacmyk.konverta.standar

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.musacmyk.standar.NotificationItem

/** Opens a web link in the browser; never crashes when no browser is there. */
fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Tidak ada browser untuk membuka tautan", Toast.LENGTH_SHORT).show()
    }
}

/** Bell with the number of unread items. */
@Composable
fun BellButton(unread: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 9) "9+" else unread.toString()) } }) {
            Icon(Icons.Outlined.Notifications, contentDescription = if (unread > 0) "Notifikasi, $unread belum dibaca" else "Notifikasi")
        }
    }
}

private fun kindLabel(k: NotificationItem.Kind) = when (k) {
    NotificationItem.Kind.INFO -> "Info"
    NotificationItem.Kind.UPDATE -> "Update"
    NotificationItem.Kind.PENTING -> "Penting"
}

/** The list behind the bell. The caller marks everything read when it closes, so "baru" stays visible while open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsSheet(ui: StandarUi, onCheck: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Notifikasi", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (ui.checking) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                TextButton(onClick = onCheck, enabled = !ui.checking) { Text("Periksa sekarang") }
            }
            if (ui.items.isEmpty()) {
                Text(
                    "Belum ada notifikasi. Info dan versi baru akan muncul di sini.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 24.dp)) {
                items(ui.items, key = { it.id }) { item ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = when {
                                item.kind == NotificationItem.Kind.UPDATE -> MaterialTheme.colorScheme.primaryContainer
                                item.kind == NotificationItem.Kind.PENTING -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    (if (item.pinned) "📌 " else "") + kindLabel(item.kind) + if (item.read) "" else " · baru",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(item.date, style = MaterialTheme.typography.labelSmall)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(item.title, fontWeight = if (item.read) FontWeight.Medium else FontWeight.Bold)
                            if (item.body.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(item.body, style = MaterialTheme.typography.bodySmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                if (item.kind == NotificationItem.Kind.UPDATE && item.id.startsWith("update-")) {
                                    FilledTonalButton(onClick = { openUrl(context, item.downloadUrl ?: item.url ?: return@FilledTonalButton) }) {
                                        Text(if (item.downloadUrl != null) "Unduh APK" else "Buka halaman rilis")
                                    }
                                    if (item.downloadUrl != null && item.url != null) {
                                        TextButton(onClick = { openUrl(context, item.url!!) }) { Text("Lihat rilis") }
                                    }
                                } else if (item.url != null) {
                                    TextButton(onClick = { openUrl(context, item.url!!) }) { Text("Buka") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A "penting" announcement, shown once when the app opens. */
@Composable
fun ImportantDialog(item: NotificationItem, onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(item.title) },
        text = { Text(item.body) },
        confirmButton = { TextButton(onClick = onClose) { Text("Tutup") } },
        dismissButton = item.url?.let { url ->
            { TextButton(onClick = { openUrl(context, url); onClose() }) { Text("Buka") } }
        },
    )
}
