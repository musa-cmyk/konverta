package com.musacmyk.standar

import kotlin.test.Test
import kotlin.test.assertTrue

private class Mem : KeyValueStore {
    val m = HashMap<String, String>()
    override fun getString(key: String) = m[key]
    override fun putString(key: String, value: String?) {
        if (value == null) m.remove(key) else m[key] = value
    }
}

private fun check(name: String, ok: Boolean) = assertTrue(ok, name)

class StandarTest {
    @Test
    fun everything() {
    val app = AppIdentity("konverta", "Konverta", "konverta", "musa-cmyk", "Ruang Digital")
    check("identity", app.createdBy == "Dibuat oleh musa-cmyk · Ruang Digital" && app.byline == "by musa-cmyk · Ruang Digital")
    check("semver", SemVer.compare("1.1.16", "v1.1.9") > 0 && SemVer.compare("1.2", "1.2.0") == 0 && !SemVer.isNewer("build-15", "1.1.0") && SemVer.isNewer("v1.1.20", "1.1.16"))
    val info = java.io.File(System.getProperty("infoJson")).readText()
    // The real meta/info.json must always parse: unique, non-empty ids and titles, a known type.
    val real = Feed.parseInfo(info)
    check("parse info.json", real != null && real.announcements.isNotEmpty() &&
        real.announcements.all { it.id.isNotBlank() && it.title.isNotBlank() } &&
        real.announcements.map { it.id }.toSet().size == real.announcements.size)
    check("bad json → null", Json.parse("{\"a\":") == null && Feed.parseInfo("<html>") == null)
    val feed = """{"schema":1,"announcements":[
      {"id":"a","type":"info","title":"Lama","body":"x","date":"2026-01-01","pinned":false},
      {"id":"b","type":"penting","title":"Penting!","body":"y","date":"2026-02-01","pinned":false},
      {"id":"c","type":"info","title":"Pin","body":"z","date":"2025-01-01","pinned":true},
      {"id":"d","type":"info","title":"Hanya versi lama","body":"","date":"2026-03-01","maxVersion":"1.0.9"},
      {"id":"e","type":"info","title":"Hanya versi baru","body":"","date":"2026-03-02","minVersion":"1.1.10"}],
      "donation":{"saweria":"https://saweria.co/pixeldev","trakteer":"https://trakteer.id/x","github":"","message":""}}"""
    val release = """{"tag_name":"v1.1.20","name":"Konverta v1.1.20","body":"- OCR lebih cepat\n- Perbaikan","html_url":"https://github.com/musa-cmyk/konverta/releases/tag/v1.1.20","published_at":"2026-12-21T01:00:00Z",
      "assets":[{"name":"Konverta-20.apk","browser_download_url":"https://x/Konverta-20.apk"},{"name":"Konverta-Setup-20.msi","browser_download_url":"https://x/Konverta-Setup-20.msi"},{"name":"Konverta-Windows-Portable-20.zip","browser_download_url":"https://x/p.zip"}]}"""
    var t = 1_800_000_000_000L
    val store = Mem()
    var calls = 0
    var online = true
    val fetch: (String) -> String? = { url -> calls++; if (!online) null else if (url.endsWith("info.json")) feed else release }
    val n = Notifications(app, Platform.ANDROID, "1.1.16", store, fetch) { t }
    check("first refresh fetches both", n.refresh() && calls == 2)
    check("no refetch within 6h", !n.refresh() && calls == 2)
    t += Notifications.CHECK_EVERY_MS; n.refresh(); check("refetch after 6h", calls == 4)
    val items = n.items()
    check("update item first with apk", items[0].id == "update-1.1.20" && items[0].downloadUrl == "https://x/Konverta-20.apk")
    check("pinned before newer", items.indexOfFirst { it.id == "c" } < items.indexOfFirst { it.id == "b" })
    check("version filter", items.none { it.id == "d" } && items.any { it.id == "e" })
    check("unread count", n.unreadCount() == 5)
    val imp = n.takeImportant(); check("important shown once", imp?.id == "b" && n.takeImportant() == null)
    n.markRead("a"); check("mark read", n.unreadCount() == 4)
    val win = Notifications(app, Platform.WINDOWS, "1.1.16", store, fetch) { t }
    check("windows gets msi", win.items()[0].downloadUrl == "https://x/Konverta-Setup-20.msi")
    check("donation from info.json", n.donation().trakteer == "https://trakteer.id/x" && n.donation().github == null && n.donation().message.startsWith("Aplikasi ini gratis"))
    online = false; t += Notifications.CHECK_EVERY_MS
    check("offline keeps cache, no crash", !n.refresh(force = true) && n.items().size == 5)
    val throwing = Notifications(app, Platform.ANDROID, "1.1.16", Mem(), { throw RuntimeException("net") }) { t }
    check("exceptions swallowed", !throwing.refresh(force = true) && throwing.items().isEmpty() && throwing.donation().saweria == "https://saweria.co/pixeldev")
    val newest = Notifications(app, Platform.ANDROID, "1.1.20", store, fetch) { t }
    check("no update when current", newest.items().none { it.kind == NotificationItem.Kind.UPDATE })
    // donation prompt
    val ds = Mem(); var dt = 0L
    val p = DonationPrompt(ds, 10) { dt }
    val shown = (1..9).map { p.recordSuccess() }
    check("no ask before 10", shown.none { it })
    check("ask at 10", p.recordSuccess())
    p.later(); check("snoozed", !p.recordSuccess())
    dt += DonationPrompt.SNOOZE_MS; check("ask again after 30 days", p.recordSuccess())
    p.never(); dt += 10 * DonationPrompt.SNOOZE_MS; check("never again", !p.recordSuccess())
    }

    /** The fixed-name copies for "Bagikan aplikasi" must never be what the bell downloads, whatever their order. */
    @kotlin.test.Test
    fun updateIgnoresFixedNames() {
        val names = listOf("Konverta.apk", "Konverta-Setup.msi", "Konverta-1.1.40.apk", "Konverta-Setup-1.1.40.msi")
        for (order in listOf(names, names.reversed())) {
            val r = Release("1.1.40", "", "", "", "", order.map { ReleaseAsset(it, "https://x/$it") })
            kotlin.test.assertEquals("Konverta-1.1.40.apk", Feed.assetFor(r, Platform.ANDROID)?.name)
            kotlin.test.assertEquals("Konverta-Setup-1.1.40.msi", Feed.assetFor(r, Platform.WINDOWS)?.name)
        }
        val app = AppIdentity("konverta", "Konverta", "konverta", "musa-cmyk", "Ruang Digital")
        kotlin.test.assertEquals("https://github.com/musa-cmyk/konverta/releases/latest/download/Konverta.apk", app.apkLink)
        kotlin.test.assertEquals("https://github.com/musa-cmyk/konverta/releases/latest/download/Konverta-Setup.msi", app.installerLink)
    }
}
