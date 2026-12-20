package com.vigneshls.mitvremote.protocol

import com.vigneshls.mitvremote.AppShortcuts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbLauncherTest {
    private val pmOutput = """
        package:com.android.tv.settings
        package:com.netflix.ninja
        package:com.google.android.youtube.tv
        package:com.amazon.amazonvideo.livingroom
        package:in.startv.hotstartvonly
        package:com.jio.jioplay.tv
        package:com.sonyliv
        package:com.graymatrix.did
        package:com.suntv.sunnxt
        package:bad name; reboot
    """.trimIndent()

    @Test fun parsesPackageListAndDropsAnythingThatIsntAPackageName() {
        val pkgs = AdbLauncher.parsePackageList(pmOutput)
        assertEquals(9, pkgs.size)
        assertTrue(pkgs.none { it.contains(' ') || it.contains(';') })
    }

    @Test fun everyDefaultButtonResolvesOnATypicalTv() {
        val pkgs = AdbLauncher.parsePackageList(pmOutput)
        val resolved = AppShortcuts.defaults.associate { it.id to AdbLauncher.resolvePackage(pkgs, it.pkg, it.keywords) }
        assertEquals("com.netflix.ninja", resolved["netflix"])
        assertEquals("com.google.android.youtube.tv", resolved["youtube"])
        assertEquals("com.amazon.amazonvideo.livingroom", resolved["prime"])
        // Different package name on this TV: found by keyword
        assertEquals("in.startv.hotstartvonly", resolved["hotstar"])
        assertEquals("com.jio.jioplay.tv", resolved["jiotv"])
        assertEquals("com.sonyliv", resolved["sonyliv"])
        assertEquals("com.graymatrix.did", resolved["zee5"])
        assertEquals("com.suntv.sunnxt", resolved["sunnxt"])
    }

    @Test fun missingAppIsNull() {
        assertNull(AdbLauncher.resolvePackage(listOf("com.netflix.ninja"), "com.sonyliv", listOf("sonyliv")))
    }

    @Test fun parsesQueryActivitiesOutput() {
        // Shape of `cmd package query-activities --brief` output on Android 9 / 10
        val out = """
            3 activities found:
              Activity #0:
                priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=false
                com.suntv.sunnxt/com.suntv.sunnxt.ui.SplashActivity
              Activity #1:
                priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=false
                com.graymatrix.did/.tv.MainActivity
              Activity #2:
                priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=false
                com.example.app/com.example.app.Outer${'$'}Inner
        """.trimIndent()
        val comps = AdbLauncher.parseComponents(out)
        assertEquals(listOf("com.suntv.sunnxt", "com.graymatrix.did", "com.example.app"), comps.map { it.first })
        assertEquals("com.graymatrix.did/.tv.MainActivity", comps[1].second)
    }

    @Test fun keywordPrefersLaunchableAppOverBackgroundPackage() {
        val installed = listOf("com.sonyliv.tvservice", "com.sonyliv")
        val launchable = listOf("com.sonyliv")
        assertEquals("com.sonyliv", AdbLauncher.resolvePackage(installed, launchable, "com.sonyliv.androidtv", listOf("sonyliv")))
    }

    @Test fun normalModeTriesPackageLinkThenWebsite() {
        val sun = AppShortcuts.defaults.first { it.id == "sunnxt" }
        assertEquals(listOf("market://launch?id=com.suntv.sunnxt", "https://www.sunnxt.com"), sun.launchCandidates())
        val yt = AppShortcuts.defaults.first { it.id == "youtube" }
        assertEquals("https://www.youtube.com", yt.launchCandidates().first())
    }
}
