package com.frequentapps.widget.drawer

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class DrawerStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val foldersFile = File(context.filesDir, FOLDERS_FILE)
    private val foldersTmpFile = File(context.filesDir, "$FOLDERS_FILE.tmp")

    fun loadConfig(): DrawerConfig = DrawerConfig(
        columns = prefs.getInt(KEY_COLUMNS, 5).coerceIn(4, 6),
        iconSize = DrawerIconSize.fromId(prefs.getString(KEY_ICON_SIZE, DrawerIconSize.MEDIUM.id)),
        sortOrder = DrawerSortOrder.fromId(prefs.getString(KEY_SORT_ORDER, DrawerSortOrder.ALPHABETICAL.id)),
        showRecentRow = prefs.getBoolean(KEY_SHOW_RECENT, true),
        autoOpenKeyboard = prefs.getBoolean(KEY_AUTO_KEYBOARD, false),
        scrimOpacityPercent = prefs.getInt(KEY_SCRIM_OPACITY, 78).coerceIn(0, 100),
        blurEnabled = prefs.getBoolean(KEY_BLUR_ENABLED, true),
        showPrivateSpaceCard = prefs.getBoolean(KEY_SHOW_PRIVATE_SPACE, true),
        lockHiddenApps = prefs.getBoolean(KEY_LOCK_HIDDEN, false),
        hiddenAppKeys = prefs.getStringSet(KEY_HIDDEN_KEYS, emptySet())?.toSet() ?: emptySet(),
        iconTarget = DrawerIconTarget.fromId(
            prefs.getString(KEY_ICON_TARGET, DrawerIconTarget.BUILT_IN.id)
        )
    )

    fun saveConfig(config: DrawerConfig) {
        prefs.edit()
            .putInt(KEY_COLUMNS, config.columns.coerceIn(4, 6))
            .putString(KEY_ICON_SIZE, config.iconSize.id)
            .putString(KEY_SORT_ORDER, config.sortOrder.id)
            .putBoolean(KEY_SHOW_RECENT, config.showRecentRow)
            .putBoolean(KEY_AUTO_KEYBOARD, config.autoOpenKeyboard)
            .putInt(KEY_SCRIM_OPACITY, config.scrimOpacityPercent.coerceIn(0, 100))
            .putBoolean(KEY_BLUR_ENABLED, config.blurEnabled)
            .putBoolean(KEY_SHOW_PRIVATE_SPACE, config.showPrivateSpaceCard)
            .putBoolean(KEY_LOCK_HIDDEN, config.lockHiddenApps)
            .putStringSet(KEY_HIDDEN_KEYS, config.hiddenAppKeys)
            .putString(KEY_ICON_TARGET, config.iconTarget.id)
            .apply()
    }

    fun updateConfig(transform: (DrawerConfig) -> DrawerConfig): DrawerConfig {
        val updated = transform(loadConfig())
        saveConfig(updated)
        return updated
    }

    fun loadFolders(): List<DrawerFolder> = synchronized(FOLDERS_LOCK) {
        if (!foldersFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(foldersFile.readText())
            val out = ArrayList<DrawerFolder>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                if (id.isBlank()) continue
                val name = obj.optString("name").ifBlank { "Folder" }
                val appsArr = obj.optJSONArray("appKeys") ?: JSONArray()
                val keys = ArrayList<String>(appsArr.length())
                for (j in 0 until appsArr.length()) {
                    val k = appsArr.optString(j)
                    if (k.isNotBlank()) keys += k
                }
                out += DrawerFolder(id = id, name = name, appKeys = keys.distinct())
            }
            out
        }.getOrDefault(emptyList())
    }

    fun saveFolders(folders: List<DrawerFolder>) = synchronized(FOLDERS_LOCK) {
        val arr = JSONArray()
        for (folder in folders) {
            val obj = JSONObject()
            obj.put("id", folder.id)
            obj.put("name", folder.name)
            val appsArr = JSONArray()
            folder.appKeys.distinct().forEach { appsArr.put(it) }
            obj.put("appKeys", appsArr)
            arr.put(obj)
        }
        foldersTmpFile.writeText(arr.toString())
        if (!foldersTmpFile.renameTo(foldersFile)) {
            foldersFile.writeText(arr.toString())
            foldersTmpFile.delete()
        }
    }

    fun createFolder(name: String, initialAppKeys: List<String> = emptyList()): DrawerFolder =
        synchronized(FOLDERS_LOCK) {
            val cleanName = name.trim().ifEmpty { "Folder" }
            val existing = loadFolders().toMutableList()
            // Remove initial apps from any other folder so apps never appear in two folders.
            val initialSet = initialAppKeys.toSet()
            val cleaned = existing.map { f ->
                f.copy(appKeys = f.appKeys.filterNot { it in initialSet })
            }.toMutableList()
            val created = DrawerFolder(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                appKeys = initialAppKeys.distinct()
            )
            cleaned += created
            saveFolders(cleaned)
            created
        }

    fun renameFolder(folderId: String, newName: String) = synchronized(FOLDERS_LOCK) {
        val clean = newName.trim().ifEmpty { return }
        val updated = loadFolders().map {
            if (it.id == folderId) it.copy(name = clean) else it
        }
        saveFolders(updated)
    }

    fun deleteFolder(folderId: String) = synchronized(FOLDERS_LOCK) {
        saveFolders(loadFolders().filterNot { it.id == folderId })
    }

    fun setFolderApps(folderId: String, appKeys: List<String>) = synchronized(FOLDERS_LOCK) {
        val keySet = appKeys.toSet()
        val updated = loadFolders().map { f ->
            if (f.id == folderId) {
                f.copy(appKeys = appKeys.distinct())
            } else {
                f.copy(appKeys = f.appKeys.filterNot { it in keySet })
            }
        }
        saveFolders(updated)
    }

    fun addAppToFolder(folderId: String, appKey: String) = synchronized(FOLDERS_LOCK) {
        val updated = loadFolders().map { f ->
            if (f.id == folderId) {
                f.copy(appKeys = (f.appKeys + appKey).distinct())
            } else {
                f.copy(appKeys = f.appKeys.filterNot { it == appKey })
            }
        }
        saveFolders(updated)
    }

    fun removeAppFromFolder(folderId: String, appKey: String) = synchronized(FOLDERS_LOCK) {
        val updated = loadFolders().map { f ->
            if (f.id == folderId) {
                f.copy(appKeys = f.appKeys.filterNot { it == appKey })
            } else {
                f
            }
        }
        saveFolders(updated)
    }

    fun hideApp(appKey: String) {
        updateConfig { it.copy(hiddenAppKeys = it.hiddenAppKeys + appKey) }
    }

    fun unhideApp(appKey: String) {
        updateConfig { it.copy(hiddenAppKeys = it.hiddenAppKeys - appKey) }
    }

    companion object {
        private val FOLDERS_LOCK = Any()
        private const val PREFS_NAME = "app_drawer_prefs"
        private const val FOLDERS_FILE = "drawer_folders.json"
        private const val KEY_COLUMNS = "columns"
        private const val KEY_ICON_SIZE = "icon_size"
        private const val KEY_SORT_ORDER = "sort_order"
        private const val KEY_SHOW_RECENT = "show_recent_row"
        private const val KEY_AUTO_KEYBOARD = "auto_open_keyboard"
        private const val KEY_SCRIM_OPACITY = "scrim_opacity"
        private const val KEY_BLUR_ENABLED = "blur_enabled"
        private const val KEY_SHOW_PRIVATE_SPACE = "show_private_space"
        private const val KEY_LOCK_HIDDEN = "lock_hidden_apps"
        private const val KEY_HIDDEN_KEYS = "hidden_app_keys"
        private const val KEY_ICON_TARGET = "icon_target"
    }
}
