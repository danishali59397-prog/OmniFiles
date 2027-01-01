package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.example.data.model.Bookmark
import com.example.data.model.BrowserTab
import com.example.data.model.FileCategory
import com.example.data.model.OrganizerHistoryBatch
import com.example.data.model.SortOption
import com.example.data.model.TrashItem
import com.example.data.model.VaultEntry
import com.example.data.model.ViewMode
import com.example.ui.theme.OmniAccent
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Pure-JVM salted PBKDF2WithHmacSHA256 PIN hasher (unit-tested).
 */
object PinHasher {
    private const val ITERATIONS = 65_536
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    fun generateSalt(): ByteArray = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }

    fun hashPbkdf2(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun verifyPbkdf2(pin: String, salt: ByteArray, expectedHash: ByteArray): Boolean {
        val actual = hashPbkdf2(pin, salt)
        return MessageDigest.isEqual(expectedHash, actual)
    }

    /**
     * Legacy SHA-256 verification fallback so pre-existing PINs continue working seamlessly.
     */
    fun hashLegacySha256(pin: String, salt: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        var result = md.digest(pin.toCharArray().concatToString().toByteArray(Charsets.UTF_8))
        repeat(10_000) {
            md.reset()
            result = md.digest(result)
        }
        return result
    }
}

class OmniPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("omnifiles_prefs", Context.MODE_PRIVATE)

    var notificationPermissionAsked: Boolean
        get() = prefs.getBoolean("notif_perm_asked", false)
        set(value) = prefs.edit().putBoolean("notif_perm_asked", value).apply()

    var showHiddenFiles: Boolean
        get() = prefs.getBoolean("show_hidden", false)
        set(value) = prefs.edit().putBoolean("show_hidden", value).apply()

    var useTrashOnDelete: Boolean
        get() = prefs.getBoolean("use_trash", true)
        set(value) = prefs.edit().putBoolean("use_trash", value).apply()

    var pureOledBlack: Boolean
        get() = prefs.getBoolean("pure_oled", true)
        set(value) = prefs.edit().putBoolean("pure_oled", value).apply()

    var useLightMode: Boolean
        get() = prefs.getBoolean("use_light_mode", false)
        set(value) = prefs.edit().putBoolean("use_light_mode", value).apply()

    var useDynamicColor: Boolean
        get() = prefs.getBoolean("dynamic_color", false)
        set(value) = prefs.edit().putBoolean("dynamic_color", value).apply()

    var accent: OmniAccent
        get() = runCatching {
            OmniAccent.valueOf(prefs.getString("accent", OmniAccent.EMERALD.name) ?: OmniAccent.EMERALD.name)
        }.getOrDefault(OmniAccent.EMERALD)
        set(value) = prefs.edit().putString("accent", value.name).apply()

    var viewMode: ViewMode
        get() = runCatching {
            ViewMode.valueOf(prefs.getString("view_mode", ViewMode.LIST.name) ?: ViewMode.LIST.name)
        }.getOrDefault(ViewMode.LIST)
        set(value) = prefs.edit().putString("view_mode", value.name).apply()

    var sortOption: SortOption
        get() = runCatching {
            SortOption.valueOf(prefs.getString("sort_option", SortOption.NAME_ASC.name) ?: SortOption.NAME_ASC.name)
        }.getOrDefault(SortOption.NAME_ASC)
        set(value) = prefs.edit().putString("sort_option", value.name).apply()

    var listDensity: com.example.data.model.ListDensity
        get() = runCatching {
            com.example.data.model.ListDensity.valueOf(
                prefs.getString("list_density", com.example.data.model.ListDensity.COMFORTABLE.name)
                    ?: com.example.data.model.ListDensity.COMFORTABLE.name
            )
        }.getOrDefault(com.example.data.model.ListDensity.COMFORTABLE)
        set(value) = prefs.edit().putString("list_density", value.name).apply()

    var swipeActionsEnabled: Boolean
        get() = prefs.getBoolean("swipe_actions_enabled", true)
        set(value) = prefs.edit().putBoolean("swipe_actions_enabled", value).apply()

    var omniDropPin: String
        get() = prefs.getString("omnidrop_pin", "") ?: ""
        set(value) = prefs.edit().putString("omnidrop_pin", value).apply()

    var githubRepoOverride: String
        get() = prefs.getString("github_repo_override", "") ?: ""
        set(value) = prefs.edit().putString("github_repo_override", value.trim()).apply()

    var hasVaultPin: Boolean
        get() = !prefs.getString("vault_pin_hash", null).isNullOrEmpty()
        private set(_) {}

    fun setVaultPin(pin: String) {
        val salt = PinHasher.generateSalt()
        val hash = PinHasher.hashPbkdf2(pin, salt)
        prefs.edit()
            .putString("vault_pin_algo", "PBKDF2")
            .putString("vault_pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("vault_pin_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
            .apply()
    }

    fun verifyVaultPin(pin: String): Boolean {
        val saltB64 = prefs.getString("vault_pin_salt", null) ?: return false
        val expectedB64 = prefs.getString("vault_pin_hash", null) ?: return false
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val expected = Base64.decode(expectedB64, Base64.NO_WRAP)
        val algo = prefs.getString("vault_pin_algo", "LEGACY") ?: "LEGACY"

        return if (algo == "PBKDF2") {
            PinHasher.verifyPbkdf2(pin, salt, expected)
        } else {
            val ok = MessageDigest.isEqual(expected, PinHasher.hashLegacySha256(pin, salt))
            if (ok) setVaultPin(pin) // Seamless upgrade to PBKDF2
            ok
        }
    }

    fun loadBookmarks(): List<Bookmark> {
        val raw = prefs.getString("bookmarks", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                Bookmark(
                    name = obj.getString("name"),
                    path = obj.getString("path"),
                    safUri = obj.optString("safUri").ifEmpty { null }
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveBookmarks(items: List<Bookmark>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().apply {
                put("name", it.name)
                put("path", it.path)
                put("safUri", it.safUri ?: "")
            })
        }
        prefs.edit().putString("bookmarks", arr.toString()).apply()
    }

    fun loadTabs(defaultPath: String): List<BrowserTab> {
        val raw = prefs.getString("tabs", null)
        if (raw.isNullOrEmpty()) {
            return listOf(BrowserTab(id = "tab_home", title = "Internal", path = defaultPath))
        }
        return runCatching {
            val arr = JSONArray(raw)
            val list = (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                BrowserTab(
                    id = obj.getString("id"),
                    title = obj.getString("title"),
                    path = obj.getString("path"),
                    safTreeUri = obj.optString("safTreeUri").ifEmpty { null }
                )
            }
            list.ifEmpty { listOf(BrowserTab(id = "tab_home", title = "Internal", path = defaultPath)) }
        }.getOrDefault(listOf(BrowserTab(id = "tab_home", title = "Internal", path = defaultPath)))
    }

    fun saveTabs(tabs: List<BrowserTab>) {
        val arr = JSONArray()
        tabs.filter { it.archiveFile == null }.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("title", it.title)
                put("path", it.path)
                put("safTreeUri", it.safTreeUri ?: "")
            })
        }
        prefs.edit().putString("tabs", arr.toString()).apply()
    }

    fun loadTrashItems(): List<TrashItem> {
        val raw = prefs.getString("trash_items", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                TrashItem(
                    id = o.getString("id"),
                    originalPath = o.getString("originalPath"),
                    trashPath = o.getString("trashPath"),
                    name = o.getString("name"),
                    size = o.getLong("size"),
                    isDirectory = o.getBoolean("isDirectory"),
                    deletedAt = o.getLong("deletedAt")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveTrashItems(items: List<TrashItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("originalPath", it.originalPath)
                put("trashPath", it.trashPath)
                put("name", it.name)
                put("size", it.size)
                put("isDirectory", it.isDirectory)
                put("deletedAt", it.deletedAt)
            })
        }
        prefs.edit().putString("trash_items", arr.toString()).apply()
    }

    fun loadVaultEntries(): List<VaultEntry> {
        val raw = prefs.getString("vault_entries", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                VaultEntry(
                    id = o.getString("id"),
                    originalName = o.getString("originalName"),
                    originalPath = o.getString("originalPath"),
                    category = runCatching { FileCategory.valueOf(o.getString("category")) }.getOrDefault(FileCategory.OTHER),
                    originalSize = o.getLong("originalSize"),
                    encryptedFileName = o.getString("encryptedFileName"),
                    ivBase64 = o.getString("ivBase64"),
                    addedAt = o.getLong("addedAt")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveVaultEntries(entries: List<VaultEntry>) {
        val arr = JSONArray()
        entries.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("originalName", it.originalName)
                put("originalPath", it.originalPath)
                put("category", it.category.name)
                put("originalSize", it.originalSize)
                put("encryptedFileName", it.encryptedFileName)
                put("ivBase64", it.ivBase64)
                put("addedAt", it.addedAt)
            })
        }
        prefs.edit().putString("vault_entries", arr.toString()).apply()
    }

    fun loadSafGrants(): List<String> {
        val raw = prefs.getString("saf_grants", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        }.getOrDefault(emptyList())
    }

    fun addSafGrant(uriString: String) {
        val current = loadSafGrants().toMutableSet()
        current.add(uriString)
        val arr = JSONArray()
        current.forEach { arr.put(it) }
        prefs.edit().putString("saf_grants", arr.toString()).apply()
    }

    fun saveLastOrganizerBatch(batch: OrganizerHistoryBatch?) {
        if (batch == null) {
            prefs.edit().remove("last_organizer_batch").apply()
            return
        }
        val arr = JSONArray()
        batch.moves.forEach { (src, dst) ->
            arr.put(JSONObject().apply {
                put("src", src)
                put("dst", dst)
            })
        }
        val obj = JSONObject().apply {
            put("id", batch.id)
            put("timestamp", batch.timestamp)
            put("moves", arr)
        }
        prefs.edit().putString("last_organizer_batch", obj.toString()).apply()
    }

    fun loadLastOrganizerBatch(): OrganizerHistoryBatch? {
        val raw = prefs.getString("last_organizer_batch", null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val arr = obj.getJSONArray("moves")
            val moves = (0 until arr.length()).map { i ->
                val m = arr.getJSONObject(i)
                m.getString("src") to m.getString("dst")
            }
            OrganizerHistoryBatch(obj.getString("id"), obj.getLong("timestamp"), moves)
        }.getOrNull()
    }

    fun loadAutoPilotRules(): List<com.example.data.engines.AutoPilotRule> =
        com.example.data.engines.AutoPilotRulesEngine.deserializeRules(
            prefs.getString("autopilot_rules", null)
        )

    fun saveAutoPilotRules(rules: List<com.example.data.engines.AutoPilotRule>) {
        prefs.edit()
            .putString("autopilot_rules", com.example.data.engines.AutoPilotRulesEngine.serializeRules(rules))
            .apply()
    }

    fun saveLastAutoPilotBatch(moves: List<Pair<String, String>>) {
        if (moves.isEmpty()) {
            prefs.edit().remove("last_autopilot_batch").apply()
            return
        }
        val arr = JSONArray()
        moves.forEach { (src, dst) ->
            arr.put(JSONObject().apply {
                put("src", src)
                put("dst", dst)
            })
        }
        prefs.edit().putString("last_autopilot_batch", arr.toString()).apply()
    }

    fun loadLastAutoPilotBatch(): List<Pair<String, String>> {
        val raw = prefs.getString("last_autopilot_batch", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                o.getString("src") to o.getString("dst")
            }
        }.getOrDefault(emptyList())
    }

    // WhatsApp Suite preferences (100% local)
    var waAutoBackupEnabled: Boolean
        get() = prefs.getBoolean("wa_auto_backup_enabled", false)
        set(value) = prefs.edit().putBoolean("wa_auto_backup_enabled", value).apply()

    var waBackupCapMb: Int
        get() = prefs.getInt("wa_backup_cap_mb", 50).coerceIn(50, 250)
        set(value) = prefs.edit().putInt("wa_backup_cap_mb", value).apply()

    var waBackupIncludeSent: Boolean
        get() = prefs.getBoolean("wa_backup_include_sent", false)
        set(value) = prefs.edit().putBoolean("wa_backup_include_sent", value).apply()

    var waBackupPhotosEnabled: Boolean
        get() = prefs.getBoolean("wa_backup_photos_enabled", true)
        set(value) = prefs.edit().putBoolean("wa_backup_photos_enabled", value).apply()

    var waBackupVoiceEnabled: Boolean
        get() = prefs.getBoolean("wa_backup_voice_enabled", true)
        set(value) = prefs.edit().putBoolean("wa_backup_voice_enabled", value).apply()

    var waBackupVideosEnabled: Boolean
        get() = prefs.getBoolean("wa_backup_videos_enabled", false)
        set(value) = prefs.edit().putBoolean("wa_backup_videos_enabled", value).apply()

    fun loadWaStatusTreeUris(): List<String> {
        val raw = prefs.getString("wa_status_tree_uris", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        }.getOrDefault(emptyList())
    }

    fun addWaStatusTreeUri(uriString: String) {
        val current = loadWaStatusTreeUris().toMutableSet()
        current.add(uriString)
        val arr = JSONArray()
        current.forEach { arr.put(it) }
        prefs.edit().putString("wa_status_tree_uris", arr.toString()).apply()
    }

    fun clearWaStatusTreeUris() {
        prefs.edit().remove("wa_status_tree_uris").apply()
    }
}
