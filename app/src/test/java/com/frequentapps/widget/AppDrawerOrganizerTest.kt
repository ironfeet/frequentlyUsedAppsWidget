package com.frequentapps.widget

import com.frequentapps.widget.drawer.AppDrawerOrganizer
import com.frequentapps.widget.drawer.DrawerApp
import com.frequentapps.widget.drawer.DrawerConfig
import com.frequentapps.widget.drawer.DrawerEntry
import com.frequentapps.widget.drawer.DrawerFolder
import com.frequentapps.widget.drawer.DrawerSortOrder
import com.frequentapps.widget.drawer.PrivateSpaceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppDrawerOrganizerTest {

    private val apps = listOf(
        DrawerApp("com.whatsapp", "Main", "WhatsApp", firstInstallTimeMs = 100L, usageScore = 80.0),
        DrawerApp("com.tencent.mm", "Main", "WeChat", firstInstallTimeMs = 200L, usageScore = 50.0),
        DrawerApp("com.agoda", "Main", "Agoda", firstInstallTimeMs = 300L, usageScore = 5.0),
        DrawerApp("com.spotify", "Main", "Spotify", firstInstallTimeMs = 400L, usageScore = 30.0),
        DrawerApp("com.num", "Main", "1Password", firstInstallTimeMs = 500L, usageScore = 20.0)
    )

    @Test
    fun alphabeticalOrderPlacesSymbolsAfterZAndBuildsIndexSections() {
        val organized = AppDrawerOrganizer.organize(
            allApps = apps,
            frequentApps = listOf(apps[0], apps[1]),
            folders = emptyList(),
            config = DrawerConfig(columns = 5, showRecentRow = true, sortOrder = DrawerSortOrder.ALPHABETICAL),
            query = ""
        )

        val entries = organized.entries
        assertTrue(entries[0] is DrawerEntry.AppItem && (entries[0] as DrawerEntry.AppItem).isRecent)
        assertTrue(entries[1] is DrawerEntry.AppItem && (entries[1] as DrawerEntry.AppItem).isRecent)
        assertTrue(entries[2] is DrawerEntry.Divider)

        val gridLabels = entries.drop(3).filterIsInstance<DrawerEntry.AppItem>().map { it.app.label }
        assertEquals(listOf("Agoda", "Spotify", "WeChat", "WhatsApp", "1Password"), gridLabels)

        assertEquals(0, organized.sectionPositions[AppDrawerOrganizer.RECENT_SECTION])
        assertEquals(3, organized.sectionPositions["A"])
        assertEquals(4, organized.sectionPositions["S"])
        assertEquals(5, organized.sectionPositions["W"])
        assertEquals(7, organized.sectionPositions["#"])

        // Nearest-section fallback for 'B' jumps to 'S' at index 4
        assertEquals(4, AppDrawerOrganizer.findTargetPosition("B", organized.sectionPositions))
    }

    @Test
    fun foldersGroupMemberAppsWithoutDuplicateUngroupedIcons() {
        val folder = DrawerFolder(
            id = "f1",
            name = "Chat",
            appKeys = listOf("com.whatsapp/Main", "com.tencent.mm/Main")
        )
        val organized = AppDrawerOrganizer.organize(
            allApps = apps,
            frequentApps = emptyList(),
            folders = listOf(folder),
            config = DrawerConfig(showRecentRow = false, sortOrder = DrawerSortOrder.ALPHABETICAL),
            query = ""
        )

        val folders = organized.entries.filterIsInstance<DrawerEntry.FolderItem>()
        val ungroupedApps = organized.entries.filterIsInstance<DrawerEntry.AppItem>().map { it.app.label }
        assertEquals(1, folders.size)
        assertEquals("Chat", folders[0].folder.name)
        assertEquals(2, folders[0].apps.size)
        assertFalse("WhatsApp" in ungroupedApps)
        assertFalse("WeChat" in ungroupedApps)
        assertEquals(listOf("Agoda", "Spotify", "1Password"), ungroupedApps)
    }

    @Test
    fun hiddenAppsExcludedFromGridAndSearch() {
        val organized = AppDrawerOrganizer.organize(
            allApps = apps,
            frequentApps = listOf(apps[0], apps[2]),
            folders = emptyList(),
            config = DrawerConfig(hiddenAppKeys = setOf("com.whatsapp/Main")),
            query = ""
        )

        val labels = organized.entries.filterIsInstance<DrawerEntry.AppItem>().map { it.app.label }
        assertFalse("WhatsApp" in labels)

        val search = AppDrawerOrganizer.organize(
            allApps = apps,
            frequentApps = emptyList(),
            folders = emptyList(),
            config = DrawerConfig(hiddenAppKeys = setOf("com.whatsapp/Main")),
            query = "what"
        )
        assertTrue(search.entries.isEmpty())
    }

    @Test
    fun searchPrioritizesStartsWithAndIncludesFoldersAndPrivateSpace() {
        val folder = DrawerFolder("f1", "Travel", listOf("com.agoda/Main"))
        val privateApp = DrawerApp("com.secret.vault", "Main", "SafeVault", isPrivateSpace = true)
        val organized = AppDrawerOrganizer.organize(
            allApps = apps,
            frequentApps = emptyList(),
            folders = listOf(folder),
            config = DrawerConfig(),
            query = "sa",
            privateSpaceState = PrivateSpaceState.NativeUnlocked(listOf(privateApp))
        )

        val ps = organized.entries.filterIsInstance<DrawerEntry.PrivateSpaceSection>()
        assertEquals(1, ps.size)
        assertEquals(1, (ps[0].state as PrivateSpaceState.NativeUnlocked).apps.size)

        val searchAg = AppDrawerOrganizer.organize(
            allApps = apps,
            frequentApps = emptyList(),
            folders = listOf(folder),
            config = DrawerConfig(),
            query = "ag"
        )
        assertEquals(1, searchAg.entries.filterIsInstance<DrawerEntry.FolderItem>().size)
        assertEquals(1, searchAg.entries.filterIsInstance<DrawerEntry.AppItem>().size)
    }

    @Test
    fun supportsMostUsedAndInstallDateSortingAndPrivateSpaceCard() {
        val byUsage = AppDrawerOrganizer.organize(
            allApps = apps,
            frequentApps = emptyList(),
            folders = emptyList(),
            config = DrawerConfig(
                showRecentRow = false,
                sortOrder = DrawerSortOrder.MOST_USED,
                showPrivateSpaceCard = true
            ),
            query = "",
            privateSpaceState = PrivateSpaceState.RestrictedByDefaultLauncher(true)
        )
        val usageLabels = byUsage.entries.filterIsInstance<DrawerEntry.AppItem>().map { it.app.label }
        assertEquals(listOf("WhatsApp", "WeChat", "Spotify", "1Password", "Agoda"), usageLabels)
        assertTrue(byUsage.entries.last() is DrawerEntry.PrivateSpaceSection)

        val byInstall = AppDrawerOrganizer.organize(
            allApps = apps,
            frequentApps = emptyList(),
            folders = emptyList(),
            config = DrawerConfig(
                showRecentRow = false,
                sortOrder = DrawerSortOrder.INSTALL_DATE,
                showPrivateSpaceCard = false
            ),
            query = "",
            privateSpaceState = PrivateSpaceState.RestrictedByDefaultLauncher(true)
        )
        val installLabels = byInstall.entries.filterIsInstance<DrawerEntry.AppItem>().map { it.app.label }
        assertEquals(listOf("1Password", "Spotify", "Agoda", "WeChat", "WhatsApp"), installLabels)
        assertFalse(byInstall.entries.any { it is DrawerEntry.PrivateSpaceSection })
    }
}
