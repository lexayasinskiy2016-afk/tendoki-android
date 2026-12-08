package com.narlow.tendoki

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Управление Spotify без регистрации на сайте Spotify.
 *
 * Способ 1 (лучший): через плеер Spotify напрямую, как умные часы и машины.
 *   Нужно один раз разрешить TENDOKI «Доступ к уведомлениям».
 *   Тогда песня включается БЕЗ переброса в Spotify.
 * Способ 2 (запасной): команда «найди и включи», как у Google Ассистента.
 */
class SpotifyControl(private val context: Context) {

    companion object { const val SPOTIFY = "com.spotify.music" }

    var onTrack: ((name: String, artist: String) -> Unit)? = null
    var onPlaying: ((Boolean) -> Unit)? = null

    var lastName = ""
        private set
    var lastArtist = ""
        private set
    var isPlaying = false
        private set

    private val main = Handler(Looper.getMainLooper())
    private var watched: MediaController? = null

    fun isInstalled(): Boolean = try {
        context.packageManager.getPackageInfo(SPOTIFY, 0); true
    } catch (e: Exception) { false }

    /** Разрешил ли пользователь TENDOKI управлять плеерами. */
    fun hasAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** Плеер Spotify, если он запущен и есть разрешение. */
    fun controller(): MediaController? {
        if (!hasAccess()) return null
        return try {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            msm.getActiveSessions(ComponentName(context, TendokiListener::class.java))
                .firstOrNull { it.packageName == SPOTIFY }
                ?.also { watch(it) }
        } catch (e: SecurityException) { null }
    }

    private val cb = object : MediaController.Callback() {
        override fun onMetadataChanged(m: MediaMetadata?) { readMeta(m) }
        override fun onPlaybackStateChanged(s: PlaybackState?) { readState(s) }
    }

    private fun watch(c: MediaController) {
        if (watched?.sessionToken == c.sessionToken) return
        try { watched?.unregisterCallback(cb) } catch (e: Exception) { }
        watched = c
        c.registerCallback(cb, main)
        readMeta(c.metadata)
        readState(c.playbackState)
    }

    private fun readMeta(m: MediaMetadata?) {
        if (m == null) return
        val n = m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return
        val a = m.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        if (n == lastName && a == lastArtist) return
        lastName = n; lastArtist = a
        onTrack?.invoke(n, a)
    }

    private fun readState(s: PlaybackState?) {
        val p = s?.state == PlaybackState.STATE_PLAYING
        if (p != isPlaying) { isPlaying = p; onPlaying?.invoke(p) }
    }

    /** Результат: true, если песню включили прямо через плеер (без переброса). */
    enum class How { DIRECT, OPENED_SPOTIFY, FAILED }

    fun playSearch(query: String): How {
        val c = controller()
        if (c != null) {
            c.transportControls.playFromSearch(query, Bundle().apply {
                putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
                putString(MediaStore.EXTRA_MEDIA_TITLE, query)
            })
            return How.DIRECT
        }
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            setPackage(SPOTIFY)
            putExtra("query", query)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
            putExtra(MediaStore.EXTRA_MEDIA_TITLE, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try { context.startActivity(i); How.OPENED_SPOTIFY } catch (e: ActivityNotFoundException) { How.FAILED }
    }

    fun playPlaylist(name: String): How {
        val c = controller()
        if (c != null) {
            c.transportControls.playFromSearch(name, Bundle().apply {
                putString(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/playlist")
                putString("android.intent.extra.playlist", name)
            })
            return How.DIRECT
        }
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            setPackage(SPOTIFY)
            putExtra("query", name)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/playlist")
            putExtra("android.intent.extra.playlist", name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try { context.startActivity(i); How.OPENED_SPOTIFY } catch (e: ActivityNotFoundException) { How.FAILED }
    }

    /** Запустить Spotify, чтобы появился его плеер (нужно один раз после включения телефона). */
    fun openSpotify(): Boolean {
        val i = context.packageManager.getLaunchIntentForPackage(SPOTIFY) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { context.startActivity(i); true } catch (e: Exception) { false }
    }

    private fun key(code: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val t = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }

    fun pause() { controller()?.transportControls?.pause() ?: key(KeyEvent.KEYCODE_MEDIA_PAUSE) }
    fun resume() { controller()?.transportControls?.play() ?: key(KeyEvent.KEYCODE_MEDIA_PLAY) }
    fun next() { controller()?.transportControls?.skipToNext() ?: key(KeyEvent.KEYCODE_MEDIA_NEXT) }
    fun previous() { controller()?.transportControls?.skipToPrevious() ?: key(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }

    fun volume(up: Boolean) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
    }

    /** Запасной способ узнать песню: настройка Spotify «Device Broadcast Status». */
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i == null) return
            when (i.action) {
                "com.spotify.music.metadatachanged" -> {
                    val n = i.getStringExtra("track") ?: ""
                    val a = i.getStringExtra("artist") ?: ""
                    if (n.isNotBlank() && (n != lastName || a != lastArtist)) { lastName = n; lastArtist = a; onTrack?.invoke(n, a) }
                }
                "com.spotify.music.playbackstatechanged" -> {
                    val p = i.getBooleanExtra("playing", false)
                    if (p != isPlaying) { isPlaying = p; onPlaying?.invoke(p) }
                }
            }
        }
    }

    fun start() {
        val f = IntentFilter().apply {
            addAction("com.spotify.music.metadatachanged")
            addAction("com.spotify.music.playbackstatechanged")
        }
        ContextCompat.registerReceiver(context, receiver, f, ContextCompat.RECEIVER_EXPORTED)
        controller()
    }

    fun stop() {
        try { context.unregisterReceiver(receiver) } catch (e: Exception) { }
        try { watched?.unregisterCallback(cb) } catch (e: Exception) { }
    }
}
