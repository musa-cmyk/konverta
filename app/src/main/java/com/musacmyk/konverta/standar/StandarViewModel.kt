package com.musacmyk.konverta.standar

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.musacmyk.konverta.BuildConfig
import com.musacmyk.konverta.convert.KONVERTA
import com.musacmyk.standar.DonationPrompt
import com.musacmyk.standar.Donation
import com.musacmyk.standar.KeyValueStore
import com.musacmyk.standar.NotificationItem
import com.musacmyk.standar.Notifications
import com.musacmyk.standar.Platform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL

/** SharedPreferences behind the shared [KeyValueStore]. */
class PrefsStore(private val prefs: SharedPreferences) : KeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putString(key: String, value: String?) {
        prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }
}

/** A plain GET with a short timeout; any failure is just null (the bell then keeps its cache). */
fun httpGet(url: String): String? = runCatching {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 5000
        c.readTimeout = 5000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "${KONVERTA.name}/${BuildConfig.VERSION_NAME} (Android)")
        c.setRequestProperty("Accept", "application/vnd.github+json, application/json")
        if (c.responseCode != 200) return@runCatching null
        c.inputStream.use { it.readBytes().takeIf { b -> b.size < 1_000_000 }?.toString(Charsets.UTF_8) }
    } finally {
        c.disconnect()
    }
}.getOrNull()

data class StandarUi(
    val items: List<NotificationItem> = emptyList(),
    val unread: Int = 0,
    val checking: Boolean = false,
    /** An unread "penting" announcement to show once as a dialog. */
    val important: NotificationItem? = null,
    val donation: Donation,
    /** The one-time gentle donation ask. */
    val askDonation: Boolean = false,
)

/** Bell (notifications + updates) and donation state for the whole app. */
class StandarViewModel(app: Application) : AndroidViewModel(app) {
    val version: String = BuildConfig.VERSION_NAME
    private val store = PrefsStore(app.getSharedPreferences("standar", Context.MODE_PRIVATE))
    private val notifications = Notifications(KONVERTA, Platform.ANDROID, version, store, ::httpGet)
    private val prompt = DonationPrompt(store, trigger = 10)

    private val _state = MutableStateFlow(StandarUi(donation = notifications.donation()))
    val state: StateFlow<StandarUi> = _state.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            publish()
            runCatching { Bagikan.clean(app) }
            runCatching { notifications.refresh() } // at most every 6 hours
            publish(takeImportant = true)
        }
    }

    private fun publish(takeImportant: Boolean = false) {
        val important = if (takeImportant) notifications.takeImportant() else null
        _state.update {
            it.copy(
                items = notifications.items(),
                unread = notifications.unreadCount(),
                donation = notifications.donation(),
                important = important ?: it.important,
            )
        }
    }

    /** "Periksa sekarang". */
    fun checkNow() {
        if (_state.value.checking) return
        _state.update { it.copy(checking = true) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { notifications.refresh(force = true) }
            publish()
            _state.update { it.copy(checking = false) }
        }
    }

    fun markRead(id: String) = viewModelScope.launch(Dispatchers.IO) { notifications.markRead(id); publish() }

    fun markAllRead() = viewModelScope.launch(Dispatchers.IO) { notifications.markAllRead(); publish() }

    fun dismissImportant() {
        val item = _state.value.important ?: return
        _state.update { it.copy(important = null) }
        markRead(item.id)
    }

    // ------------------------------------------------------------------ donation ask

    /** Call after each conversion that produced files. */
    fun recordSuccess() = viewModelScope.launch(Dispatchers.IO) {
        if (prompt.recordSuccess()) _state.update { it.copy(askDonation = true) }
    }

    fun donateSupported() { prompt.supported(); _state.update { it.copy(askDonation = false) } }
    fun donateLater() { prompt.later(); _state.update { it.copy(askDonation = false) } }
    fun donateNever() { prompt.never(); _state.update { it.copy(askDonation = false) } }
}
