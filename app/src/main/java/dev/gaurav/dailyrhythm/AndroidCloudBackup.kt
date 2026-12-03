package dev.gaurav.dailyrhythm

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.BackupManager
import android.app.backup.FullBackupDataOutput
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Only the password-wrapped archive can leave the installation through Android Backup. */
internal object AndroidCloudBackup {
    private const val preference = "encrypted_backup_password"
    private const val keyAlias = "daily_reminders_backup"
    private const val nonceLength = 12
    internal const val archiveName = "automatic-reminders.drbackup"
    internal const val archiveLimit = 24L * 1024 * 1024

    fun isSupported() = Build.VERSION.SDK_INT >= 28

    private fun settings(context: Context) = context.getSharedPreferences("android_cloud_backup", Context.MODE_PRIVATE)
    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun cipher() = Cipher.getInstance("AES/GCM/NoPadding")
    private fun recovery(context: Context) = AtomicFile(File(context.noBackupFilesDir, archiveName))

    fun isEnabled(context: Context) = isSupported() && settings(context).contains(preference)

    @Synchronized
    fun enable(context: Context, password: CharArray) {
        check(isSupported())
        require(password.size in 8..128)
        val key = keyStore().getKey(keyAlias, null) as? SecretKey
            ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build())
            }.generateKey()
        val bytes = ByteBuffer.allocate(password.size * 2)
        password.forEach(bytes::putChar)
        try {
            val encryption = cipher().apply { init(Cipher.ENCRYPT_MODE, key) }
            check(encryption.iv.size == nonceLength)
            val wrapped = encryption.iv + encryption.doFinal(bytes.array())
            check(settings(context).edit().putString(preference, Base64.encodeToString(wrapped, Base64.NO_WRAP)).commit())
        } finally {
            bytes.array().fill(0)
        }
        BackupManager(context).dataChanged()
    }

    @Synchronized
    fun disable(context: Context) {
        check(settings(context).edit().remove(preference).commit())
        // The password is already unavailable when the preference removal succeeds.
        runCatching { keyStore().deleteEntry(keyAlias) }
        BackupManager(context).dataChanged()
    }

    @Synchronized
    internal fun password(context: Context): CharArray? {
        val saved = settings(context).getString(preference, null) ?: return null
        val wrapped = Base64.decode(saved, Base64.NO_WRAP)
        require(wrapped.size in (nonceLength + 16 + 16)..(nonceLength + 16 + 256) && wrapped.size % 2 == 0)
        val key = requireNotNull(keyStore().getKey(keyAlias, null))
        val encryption = cipher().apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, wrapped, 0, nonceLength))
        }
        val bytes = encryption.doFinal(wrapped, nonceLength, wrapped.size - nonceLength)
        return try {
            val buffer = ByteBuffer.wrap(bytes)
            CharArray(bytes.size / 2) { buffer.char }
        } finally {
            bytes.fill(0)
        }
    }

    fun hasRecovery(context: Context) = recovery(context).baseFile.isFile

    fun openRecovery(context: Context, password: CharArray): LocalBackup.Staged =
        recovery(context).openRead().use { LocalBackup.read(context, it, password) }

    fun discardRecovery(context: Context) = recovery(context).delete()

    internal fun stageRecovery(context: Context, data: ParcelFileDescriptor, size: Long, accept: Boolean) {
        val destination = recovery(context)
        val output = if (accept) destination.startWrite() else null
        try {
            ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.dup(data.fileDescriptor)).use { input ->
                val buffer = ByteArray(16_384)
                var remaining = size
                while (remaining > 0) {
                    val read = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                    if (read < 0) throw IOException("Incomplete backup data")
                    output?.write(buffer, 0, read)
                    remaining -= read
                }
            }
            output?.let(destination::finishWrite)
        } catch (error: Exception) {
            output?.let(destination::failWrite)
            throw error
        }
    }
}

/** Android invokes this agent under Backup Manager. The app database is never restored directly. */
class ReminderBackupAgent : BackupAgent() {
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput, newState: ParcelFileDescriptor) = Unit

    override fun onRestore(data: BackupDataInput, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit

    override fun onFullBackup(data: FullBackupDataOutput) {
        if (Build.VERSION.SDK_INT < 28) return
        val flags = data.transportFlags
        if (flags and FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED == 0 || flags and FLAG_DEVICE_TO_DEVICE_TRANSFER != 0) return
        if (AndroidCloudBackup.hasRecovery(this)) throw IOException("A recovered backup is awaiting review")
        val password = AndroidCloudBackup.password(this) ?: return
        val archive = File(filesDir, AndroidCloudBackup.archiveName)
        try {
            archive.outputStream().use { LocalBackup.export(this, it, password, includeSounds = false) }
            // Leave room for Android's archive metadata; abort instead of replacing a good backup.
            if (archive.length() > minOf(AndroidCloudBackup.archiveLimit, data.quota - 4096)) {
                throw IOException("Reminders backup exceeds the Android transport quota")
            }
            fullBackupFile(archive, data)
        } finally {
            password.fill('\u0000')
            archive.delete()
        }
    }

    override fun onRestoreFile(data: ParcelFileDescriptor, size: Long, destination: File, type: Int, mode: Long, mtime: Long) {
        val expected = File(filesDir, AndroidCloudBackup.archiveName)
        val accept = type == TYPE_FILE && size in 32..AndroidCloudBackup.archiveLimit &&
            destination.canonicalFile == expected.canonicalFile
        AndroidCloudBackup.stageRecovery(this, data, size, accept)
    }
}
