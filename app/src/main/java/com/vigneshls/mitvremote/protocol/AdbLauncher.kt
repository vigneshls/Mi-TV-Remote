package com.vigneshls.mitvremote.protocol

import dadb.AdbKeyPair
import dadb.Dadb
import java.io.Closeable
import java.io.File

/**
 * Opens apps on the TV over ADB (the TV's "USB debugging" / network debugging, TCP port 5555).
 *
 * Some Android TVs, including older Mi TV firmware, accept remote key presses but ignore the
 * remote protocol's "open app" message. ADB works on all of them once debugging is switched on
 * and the TV has allowed this phone once.
 */
class AdbLauncher(private val keyDir: File) : Closeable {
    private var dadb: Dadb? = null
    private var host: String? = null
    private var installed: List<String>? = null

    private fun keyPair(): AdbKeyPair {
        val priv = File(keyDir, "adbkey")
        val pub = File(keyDir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) {
            keyDir.mkdirs()
            AdbKeyPair.generate(priv, pub)
        }
        return AdbKeyPair.read(priv, pub)
    }

    /**
     * Connects (or reuses the connection). The first time, the TV shows "Allow USB debugging?";
     * [authTimeoutMs] is how long we wait for the person to press OK on the TV.
     */
    @Synchronized
    fun connect(tvHost: String, authTimeoutMs: Int = 60_000): Dadb {
        dadb?.let { if (host == tvHost && runCatching { it.shell("echo ok").exitCode == 0 }.getOrDefault(false)) return it }
        close()
        val d = try {
            Dadb.create(tvHost, ADB_PORT, keyPair(), CONNECT_TIMEOUT_MS, authTimeoutMs)
        } catch (e: Exception) {
            throw AdbUnavailableException(e)
        }
        dadb = d
        host = tvHost
        installed = null
        return d
    }

    /**
     * Opens the app, choosing the installed package that best matches [preferredPackage] / [keywords].
     * Returns the package opened. The app list is read again once before giving up, in case an app
     * was installed since we last looked.
     */
    @Synchronized
    fun launch(tvHost: String, preferredPackage: String, keywords: List<String>): String {
        val d = connect(tvHost)
        val pkg = resolveOn(d, preferredPackage, keywords, refresh = false)
            ?: resolveOn(d, preferredPackage, keywords, refresh = true)
            ?: throw AppNotInstalledException(preferredPackage)
        val component = launchable!![pkg]
        if (component != null) {
            for (category in CATEGORIES) {
                val out = d.shell("am start -a android.intent.action.MAIN -c $category -n '$component'").allOutput
                if (!out.contains("Error", ignoreCase = true) && !out.contains("Exception")) return pkg
            }
        }
        for (category in CATEGORIES) {
            val out = d.shell("monkey -p $pkg -c $category 1").allOutput
            if (!out.contains("No activities found", ignoreCase = true) && !out.contains("aborted", ignoreCase = true)) return pkg
        }
        throw ProtocolException("The TV has $pkg but couldn't open it")
    }

    private var launchable: Map<String, String>? = null

    private fun resolveOn(d: Dadb, preferredPackage: String, keywords: List<String>, refresh: Boolean): String? {
        if (refresh || installed == null || launchable == null) {
            installed = listPackages(d)
            launchable = listLaunchable(d)
        }
        return resolvePackage(installed!!, launchable!!.keys.toList(), preferredPackage, keywords)
    }

