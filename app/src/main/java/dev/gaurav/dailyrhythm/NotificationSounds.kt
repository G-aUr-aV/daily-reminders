package dev.gaurav.dailyrhythm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.annotation.RequiresApi

// Use permanent resource *names*. The generated integer R IDs can change between APKs.
internal fun NotificationTone.uri(context: Context): Uri = Uri.Builder()
    .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE).authority(context.packageName)
    .appendPath("raw").appendPath(context.resources.getResourceEntryName(resource)).build()

/** Only called at first registration. Android owns every subsequent channel edit. */
internal fun NotificationChannel.initializeSound(
    context: Context, legacy: NotificationChannel?, choice: NotificationTone?
) {
    when {
        legacy != null && (choice == null || legacy.sound == null ||
            legacy.importance < NotificationManager.IMPORTANCE_DEFAULT) ->
            setSound(legacy.sound, legacy.audioAttributes)
        choice != null -> setSound(choice.uri(context), notificationAttributes())
    }
}

internal fun notificationAttributes(): AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

/** Return null for a custom Android sound whose title must be queried off the UI thread. */
internal fun NotificationChannel.soundLabel(context: Context): String? = when {
    importance == NotificationManager.IMPORTANCE_NONE -> "Blocked in Android"
    importance < NotificationManager.IMPORTANCE_DEFAULT || sound == null -> "Silent"
    sound == Settings.System.DEFAULT_NOTIFICATION_URI -> "Phone default"
    else -> NotificationTone.entries.firstOrNull { it.uri(context) == sound }?.title
}

internal val NotificationTone.filename get() = "Daily Reminders - $title.wav"

/** A deliberate export of one public, bundled cue. Never publishes imported or private audio. */
internal fun NotificationTone.writeTo(context: Context, uri: Uri) {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    val output = checkNotNull(context.contentResolver.openOutputStream(uri, "w"))
    output.use { context.resources.openRawResource(resource).use { input -> input.copyTo(it) } }
}

@RequiresApi(Build.VERSION_CODES.Q)
internal fun NotificationTone.saveToNotifications(context: Context) {
    val resolver = context.contentResolver
    val media = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val path = Environment.DIRECTORY_NOTIFICATIONS + "/"
    // Repeated taps should not leave duplicate entries in Android's ringtone picker.
    val existing = resolver.query(media, arrayOf(MediaStore.Audio.Media._ID),
        "${MediaStore.Audio.Media.DISPLAY_NAME} = ? AND ${MediaStore.Audio.Media.RELATIVE_PATH} = ?",
        arrayOf(filename, path), null)?.use { cursor ->
        if (cursor.moveToFirst()) ContentUris.withAppendedId(media, cursor.getLong(0)) else null
    }
    if (existing != null) {
        val matches = resolver.openInputStream(existing)?.buffered()?.use { saved ->
            context.resources.openRawResource(resource).buffered().use { source ->
                generateSequence { source.read().takeIf { it != -1 } }.all { saved.read() == it } && saved.read() == -1
            }
        }
        if (matches == true) return
        error("A different file has the same name.")
    }
    val values = ContentValues().apply {
        put(MediaStore.Audio.Media.DISPLAY_NAME, filename)
        put(MediaStore.Audio.Media.TITLE, filename.removeSuffix(".wav"))
        put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
        put(MediaStore.Audio.Media.RELATIVE_PATH, path)
        put(MediaStore.Audio.Media.IS_NOTIFICATION, 1)
        put(MediaStore.Audio.Media.IS_MUSIC, 0)
        put(MediaStore.Audio.Media.IS_PENDING, 1)
    }
    val uri = checkNotNull(resolver.insert(media, values))
    try {
        writeTo(context, uri)
        val publish = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
        check(resolver.update(uri, publish, null, null) == 1)
    } catch (error: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw error
    }
}
