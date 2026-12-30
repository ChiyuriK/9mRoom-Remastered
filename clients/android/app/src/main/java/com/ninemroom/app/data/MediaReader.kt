package com.ninemroom.app.data

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock

data class MediaInfo(
    val packageName: String,
    val title: String,
    val artist: String,
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
)

class MediaReader(private val context: Context) {
    private val settings = AppSettings(context)
    fun isEnabled(): Boolean {
        val enabled = android.provider.Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ).orEmpty()
        return enabled.contains(context.packageName)
    }

    fun current(): MediaInfo? {
        if (!isEnabled()) return null
        return try {
            val manager = context.getSystemService(MediaSessionManager::class.java)
            val component = ComponentName(context, com.ninemroom.app.service.MediaListenerService::class.java)
            val allowed = if (settings.mediaWhitelistEnabled) {
                settings.mediaWhitelistPackages
            } else {
                null
            }
            if (allowed != null && allowed.isEmpty()) return null
            val sessions = manager.getActiveSessions(component)
                .filter { allowed == null || it.packageName in allowed }
            val session = sessions.firstOrNull { controller ->
                controller.playbackState?.state == PlaybackState.STATE_PLAYING
            } ?: sessions.firstOrNull() ?: return null
            val metadata = session.metadata ?: return null
            val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
            if (title.isBlank()) return null
            val playbackState = session.playbackState
            val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING
            val rawPosition = (playbackState?.position ?: 0L).coerceAtLeast(0L)
            val duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
            val lastUpdateElapsed = playbackState?.lastPositionUpdateTime ?: 0L
            val speed = playbackState?.playbackSpeed?.takeIf { it > 0f && it.isFinite() } ?: 1f
            val position = if (isPlaying && lastUpdateElapsed > 0L) {
                val deltaMs = (SystemClock.elapsedRealtime() - lastUpdateElapsed).coerceAtLeast(0L)
                val extrapolated = rawPosition + (deltaMs * speed).toLong()
                if (duration > 0L) extrapolated.coerceIn(0L, duration) else extrapolated
            } else {
                if (duration > 0L) rawPosition.coerceIn(0L, duration) else rawPosition
            }
            MediaInfo(
                packageName = session.packageName,
                title = title,
                artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(),
                isPlaying = isPlaying,
                positionMs = position,
                durationMs = duration,
            )
        } catch (_: Exception) {
            null
        }
    }
}
