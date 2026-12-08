package com.narlow.tendoki

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import androidx.core.content.ContextCompat

/**
 * Управление Spotify БЕЗ регистрации на сайте Spotify.
 *  - Включить песню: та же команда, что даёт Google Ассистент («играть по поиску»).
 *  - Пауза / дальше / следующая: обычные кнопки музыки, как на наушниках.
 *  - Что играет: Spotify сам рассказывает, если включить в его настройках
 *    «Device Broadcast Status» («Трансляция статуса устройства»).
 */
class SpotifyControl(private val context: Context) {

    var onTrack: ((name: String, artist: String) -> Unit)? = null
    var onPlaying: ((Boolean) -> Unit)? = null

    var lastName = ""
        private set
    var lastArtist = ""
        private set
    var isPlaying = false
        private set

    fun isInstalled(): Boolean = try {
        context.packageManager.getPackageInfo("com.spotify.music", 0); true
    } catch (e: Exception) { false }

    /** «Найди и включи». Spotify сам ищет песню и начинает играть. */
    fun playSearch(query: String, title: String? = null, artist: String? = null): Boolean {
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            setPackage("com.spotify.music")
            putExtra("query", query)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
            if (!title.isNullOrBlank()) putExtra(MediaStore.EXTRA_MEDIA_TITLE, title)
            if (!artist.isNullOrBlank()) putExtra(MediaStore.EXTRA_MEDIA_ARTIST, artist)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try { context.startActivity(i); true } catch (e: ActivityNotFoundException) { false }
    }

    /** Открыть страницу «Любимые треки» в Spotify. */
    fun openLiked(): Boolean {
        val i = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("spotify:collection:tracks")).apply {
            setPackage("com.spotify.music")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try { context.startActivity(i); true } catch (e: ActivityNotFoundException) { false }
    }

    /** «Включи любимые»: просим Spotify найти плейлист. */
    fun playPlaylist(name: String): Boolean {
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            setPackage("com.spotify.music")
            putExtra("query", name)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/playlist")
            putExtra("android.intent.extra.playlist", name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try { context.startActivity(i); true } catch (e: ActivityNotFoundException) { false }
    }

    private fun key(code: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val t = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }

    fun pause() = key(KeyEvent.KEYCODE_MEDIA_PAUSE)
    fun resume() = key(KeyEvent.KEYCODE_MEDIA_PLAY)
    fun next() = key(KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous() = key(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    fun volume(up: Boolean) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i == null) return
            when (i.action) {
                "com.spotify.music.metadatachanged" -> {
                    lastName = i.getStringExtra("track") ?: ""
                    lastArtist = i.getStringExtra("artist") ?: ""
                    if (lastName.isNotBlank()) onTrack?.invoke(lastName, lastArtist)
                }
                "com.spotify.music.playbackstatechanged" -> {
                    isPlaying = i.getBooleanExtra("playing", false)
                    onPlaying?.invoke(isPlaying)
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
    }

    fun stop() {
        try { context.unregisterReceiver(receiver) } catch (e: Exception) { }
    }
}
