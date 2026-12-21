package com.frequentapps.widget.drawer

enum class DrawerSortOrder(val id: String) {
    ALPHABETICAL("alpha"),
    MOST_USED("most_used"),
    INSTALL_DATE("install_date");

    companion object {
        fun fromId(id: String?): DrawerSortOrder =
            entries.firstOrNull { it.id == id } ?: ALPHABETICAL
    }
}

enum class DrawerIconSize(val id: String, val dp: Int) {
    SMALL("small", 44),
    MEDIUM("medium", 50),
    LARGE("large", 56);

    companion object {
        fun fromId(id: String?): DrawerIconSize =
            entries.firstOrNull { it.id == id } ?: MEDIUM
    }
}

enum class DrawerIconTarget(val id: String) {
    BUILT_IN("built_in"),
    NATIVE_LAUNCHER("native_launcher");

    companion object {
        fun fromId(id: String?): DrawerIconTarget =
            entries.firstOrNull { it.id == id } ?: BUILT_IN
    }
}

data class DrawerFolder(
    val id: String,
    val name: String,
    val appKeys: List<String>
)

data class DrawerApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val firstInstallTimeMs: Long = 0L,
    val isPrivateSpace: Boolean = false,
    val usageScore: Double = 0.0
) {
    val key: String get() = "$packageName/$activityName"
}

data class DrawerConfig(
    val columns: Int = 5,
    val iconSize: DrawerIconSize = DrawerIconSize.MEDIUM,
    val sortOrder: DrawerSortOrder = DrawerSortOrder.ALPHABETICAL,
    val showRecentRow: Boolean = true,
    val autoOpenKeyboard: Boolean = false,
    val scrimOpacityPercent: Int = 78,
    val blurEnabled: Boolean = true,
    val showPrivateSpaceCard: Boolean = true,
    val lockHiddenApps: Boolean = false,
    val hiddenAppKeys: Set<String> = emptySet(),
    val iconTarget: DrawerIconTarget = DrawerIconTarget.BUILT_IN
)

sealed interface PrivateSpaceState {
    data class NativeUnlocked(val apps: List<DrawerApp>) : PrivateSpaceState
    data object NativeLocked : PrivateSpaceState
    data class RestrictedByDefaultLauncher(val hasPrivateUser: Boolean) : PrivateSpaceState
    data object NotConfigured : PrivateSpaceState
}

sealed interface DrawerEntry {
    data class AppItem(val app: DrawerApp, val isRecent: Boolean = false) : DrawerEntry
    data class FolderItem(val folder: DrawerFolder, val apps: List<DrawerApp>) : DrawerEntry
    data object Divider : DrawerEntry
    data class PrivateSpaceSection(val state: PrivateSpaceState) : DrawerEntry
}
