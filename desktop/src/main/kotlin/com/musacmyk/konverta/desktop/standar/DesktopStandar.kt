package com.musacmyk.konverta.desktop.standar

import com.musacmyk.konverta.convert.KONVERTA
import com.musacmyk.standar.Donation
import com.musacmyk.standar.DonationPrompt
import com.musacmyk.standar.KeyValueStore
import com.musacmyk.standar.NotificationItem
import com.musacmyk.standar.Notifications
import com.musacmyk.standar.Platform
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.prefs.Preferences

/** Installed version: set by the installer build (-Dkonverta.version), "1.1.0" when run from Gradle. */
val APP_VERSION: String = System.getProperty("konverta.version")?.takeIf { it.isNotBlank() } ?: "1.1.0"

/** Windows registry-backed preferences (HKCU\Software\JavaSoft\Prefs\konverta\standar). */
class PrefsStore(private val prefs: Preferences = Preferences.userRoot().node("konverta/standar")) : KeyValueStore {
    // Preferences values are limited to 8 KB; long JSON is split over numbered keys.
    override fun getString(key: String): String? {
        val parts = prefs.getInt("$key#n", -1)
        if (parts < 0) return prefs.get(key, null)
        return (0 until parts).joinToString("") { prefs.get("$key#$it", "") }
    }

    override fun putString(key: String, value: String?) {
        val old = prefs.getInt("$key#n", -1)
        for (i in 0 until old) prefs.remove("$key#$i")
        prefs.remove("$key#n")
        prefs.remove(key)
        if (value == null) return
        if (value.length <= 4000) {
            prefs.put(key, value)
        } else {
            val chunks = value.chunked(4000)
            chunks.forEachIndexed { i, c -> prefs.put("$key#$i", c) }
            prefs.putInt("$key#n", chunks.size)
        }
        runCatching { prefs.flush() }
    }
}

private val client: HttpClient by lazy {
    HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NORMAL).build()
}

/** A plain GET with a short timeout; any failure is just null (the bell then keeps its cache). */
fun httpGet(url: String): String? = runCatching {
    val req = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(5))
        .header("User-Agent", "${KONVERTA.name}/$APP_VERSION (Windows)")
        .header("Accept", "application/vnd.github+json, application/json")
        .GET().build()
    val res = client.send(req, HttpResponse.BodyHandlers.ofString())
    if (res.statusCode() == 200 && res.body().length < 1_000_000) res.body() else null
}.getOrNull()

fun openUrl(url: String) {
    runCatching { Desktop.getDesktop().browse(URI(url)) }
}

data class StandarUi(
    val items: List<NotificationItem> = emptyList(),
    val unread: Int = 0,
    val checking: Boolean = false,
    val important: NotificationItem? = null,
    val donation: Donation,
    val askDonation: Boolean = false,
)

/** Extra screens that the menu bar and the main screen can both open. */
enum class Panel { BELL, SHARE, DONATE, ABOUT }

/** Bell (notifications + updates) and donation state, same behaviour as the phone. */
class StandarModel {
    /** Which extra screen is open (null = none). */
    var panel by mutableStateOf<Panel?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = PrefsStore()
    private val notifications = Notifications(KONVERTA, Platform.WINDOWS, APP_VERSION, store, ::httpGet)
    private val prompt = DonationPrompt(store, trigger = 10)
    private val _state = MutableStateFlow(StandarUi(donation = notifications.donation()))
    val state: StateFlow<StandarUi> = _state.asStateFlow()

    init {
        scope.launch {
            publish()
            runCatching { notifications.refresh() }
            publish(takeImportant = true)
        }
    }

    private fun publish(takeImportant: Boolean = false) {
        val important = if (takeImportant) notifications.takeImportant() else null
        _state.update {
            it.copy(items = notifications.items(), unread = notifications.unreadCount(), donation = notifications.donation(),
                important = important ?: it.important)
        }
    }

    fun checkNow() {
        if (_state.value.checking) return
        _state.update { it.copy(checking = true) }
        scope.launch {
            runCatching { notifications.refresh(force = true) }
            publish()
            _state.update { it.copy(checking = false) }
        }
    }

    fun markAllRead() = scope.launch { notifications.markAllRead(); publish() }

    fun dismissImportant() {
        val item = _state.value.important ?: return
        _state.update { it.copy(important = null) }
        scope.launch { notifications.markRead(item.id); publish() }
    }

    fun recordSuccess() = scope.launch {
        if (prompt.recordSuccess()) _state.update { it.copy(askDonation = true) }
    }

    fun donateSupported() { prompt.supported(); _state.update { it.copy(askDonation = false) } }
    fun donateLater() { prompt.later(); _state.update { it.copy(askDonation = false) } }
    fun donateNever() { prompt.never(); _state.update { it.copy(askDonation = false) } }
}
