package com.musacmyk.standar

/** Which download a "Update tersedia" item points to. */
enum class Platform { ANDROID, WINDOWS }

/**
 * Everything the standard features need to know about one app. Each app defines ONE of these
 * (Konverta: core/.../KonvertaIdentity.kt) and every attribution text comes from it.
 */
data class AppIdentity(
    val id: String,
    val name: String,
    val repo: String,
    val author: String,
    val brand: String,
    /** Opened by a tap on the brand name in the attribution. */
    val brandUrl: String = "https://ruangdigital-id.vercel.app/",
    val owner: String = "musa-cmyk",
    /** Built-in donation links, used when meta/info.json cannot be fetched. */
    val saweria: String = "https://saweria.co/pixeldev",
    val donationMessage: String = "Aplikasi ini gratis, tanpa iklan, dan open source. Kalau terbantu, traktir kopi pengembangnya 🙏",
) {
    val repoUrl: String get() = "https://github.com/$owner/$repo"
    val infoUrl: String get() = "https://raw.githubusercontent.com/$owner/$repo/main/meta/info.json"
    val latestReleaseApi: String get() = "https://api.github.com/repos/$owner/$repo/releases/latest"
    val releasesPage: String get() = "$repoUrl/releases/latest"
    val licenseUrl: String get() = "$repoUrl/blob/main/LICENSE"
    val noticeUrl: String get() = "$repoUrl/blob/main/NOTICE"

    /**
     * "Bagikan aplikasi": addresses that always download the newest version. The release job uploads the APK and the
     * installer a second time under these fixed names.
     */
    val apkLink: String get() = "$repoUrl/releases/latest/download/$name.apk"
    val installerLink: String get() = "$repoUrl/releases/latest/download/$name-Setup.msi"

    /** "Dibuat oleh musa-cmyk · Ruang Digital" (About screen, NOTICE). */
    val createdBy: String get() = "Dibuat oleh $author · $brand"

    /** "by musa-cmyk · Ruang Digital" (small line on the main screen). */
    val byline: String get() = "by $author · $brand"
}
