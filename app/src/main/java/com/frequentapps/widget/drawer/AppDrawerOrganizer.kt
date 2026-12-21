package com.frequentapps.widget.drawer

data class OrganizedDrawer(
    val entries: List<DrawerEntry>,
    val sectionPositions: Map<String, Int>
)

/**
 * Pure Kotlin organizer for the Microsoft Launcher-style App Drawer:
 * handles recent row, folders without duplicate ungrouped icons, hidden app filtering,
 * sorting (A-Z, Most Used, Install Date), instant search, A-Z index mapping, and Private Space.
 */
object AppDrawerOrganizer {

    const val RECENT_SECTION = "⏱"
    const val SYMBOL_SECTION = "#"
    val INDEX_SECTIONS: List<String> = buildList {
        add(RECENT_SECTION)
        for (c in 'A'..'Z') add(c.toString())
        add(SYMBOL_SECTION)
    }

    fun indexBucketForLabel(label: String): String {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return SYMBOL_SECTION
        val ch = trimmed[0].uppercaseChar()
        return if (ch in 'A'..'Z') ch.toString() else SYMBOL_SECTION
    }

    fun isHidden(app: DrawerApp, hiddenKeys: Set<String>): Boolean =
        app.key in hiddenKeys || app.packageName in hiddenKeys

    fun organize(
        allApps: List<DrawerApp>,
        frequentApps: List<DrawerApp>,
        folders: List<DrawerFolder>,
        config: DrawerConfig,
        query: String,
        privateSpaceState: PrivateSpaceState = PrivateSpaceState.NotConfigured
    ): OrganizedDrawer {
        val visibleApps = allApps.filterNot { isHidden(it, config.hiddenAppKeys) }
        val appByKey = visibleApps.associateBy { it.key }
        val appByPkg = visibleApps.associateBy { it.packageName }

        val resolvedFolders = folders.map { folder ->
            val members = folder.appKeys.mapNotNull { key ->
                appByKey[key] ?: appByPkg[key]
            }.distinctBy { it.key }
            DrawerEntry.FolderItem(folder = folder, apps = members)
        }

        val trimmedQuery = query.trim()
        if (trimmedQuery.isNotEmpty()) {
            return organizeSearch(
                visibleApps = visibleApps,
                folderItems = resolvedFolders,
                query = trimmedQuery,
                privateSpaceState = privateSpaceState
            )
        }

        val entries = ArrayList<DrawerEntry>(visibleApps.size + resolvedFolders.size + 12)
        val sectionPositions = LinkedHashMap<String, Int>()
        sectionPositions[RECENT_SECTION] = 0

        if (config.showRecentRow) {
            val recent = frequentApps
                .asSequence()
                .filterNot { isHidden(it, config.hiddenAppKeys) }
                .mapNotNull { freq -> appByKey[freq.key] ?: appByPkg[freq.packageName] }
                .distinctBy { it.key }
                .take(config.columns.coerceIn(1, 7))
                .toList()
            if (recent.isNotEmpty()) {
                recent.forEach { entries += DrawerEntry.AppItem(it, isRecent = true) }
                entries += DrawerEntry.Divider
            }
        }

        val folderedKeys = resolvedFolders.flatMap { fi -> fi.apps.map { it.key } }.toSet()
        val ungrouped = visibleApps.filterNot { it.key in folderedKeys }

        val gridEntries: List<DrawerEntry> = when (config.sortOrder) {
            DrawerSortOrder.ALPHABETICAL -> {
                val combined = ArrayList<Pair<String, DrawerEntry>>(resolvedFolders.size + ungrouped.size)
                resolvedFolders.forEach { combined += it.folder.name to it }
                ungrouped.forEach { combined += it.label to DrawerEntry.AppItem(it) }
                combined.sortedWith { a, b ->
                    val ba = indexBucketForLabel(a.first)
                    val bb = indexBucketForLabel(b.first)
                    val sa = if (ba == SYMBOL_SECTION) 1 else 0
                    val sb = if (bb == SYMBOL_SECTION) 1 else 0
                    if (sa != sb) return@sortedWith sa.compareTo(sb)
                    val cmp = a.first.trim().compareTo(b.first.trim(), ignoreCase = true)
                    if (cmp != 0) cmp else a.first.compareTo(b.first)
                }.map { it.second }
            }
            DrawerSortOrder.MOST_USED -> {
                val sortedFolders = resolvedFolders.sortedBy { it.folder.name.lowercase() }
                val sortedApps = ungrouped.sortedWith(
                    compareByDescending<DrawerApp> { it.usageScore }
                        .thenBy { it.label.lowercase() }
                ).map { DrawerEntry.AppItem(it) }
                sortedFolders + sortedApps
            }
            DrawerSortOrder.INSTALL_DATE -> {
                val sortedFolders = resolvedFolders.sortedBy { it.folder.name.lowercase() }
                val sortedApps = ungrouped.sortedWith(
                    compareByDescending<DrawerApp> { it.firstInstallTimeMs }
                        .thenBy { it.label.lowercase() }
                ).map { DrawerEntry.AppItem(it) }
                sortedFolders + sortedApps
            }
        }

        val gridStartIdx = entries.size
        gridEntries.forEachIndexed { idx, entry ->
            entries += entry
            val title = when (entry) {
                is DrawerEntry.AppItem -> entry.app.label
                is DrawerEntry.FolderItem -> entry.folder.name
                else -> null
            }
            if (title != null) {
                val bucket = indexBucketForLabel(title)
                if (!sectionPositions.containsKey(bucket)) {
                    sectionPositions[bucket] = gridStartIdx + idx
                }
            }
        }

        if (config.showPrivateSpaceCard && privateSpaceState !is PrivateSpaceState.NotConfigured) {
            entries += DrawerEntry.PrivateSpaceSection(privateSpaceState)
        }

        return OrganizedDrawer(
            entries = entries,
            sectionPositions = sectionPositions
        )
    }