    /** Apps the TV can open (package -> component), TV-style apps first. */
    private fun listLaunchable(d: Dadb): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (category in CATEGORIES) {
            val out = runCatching { d.shell("cmd package query-activities --brief -a android.intent.action.MAIN -c $category").allOutput }.getOrDefault("")
            parseComponents(out).forEach { (pkg, comp) -> result.putIfAbsent(pkg, comp) }
        }
        return result
    }

    /** Which installed package a button would open, re-reading the TV's app list. Null if none matches. */
    @Synchronized
    fun resolve(tvHost: String, preferredPackage: String, keywords: List<String>, refresh: Boolean): String? =
        resolveOn(connect(tvHost), preferredPackage, keywords, refresh)

    /** Apps on the TV that can be opened, for the "Choose from TV" list. */
    @Synchronized
    fun tvApps(tvHost: String): List<String> {
        val d = connect(tvHost)
        installed = listPackages(d)
        launchable = listLaunchable(d)
        val apps = launchable!!.keys.ifEmpty { installed!! }
        return apps.filterNot { it in SYSTEM_NOISE }.sorted()
    }

    /** Opens the app's page in the TV's Play Store so it can be installed. */
    @Synchronized
    fun openStorePage(tvHost: String, pkg: String) {
        require(PACKAGE_NAME.matches(pkg)) { "Not a package name" }
        connect(tvHost).shell("am start -a android.intent.action.VIEW -d 'market://details?id=$pkg'")
    }

    /** Types [text] into the focused field on the TV. Returns false if the text can't be typed over ADB. */
    @Synchronized
    fun typeText(tvHost: String, text: String, pressEnter: Boolean): Boolean {
        val cmd = TextInput.adbInputTextCommand(text) ?: return false
        val d = connect(tvHost)
        d.shell(cmd)
        if (pressEnter) d.shell("input keyevent ${TextInput.KEYCODE_ENTER}")
        return true
    }

    @Synchronized
    fun installedPackages(tvHost: String): List<String> {
        val d = connect(tvHost)
        return listPackages(d).also { installed = it }
    }

    private fun listPackages(d: Dadb): List<String> = parsePackageList(d.shell("pm list packages").allOutput)

    @Synchronized
    override fun close() {
        runCatching { dadb?.close() }
        dadb = null
        host = null
    }

    companion object {
        const val ADB_PORT = 5555
        private val CATEGORIES = listOf("android.intent.category.LEANBACK_LAUNCHER", "android.intent.category.LAUNCHER")
        private val SYSTEM_NOISE = setOf("com.android.tv.settings", "com.android.settings")
        const val CONNECT_TIMEOUT_MS = 5_000

        private val PACKAGE_NAME = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

        fun parsePackageList(output: String): List<String> =
            output.lineSequence().map { it.trim() }.filter { it.startsWith("package:") }
                .map { it.removePrefix("package:").trim() }.filter { PACKAGE_NAME.matches(it) }.toList()

        /**
         * Picks the package to open: the preferred one if installed, otherwise the first installed
         * package containing one of [keywords] (so a TV build with a slightly different package
         * name still works). Only real package names are ever put on the shell command line.
         */
        fun resolvePackage(installed: List<String>, preferredPackage: String, keywords: List<String>): String? =
            resolvePackage(installed, emptyList(), preferredPackage, keywords)

        /**
         * As above, but prefers apps that can be opened from the home screen ([launchable]),
         * so a keyword never picks a background service package over the real app.
         */
        fun resolvePackage(installed: List<String>, launchable: List<String>, preferredPackage: String, keywords: List<String>): String? {
            val pref = preferredPackage.trim()
            if (pref.isNotEmpty() && (pref in installed || pref in launchable)) return pref
            val ks = keywords.map { it.lowercase() }.filter { it.isNotBlank() }
            for (pool in listOf(launchable, installed)) {
                for (k in ks) pool.firstOrNull { it.lowercase().contains(k) }?.let { return it }
            }
            return null
        }

        private val COMPONENT = Regex("([A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+)/([A-Za-z0-9_.$]+)")

        /** Reads "package/activity" names from `cmd package query-activities` output. */
        fun parseComponents(output: String): List<Pair<String, String>> =
            COMPONENT.findAll(output).map { it.groupValues[1] to it.value }.toList()
    }
}

class AdbUnavailableException(cause: Throwable?) : ProtocolException(
    "Couldn't connect to the TV's ADB. Turn on USB debugging on the TV and press OK on the \"Allow debugging\" prompt.",
    cause,
)

class AppNotInstalledException(val pkg: String) : ProtocolException("That app isn't installed on the TV.")
