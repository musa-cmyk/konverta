package com.musacmyk.standar

/** Small key–value storage the platform provides (SharedPreferences on Android, Preferences on desktop). */
interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
    fun getLong(key: String, default: Long = 0L): Long = getString(key)?.toLongOrNull() ?: default
    fun putLong(key: String, value: Long) = putString(key, value.toString())
}

/** What the bell's list shows. */
data class NotificationItem(
    val id: String,
    val kind: Kind,
    val title: String,
    val body: String,
    val date: String,
    val pinned: Boolean,
    val read: Boolean,
    /** "Buka" link for announcements; the release page for updates. */
    val url: String?,
    /** Direct download for this platform (updates only). */
    val downloadUrl: String? = null,
) {
    enum class Kind { INFO, UPDATE, PENTING }
}

/**
 * The bell (FITUR 1). Fetches meta/info.json and the latest GitHub release at most every 6 hours, keeps the last
 * good copies, and never throws: offline simply means the cached list. Only GET requests to those two URLs.
 *
 * [fetch] is a blocking GET that returns the body or null (short timeout); call [refresh] off the main thread.
 */
class Notifications(
    private val app: AppIdentity,
    private val platform: Platform,
    private val installedVersion: String,
    private val store: KeyValueStore,
    private val fetch: (url: String) -> String?,
    private val now: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val CHECK_EVERY_MS = 6L * 60 * 60 * 1000
        private const val K_INFO = "standar.info.json"
        private const val K_RELEASE = "standar.release.json"
        private const val K_LAST = "standar.lastCheck"
        private const val K_READ = "standar.read"
        private const val K_SHOWN = "standar.importantShown"
    }

    fun dueForCheck(): Boolean = now() - store.getLong(K_LAST) >= CHECK_EVERY_MS

    /** Fetches both sources when due (or when [force]). Returns true if anything new was stored. */
    fun refresh(force: Boolean = false): Boolean {
        if (!force && !dueForCheck()) return false
        var changed = false
        val info = runCatching { fetch(app.infoUrl) }.getOrNull()
        if (info != null && Feed.parseInfo(info) != null) {
            changed = changed || info != store.getString(K_INFO)
            store.putString(K_INFO, info)
        }
        val rel = runCatching { fetch(app.latestReleaseApi) }.getOrNull()
        if (rel != null && Feed.parseRelease(rel) != null) {
            changed = changed || rel != store.getString(K_RELEASE)
            store.putString(K_RELEASE, rel)
        }
        if (info != null || rel != null) store.putLong(K_LAST, now())
        return changed
    }

    private fun readIds(): MutableSet<String> = store.getString(K_READ)?.split('\n')?.filter { it.isNotEmpty() }?.toMutableSet() ?: mutableSetOf()

    /** Pinned first, then newest first; announcements outside their version range are left out. */
    fun items(): List<NotificationItem> {
        val read = readIds()
        val out = ArrayList<NotificationItem>()
        Feed.parseRelease(store.getString(K_RELEASE))?.let { r ->
            if (SemVer.isNewer(r.version, installedVersion)) {
                val id = "update-${r.version}"
                out += NotificationItem(
                    id = id,
                    kind = NotificationItem.Kind.UPDATE,
                    title = "Update tersedia v${r.version}",
                    body = r.body.trim().ifEmpty { "Versi baru ${app.name} sudah tersedia." },
                    date = r.date,
                    pinned = true,
                    read = id in read,
                    url = r.pageUrl.ifEmpty { app.releasesPage },
                    downloadUrl = Feed.assetFor(r, platform)?.url,
                )
            }
        }
        Feed.parseInfo(store.getString(K_INFO))?.announcements.orEmpty()
            .filter { Feed.inRange(it, installedVersion) }
            .forEach { a ->
                out += NotificationItem(
                    id = a.id,
                    kind = when (a.type) {
                        "penting" -> NotificationItem.Kind.PENTING
                        "update" -> NotificationItem.Kind.UPDATE
                        else -> NotificationItem.Kind.INFO
                    },
                    title = a.title,
                    body = a.body,
                    date = a.date,
                    pinned = a.pinned,
                    read = a.id in read,
                    url = a.url,
                )
            }
        return out.sortedWith(compareByDescending<NotificationItem> { it.pinned }.thenByDescending { it.date })
    }

    fun unreadCount(): Int = items().count { !it.read }

    fun markRead(id: String) {
        val ids = readIds()
        if (ids.add(id)) store.putString(K_READ, ids.toList().takeLast(300).joinToString("\n"))
    }

    fun markAllRead() {
        val ids = readIds()
        ids += items().map { it.id }
        store.putString(K_READ, ids.toList().takeLast(300).joinToString("\n"))
    }

    /** An unread "penting" item not yet shown as a dialog; showing it is remembered so it appears once. */
    fun takeImportant(): NotificationItem? {
        val shown = store.getString(K_SHOWN)?.split('\n')?.toMutableSet() ?: mutableSetOf()
        val item = items().firstOrNull { it.kind == NotificationItem.Kind.PENTING && !it.read && it.id !in shown } ?: return null
        shown += item.id
        store.putString(K_SHOWN, shown.joinToString("\n"))
        return item
    }

    /** Donation links: from info.json when available, otherwise the built-in ones. */
    fun donation(): Donation {
        val d = Feed.parseInfo(store.getString(K_INFO))?.donation
        return Donation(
            saweria = d?.saweria?.takeIf { it.startsWith("https://") } ?: app.saweria,
            trakteer = d?.trakteer?.takeIf { it.startsWith("https://") },
            github = d?.github?.takeIf { it.startsWith("https://") },
            message = d?.message?.takeIf { it.isNotBlank() } ?: app.donationMessage,
        )
    }
}

/**
 * The gentle donation ask (FITUR 2): once, after [trigger] successful uses. "Nanti saja" asks again after 30 days;
 * "Dukung" and "Jangan tampilkan lagi" end it for good. Nothing is ever locked behind it.
 */
class DonationPrompt(
    private val store: KeyValueStore,
    private val trigger: Int = 10,
    private val now: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val SNOOZE_MS = 30L * 24 * 60 * 60 * 1000
        private const val K_COUNT = "standar.donate.count"
        private const val K_DONE = "standar.donate.done"
        private const val K_SNOOZE = "standar.donate.snoozeUntil"
    }

    val uses: Long get() = store.getLong(K_COUNT)

    /** Call after each successful use; true means "show the ask now". */
    fun recordSuccess(): Boolean {
        val n = store.getLong(K_COUNT) + 1
        store.putLong(K_COUNT, n)
        return shouldAsk()
    }

    fun shouldAsk(): Boolean {
        if (store.getString(K_DONE) == "1") return false
        if (store.getLong(K_COUNT) < trigger) return false
        val until = store.getLong(K_SNOOZE)
        return until == 0L || now() >= until
    }

    /** "Dukung": they went to the donation page; do not ask again. */
    fun supported() = store.putString(K_DONE, "1")

    /** "Nanti saja" (also closing the dialog): ask again after 30 days. */
    fun later() = store.putLong(K_SNOOZE, now() + SNOOZE_MS)

    /** "Jangan tampilkan lagi". */
    fun never() = store.putString(K_DONE, "1")
}
