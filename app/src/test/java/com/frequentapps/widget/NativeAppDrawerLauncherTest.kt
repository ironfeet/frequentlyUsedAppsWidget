package com.frequentapps.widget

import android.content.Intent
import com.frequentapps.widget.drawer.DrawerIconTarget
import com.frequentapps.widget.drawer.NativeAppDrawerLauncher
import org.junit.Assert.assertEquals
import org.junit.Test

class NativeAppDrawerLauncherTest {

    @Test
    fun resolveCandidatePackagesDeduplicatesPixelLauncherWhenDefault() {
        val candidates = NativeAppDrawerLauncher.resolveCandidatePackages(
            defaultHomePackage = NativeAppDrawerLauncher.PIXEL_LAUNCHER_PACKAGE,
            selfPackage = "com.frequentapps.widget"
        )
        assertEquals(
            listOf(NativeAppDrawerLauncher.PIXEL_LAUNCHER_PACKAGE, null),
            candidates
        )
    }

    @Test
    fun resolveCandidatePackagesPrioritizesThirdPartyDefaultLauncher() {
        val candidates = NativeAppDrawerLauncher.resolveCandidatePackages(
            defaultHomePackage = "com.microsoft.launcher",
            selfPackage = "com.frequentapps.widget"
        )
        assertEquals(
            listOf(
                "com.microsoft.launcher",
                NativeAppDrawerLauncher.PIXEL_LAUNCHER_PACKAGE,
                null
            ),
            candidates
        )
    }

    @Test
    fun resolveCandidatePackagesExcludesSelfAndNullDefault() {
        assertEquals(
            listOf(NativeAppDrawerLauncher.PIXEL_LAUNCHER_PACKAGE, null),
            NativeAppDrawerLauncher.resolveCandidatePackages(
                defaultHomePackage = "com.frequentapps.widget",
                selfPackage = "com.frequentapps.widget"
            )
        )
        assertEquals(
            listOf(NativeAppDrawerLauncher.PIXEL_LAUNCHER_PACKAGE, null),
            NativeAppDrawerLauncher.resolveCandidatePackages(
                defaultHomePackage = null,
                selfPackage = "com.frequentapps.widget"
            )
        )
    }

    @Test
    fun drawerIconTargetFromIdParsesAndDefaultsSafely() {
        assertEquals(DrawerIconTarget.BUILT_IN, DrawerIconTarget.fromId("built_in"))
        assertEquals(DrawerIconTarget.NATIVE_LAUNCHER, DrawerIconTarget.fromId("native_launcher"))
        assertEquals(DrawerIconTarget.BUILT_IN, DrawerIconTarget.fromId("unknown"))
        assertEquals(DrawerIconTarget.BUILT_IN, DrawerIconTarget.fromId(null))
    }

    @Test
    fun launchFlagsAvoidResetTaskIfNeeded() {
        assertEquals(
            true,
            (NativeAppDrawerLauncher.LAUNCH_FLAGS and Intent.FLAG_ACTIVITY_NEW_TASK) != 0
        )
        assertEquals(
            true,
            (NativeAppDrawerLauncher.LAUNCH_FLAGS and Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0
        )
        assertEquals(
            0,
            NativeAppDrawerLauncher.LAUNCH_FLAGS and Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        )
    }
}