    private fun organizeSearch(
        visibleApps: List<DrawerApp>,
        folderItems: List<DrawerEntry.FolderItem>,
        query: String,
        privateSpaceState: PrivateSpaceState
    ): OrganizedDrawer {
        val q = query.lowercase()
        val matchingFolders = folderItems
            .filter { fi ->
                fi.folder.name.lowercase().contains(q) ||
                    fi.apps.any { it.label.lowercase().contains(q) }
            }
            .sortedBy { it.folder.name.lowercase() }

        val matchingApps = visibleApps
            .filter { app ->
                app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q)
            }
            .sortedWith { a, b ->
                val aStarts = a.label.lowercase().startsWith(q)
                val bStarts = b.label.lowercase().startsWith(q)
                if (aStarts != bStarts) {
                    if (aStarts) -1 else 1
                } else {
                    a.label.lowercase().compareTo(b.label.lowercase())
                }
            }
            .map { DrawerEntry.AppItem(it) }

        val out = ArrayList<DrawerEntry>(matchingFolders.size + matchingApps.size + 1)
        out.addAll(matchingFolders)
        out.addAll(matchingApps)

        if (privateSpaceState is PrivateSpaceState.NativeUnlocked) {
            val matchingPrivate = privateSpaceState.apps.filter { app ->
                app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q)
            }
            if (matchingPrivate.isNotEmpty()) {
                out += DrawerEntry.PrivateSpaceSection(PrivateSpaceState.NativeUnlocked(matchingPrivate))
            }
        }

        return OrganizedDrawer(entries = out, sectionPositions = emptyMap())
    }

    fun findTargetPosition(
        section: String,
        sectionPositions: Map<String, Int>
    ): Int? {
        if (section == RECENT_SECTION) {
            return sectionPositions[RECENT_SECTION] ?: 0
        }
        sectionPositions[section]?.let { return it }
        val idx = INDEX_SECTIONS.indexOf(section)
        if (idx <= 0) return sectionPositions[RECENT_SECTION] ?: 0

        for (i in (idx + 1) until INDEX_SECTIONS.size) {
            sectionPositions[INDEX_SECTIONS[i]]?.let { return it }
        }
        for (i in (idx - 1) downTo 1) {
            sectionPositions[INDEX_SECTIONS[i]]?.let { return it }
        }
        return sectionPositions[RECENT_SECTION]
    }
}
