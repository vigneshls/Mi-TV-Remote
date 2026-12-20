package com.vigneshls.mitvremote

import android.content.Context

/**
 * One of the app buttons.
 * [link] is what the remote protocol sends: an app link (https://...) or a package name.
 * [pkg] is the Android TV package that ADB opens; [keywords] find the app if the TV uses a different package name.
 */
data class AppShortcut(
    val id: String,
    val label: String,
    val link: String,
    val pkg: String,
    val color: Long,
    val keywords: List<String> = emptyList(),
    /** The app's website; some TV apps open from it when the TV refuses the package link. */
    val webLink: String = "",
) {
    /** Links to try in normal (non-ADB) mode, in order, until the TV accepts one. */
    fun launchCandidates(): List<String> =
        listOf(link, webLink, pkg).map { it.trim() }.filter { it.isNotEmpty() }
            .map { com.vigneshls.mitvremote.protocol.Remote.normaliseAppLink(it) }.distinct()
}

object AppShortcuts {
    /**
     * Defaults. Netflix, YouTube and Prime Video use the app links that the Google TV remote protocol
     * supports. The rest are launched by their Android TV package names.
     */
    val defaults = listOf(
        AppShortcut("netflix", "Netflix", "https://www.netflix.com/title", "com.netflix.ninja", 0xFFB20710, listOf("netflix")),
        AppShortcut("youtube", "YouTube", "https://www.youtube.com", "com.google.android.youtube.tv", 0xFFCC0000, listOf("youtube.tv", "youtube")),
        AppShortcut("prime", "Prime Video", "https://app.primevideo.com", "com.amazon.amazonvideo.livingroom", 0xFF00A8E1, listOf("amazonvideo", "primevideo", "avod")),
        AppShortcut("hotstar", "Hotstar", "in.startv.hotstar", "in.startv.hotstar", 0xFF1F2A6B, listOf("hotstar"), "https://www.hotstar.com"),
        AppShortcut("jiotv", "JioTV", "com.jio.media.jiotvplus", "com.jio.media.jiotvplus", 0xFF0F3CC9, listOf("jiotv", "jioplay", "jio.media.jiotv"), "https://www.jiotv.com"),
        AppShortcut("sonyliv", "Sony LIV", "com.sonyliv", "com.sonyliv", 0xFF3A3A3C, listOf("sonyliv"), "https://www.sonyliv.com"),
        AppShortcut("zee5", "ZEE5", "com.graymatrix.did", "com.graymatrix.did", 0xFF7B2FBE, listOf("graymatrix", "zee5"), "https://www.zee5.com"),
        AppShortcut("sunnxt", "Sun NXT", "com.suntv.sunnxt", "com.suntv.sunnxt", 0xFFD9480F, listOf("sunnxt", "suntv"), "https://www.sunnxt.com"),
    )

    private const val PREFS = "app_shortcuts"

    fun load(context: Context): List<AppShortcut> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return defaults.map { d ->
            d.copy(
                label = p.getString("${d.id}.label", null) ?: d.label,
                link = p.getString("${d.id}.link", null) ?: d.link,
                pkg = p.getString("${d.id}.pkg", null) ?: d.pkg,
            )
        }
    }

    fun save(context: Context, shortcuts: List<AppShortcut>) {
        val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        shortcuts.forEach {
            e.putString("${it.id}.label", it.label.trim().ifEmpty { defaults.first { d -> d.id == it.id }.label })
            e.putString("${it.id}.link", it.link.trim())
            e.putString("${it.id}.pkg", it.pkg.trim())
        }
        e.apply()
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}

/** The paired TV, kept between launches. */
data class SavedTv(val host: String, val name: String, val certSha256: String)

object TvStore {
    private const val PREFS = "tv"

    fun load(context: Context): SavedTv? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val host = p.getString("host", null) ?: return null
        val cert = p.getString("cert", null) ?: return null
        return SavedTv(host, p.getString("name", host) ?: host, cert)
    }

    fun save(context: Context, tv: SavedTv) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("host", tv.host).putString("name", tv.name).putString("cert", tv.certSha256).apply()
    }

    fun updateHost(context: Context, host: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("host", host).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}

/** How app buttons open apps. */
object LaunchSettings {
    private const val PREFS = "launch"
    fun useAdb(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("adb", false)
    fun setUseAdb(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("adb", on).apply()
}
