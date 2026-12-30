package com.example.data.vault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.VaultEntry
import com.example.data.preferences.OmniPrefs
import com.example.utils.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed AES-256-GCM Private Vault stored inside app-private filesDir/vault/.
 * Decryption for in-vault viewing happens strictly in memory to leave zero plaintext temp files.
 */
class VaultManager(
    private val context: Context,
    private val prefs: OmniPrefs
) {
    private val vaultDir: File
        get() = File(context.filesDir, "vault").apply { if (!exists()) mkdirs() }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    suspend fun lockFilesIntoVault(items: List<FileItem>): Result<List<VaultEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val key = getOrCreateKey()
                val existing = prefs.loadVaultEntries().toMutableList()
                val added = mutableListOf<VaultEntry>()

                for (item in items) {
                    if (item.isDirectory || item.isInsideArchive) continue
                    val src = File(item.path)
                    if (!src.exists()) continue

                    val id = UUID.randomUUID().toString()
                    val encName = "$id.omni"
                    val dst = File(vaultDir, encName)

                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(Cipher.ENCRYPT_MODE, key)
                    val iv = cipher.iv

                    FileInputStream(src).use { input ->
                        CipherOutputStream(FileOutputStream(dst), cipher).use { cos ->
                            val buf = ByteArray(32 * 1024)
                            var r: Int
                            while (input.read(buf).also { r = it } != -1) {
                                cos.write(buf, 0, r)
                            }
                        }
                    }

                    val entry = VaultEntry(
                        id = id,
                        originalName = src.name,
                        originalPath = src.absolutePath,
                        category = FileItem.categorize(src.name, false),
                        originalSize = src.length(),
                        encryptedFileName = encName,
                        ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
                        addedAt = System.currentTimeMillis()
                    )
                    src.delete()
                    added.add(entry)
                    existing.add(0, entry)
                }
                prefs.saveVaultEntries(existing)
                added
            }
        }

    suspend fun decryptToBytes(entry: VaultEntry): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(vaultDir, entry.encryptedFileName)
            if (!file.exists()) error("Vault blob missing")
            val key = getOrCreateKey()
            val iv = Base64.decode(entry.ivBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            CipherInputStream(FileInputStream(file), cipher).use { cis ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(32 * 1024)
                var r: Int
                while (cis.read(buf).also { r = it } != -1) {
                    out.write(buf, 0, r)
                }
                out.toByteArray()
            }
        }
    }

    suspend fun restoreEntry(entry: VaultEntry): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = decryptToBytes(entry).getOrThrow()
            val parent = File(entry.originalPath).parentFile ?: context.filesDir
            parent.mkdirs()
            val targetPath = FormatUtils.autoRenamePath(parent.absolutePath, entry.originalName) { File(it).exists() }
            FileOutputStream(targetPath).use { it.write(bytes) }
            File(vaultDir, entry.encryptedFileName).delete()
            prefs.saveVaultEntries(prefs.loadVaultEntries().filterNot { it.id == entry.id })
            targetPath
        }
    }

    suspend fun deleteEntryPermanently(entry: VaultEntry): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            File(vaultDir, entry.encryptedFileName).delete()
            prefs.saveVaultEntries(prefs.loadVaultEntries().filterNot { it.id == entry.id })
        }
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "omnifiles_vault_aes256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
