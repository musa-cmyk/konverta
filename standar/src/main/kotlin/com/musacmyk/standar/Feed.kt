package com.musacmyk.standar

/** One entry of meta/info.json → "announcements". */
data class Announcement(
    val id: String,
    val type: String, // info | update | penting
    val title: String,
    val body: String,
    val url: String?,
    val date: String,
    val minVersion: String?,
    val maxVersion: String?,
    val pinned: Boolean,
)

/** meta/info.json → "donation". Empty links are hidden. */
data class Donation(val saweria: String, val trakteer: String?, val github: String?, val message: String)

data class Info(val announcements: List<Announcement>, val donation: Donation?)

data class ReleaseAsset(val name: String, val url: String)

data class Release(val version: String, val name: String, val body: String, val pageUrl: String, val date: String, val assets: List<ReleaseAsset>)

object Feed {
    fun parseInfo(json: String?): Info? {
        val root = json?.let { Json.parse(it) } as? Map<*, *> ?: return null
        val list = (root["announcements"] as? List<*>).orEmpty().mapNotNull { a ->
            val m = a as? Map<*, *> ?: return@mapNotNull null
            val id = m.str("id") ?: return@mapNotNull null
            Announcement(
                id = id,
                type = m.str("type")?.lowercase() ?: "info",
                title = m.str("title") ?: "",
                body = m.str("body") ?: "",
                url = m.str("url"),
                date = m.str("date") ?: "",
                minVersion = m.str("minVersion"),
                maxVersion = m.str("maxVersion"),
                pinned = m.bool("pinned"),
            )
        }
        val d = root["donation"] as? Map<*, *>
        val donation = d?.let {
            Donation(
                saweria = it.str("saweria") ?: "",
                trakteer = it.str("trakteer"),
                github = it.str("github"),
                message = it.str("message") ?: "",
            )
        }
        return Info(list, donation)
    }

    fun parseRelease(json: String?): Release? {
        val m = json?.let { Json.parse(it) } as? Map<*, *> ?: return null
        val tag = m.str("tag_name") ?: return null
        val assets = (m["assets"] as? List<*>).orEmpty().mapNotNull { a ->
            val am = a as? Map<*, *> ?: return@mapNotNull null
            ReleaseAsset(am.str("name") ?: return@mapNotNull null, am.str("browser_download_url") ?: return@mapNotNull null)
        }
        return Release(
            version = tag.removePrefix("v").removePrefix("V"),
            name = m.str("name") ?: tag,
            body = m.str("body") ?: "",
            pageUrl = m.str("html_url") ?: "",
            date = (m.str("published_at") ?: "").take(10),
            assets = assets,
        )
    }

    /**
     * The file to download for this platform: .apk on Android; .msi, else .exe, on Windows. A release also holds copies
     * under a fixed name for "Bagikan aplikasi"; an update takes the file that carries the release's own version.
     */
    fun assetFor(release: Release, platform: Platform): ReleaseAsset? = when (platform) {
        Platform.ANDROID -> pick(release, ".apk")
        Platform.WINDOWS -> pick(release, ".msi") ?: pick(release, ".exe")
    }

    private fun pick(release: Release, ending: String): ReleaseAsset? {
        val fitting = release.assets.filter { it.name.endsWith(ending, ignoreCase = true) }
        return fitting.firstOrNull { release.version in it.name } ?: fitting.firstOrNull()
    }

    /** True when [version] lies inside the announcement's minVersion..maxVersion (each optional). */
    fun inRange(a: Announcement, version: String): Boolean {
        a.minVersion?.let { if (SemVer.compare(version, it) < 0) return false }
        a.maxVersion?.let { if (SemVer.compare(version, it) > 0) return false }
        return true
    }
}

/** Semantic versions like "1.1.16" or "v1.2.0-beta"; missing parts count as 0. */
object SemVer {
    fun parse(v: String): List<Int>? {
        val core = v.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        if (core.isEmpty()) return null
        val parts = core.split('.').map { it.toIntOrNull() ?: return null }
        return parts
    }

    /** Negative when a < b, 0 when equal or unreadable, positive when a > b. */
    fun compare(a: String, b: String): Int {
        val x = parse(a) ?: return 0
        val y = parse(b) ?: return 0
        for (k in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrNull(k) ?: 0) - (y.getOrNull(k) ?: 0)
            if (d != 0) return d
        }
        return 0
    }

    fun isNewer(candidate: String, installed: String): Boolean =
        parse(candidate) != null && parse(installed) != null && compare(candidate, installed) > 0
}
