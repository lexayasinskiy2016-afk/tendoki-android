package com.narlow.tendoki

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var face: FaceView
    private lateinit var status: TextView
    private lateinit var bubble: TextView
    private lateinit var heard: TextView
    private lateinit var nowPlaying: TextView
    private lateinit var spotifyInfo: TextView
    private lateinit var input: EditText
    private lateinit var playlistInput: EditText

    private lateinit var spotify: SpotifyControl
    private var askedAt = 0L
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val main = Handler(Looper.getMainLooper())
    private var waitSong = false
    private var afterSpeak: (() -> Unit)? = null

    private val orange = Color.rgb(255, 122, 47)
    private val bg = Color.rgb(22, 18, 15)
    private val card = Color.rgb(36, 28, 23)
    private val ink = Color.rgb(251, 238, 226)
    private val mute = Color.rgb(201, 173, 153)
    private val green = Color.rgb(29, 185, 84)

    companion object { private const val VOICE_REQUEST = 42 }

    // ---------------- экран ----------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        spotify = SpotifyControl(this)
        spotify.onTrack = { name, artist -> onSpotifyTrack(name, artist) }
        spotify.onPlaying = { p ->
            if (p && face.mood == FaceView.Mood.IDLE) setMood(FaceView.Mood.DANCE)
            if (!p && face.mood == FaceView.Mood.DANCE) setMood(FaceView.Mood.IDLE)
            if (nowPlaying.text.isNotEmpty()) nowPlaying.text = (if (p) "🎶 " else "⏸ ") + nowPlaying.text.toString().removePrefix("🎶 ").removePrefix("⏸ ")
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(32))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val scroll = ScrollView(this).apply { setBackgroundColor(bg); addView(col) }

        col.addView(label("TENDOKI", 34f, ink, true))

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(36), dp(28), dp(36))
            background = round(orange, dp(80).toFloat())
        }
        face = FaceView(this)
        val screen = LinearLayout(this).apply {
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = round(Color.BLACK, dp(14).toFloat())
            addView(face)
        }
        body.addView(screen)
        col.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })

        status = label("ждёт команду", 14f, mute, false)
        col.addView(status)
        heard = label("", 14f, mute, false)
        col.addView(heard)
        bubble = label("Привет! Я TENDOKI 🦊", 18f, ink, false).apply {
            background = round(card, dp(18).toFloat())
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        col.addView(bubble, full(top = 8))

        val mic = Button(this).apply {
            text = "🎤"
            textSize = 30f
            background = round(orange, dp(42).toFloat())
            setOnClickListener { listen() }
        }
        col.addView(mic, LinearLayout.LayoutParams(dp(84), dp(84)).apply { topMargin = dp(16) })

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        input = edit("или напиши команду").apply {
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, _, _ -> sendTyped(); true }
        }
        row.addView(input, LinearLayout.LayoutParams(0, dp(52), 1f))
        row.addView(button("Сказать", ink, bg) { sendTyped() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(52)).apply { leftMargin = dp(8) })
        col.addView(row, full(top = 16))

        nowPlaying = label("", 15f, green, true).apply { visibility = View.GONE }
        col.addView(nowPlaying, full(top = 12))
        val ctrl = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        ctrl.addView(button("⏸", ink, bg) { spotify.pause() })
        ctrl.addView(button("▶", ink, bg) { spotify.resume() })
        ctrl.addView(button("⏭", ink, bg) { spotify.next() })
        col.addView(ctrl, full(top = 8))

        // ---- настройки Spotify ----
        val set = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = round(card, dp(18).toFloat())
        }
        set.addView(label("Spotify", 20f, ink, true).apply { gravity = Gravity.START })
        spotifyInfo = label("", 14f, mute, false).apply { gravity = Gravity.START }
        set.addView(spotifyInfo)
        set.addView(label("Чтобы песни включались БЕЗ переброса в Spotify, разреши TENDOKI управлять музыкой: нажми кнопку ниже и включи TENDOKI в списке «Доступ к уведомлениям». Уведомления TENDOKI не читает, это нужно только для плеера.", 14f, mute, false).apply { gravity = Gravity.START })
        set.addView(button("Разрешить управлять музыкой", orange, Color.WHITE) {
            try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (e: Exception) { spotifyInfo.text = "Открой: Настройки → Приложения → Специальный доступ → Доступ к уведомлениям" }
        }, full(top = 10))
        playlistInput = edit("Название плейлиста «любимые»").apply {
            setText(getSharedPreferences("tendoki", MODE_PRIVATE).getString("fav", "Любимые треки"))
        }
        set.addView(playlistInput, full(top = 8))
        set.addView(button("Сохранить", green, Color.rgb(6, 33, 15)) {
            getSharedPreferences("tendoki", MODE_PRIVATE).edit().putString("fav", playlistInput.text.toString().trim()).apply()
            spotifyInfo.text = "Сохранено ✅"
        }, full(top = 10))
        col.addView(set, full(top = 24))

        setContentView(scroll)
        spotify.start()

        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.setLanguage(Locale("ru", "RU"))
                tts?.setPitch(1.4f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { main.post { finishSpeak() } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) { main.post { finishSpeak() } }
                })
                ttsReady = true
            }
        }
    }

    override fun onStart() {
        super.onStart()
        spotifyInfo.text = when {
            !spotify.isInstalled() -> "Spotify не установлен. Установи его из Google Play."
            !spotify.hasAccess() -> "Spotify найден ✅ Но управление музыкой ещё не разрешено ⬇️"
            else -> "Spotify найден ✅ Управление музыкой разрешено ✅"
        }
        spotify.controller()
    }

    override fun onDestroy() {
        spotify.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    // ---------------- Spotify ----------------

    private fun onSpotifyTrack(name: String, artist: String) {
        val line = "$name — $artist"
        nowPlaying.visibility = View.VISIBLE
        nowPlaying.text = "🎶 $line"
        if (System.currentTimeMillis() - askedAt < 20000) {
            askedAt = 0L
            setMood(FaceView.Mood.DANCE, "🎶 Играет «$name» от $artist")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == VOICE_REQUEST) {
            val list = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val text = list?.firstOrNull()
            if (resultCode == RESULT_OK && !text.isNullOrBlank()) handle(text) else setMood(FaceView.Mood.IDLE)
        }
    }

    // ---------------- голос ----------------

    private fun listen() {
        setMood(FaceView.Mood.LISTEN, "Слушаю…")
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Скажи команду для TENDOKI")
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, VOICE_REQUEST)
        } catch (e: ActivityNotFoundException) {
            setMood(FaceView.Mood.HUH, "На телефоне нет голосового ввода. Напиши команду.")
        }
    }

    private fun speak(s: String, after: (() -> Unit)? = null) {
        setMood(FaceView.Mood.TALK, s)
        afterSpeak = after
        if (ttsReady) {
            tts?.speak(s.replace("🦊", "").replace("🎶", ""), TextToSpeech.QUEUE_FLUSH, null, "tdk")
        } else {
            main.postDelayed({ finishSpeak() }, (1500L + s.length * 70L))
        }
    }

    private fun finishSpeak() {
        val f = afterSpeak
        afterSpeak = null
        if (f != null) f() else if (face.mood == FaceView.Mood.TALK) setMood(FaceView.Mood.IDLE)
    }

    private fun setMood(m: FaceView.Mood, say: String? = null) {
        face.mood = m
        status.text = when (m) {
            FaceView.Mood.IDLE -> "ждёт команду"
            FaceView.Mood.LISTEN -> "слушает…"
            FaceView.Mood.THINK -> "думает…"
            FaceView.Mood.TALK -> "говорит"
            FaceView.Mood.DANCE -> "играет музыка"
            FaceView.Mood.HUH -> "не понял"
            FaceView.Mood.HAPPY -> "радуется"
        }
        if (say != null) bubble.text = say
    }

    private fun back() {
        setMood(FaceView.Mood.HAPPY)
        main.postDelayed({ if (face.mood == FaceView.Mood.HAPPY) setMood(FaceView.Mood.IDLE) }, 1500)
    }

    // ---------------- команды ----------------

    private fun sendTyped() {
        val t = input.text.toString().trim()
        if (t.isEmpty()) { input.error = "Сначала напиши команду"; return }
        input.setText("")
        handle(t)
    }

    private fun handle(text: String) {
        heard.text = "«$text»"
        setMood(FaceView.Mood.THINK)
        main.postDelayed({ answer(text) }, 600)
    }

    private fun answer(raw: String) {
        val s = raw.lowercase().replace('ё', 'е')
            .replace(Regex("tendoki|тендоки|тендок\\S*"), "").trim()

        if (Regex("^(стоп|хватит|выключи|пауза)").containsMatchIn(s)) {
            waitSong = false; spotify.pause(); speak("Окей, выключаю!") { setMood(FaceView.Mood.IDLE) }; return
        }
        if (Regex("^(дальше|продолжи)").containsMatchIn(s)) { spotify.resume(); setMood(FaceView.Mood.DANCE); return }
        if (Regex("следующ|переключи").containsMatchIn(s)) { spotify.next(); speak("Следующая!") { setMood(FaceView.Mood.DANCE) }; return }
        if (Regex("что (сейчас )?игра").containsMatchIn(s)) {
            speak(if (spotify.lastName.isBlank()) "Не знаю. Включи в Spotify «Device Broadcast Status», и я буду знать." else "Сейчас играет «${spotify.lastName}» от ${spotify.lastArtist}") { back() }; return
        }
        if (Regex("громче").containsMatchIn(s)) { spotify.volume(true); back(); return }
        if (Regex("тише").containsMatchIn(s)) { spotify.volume(false); back(); return }
        if (Regex("предыдущ|назад").containsMatchIn(s)) { spotify.previous(); back(); return }
        if (Regex("любим|мой плейлист").containsMatchIn(s)) {
            val fav = getSharedPreferences("tendoki", MODE_PRIVATE).getString("fav", "Любимые треки") ?: "Любимые треки"
            speak("Включаю твои любимые!") { startMusic("любимые") { spotify.playPlaylist(fav) } }
            return
        }
        if (waitSong || Regex("включи|поставь|музык|песн").containsMatchIn(s)) {
            val q = s.replace(Regex(".*?(включи|поставь)\\s*"), "")
                .replace(Regex("^(мне\\s+)?(песню|песня|музыку|трек)\\s*"), "")
                .replace(Regex("\\s(от|автор[а]?|исполнител[ья])\\s"), " ").trim()
            if (q.isEmpty() || q == "музыку" || q == "что-нибудь") {
                waitSong = true
                speak("Какую песню включить? Скажи название.") { setMood(FaceView.Mood.HUH, "Нажми 🎤 и скажи название") }
                return
            }
            waitSong = false
            playQuery(q); return
        }
        val n = Regex("\\d+(?:[.,]\\d+)?").findAll(s).map { it.value.replace(',', '.').toDouble() }.toList()
        if (n.size >= 2) {
            val a = n[0]; val b = n[1]
            val (r, w) = when {
                Regex("умнож|\\*|×").containsMatchIn(s) -> a * b to "умножить на"
                Regex("подел|раздел|/").containsMatchIn(s) -> (if (b != 0.0) a / b else Double.NaN) to "разделить на"
                Regex("минус|отним|-").containsMatchIn(s) -> a - b to "минус"
                Regex("плюс|прибав|слож|\\+").containsMatchIn(s) -> a + b to "плюс"
                else -> Double.NaN to ""
            }
            if (!r.isNaN()) { speak("${fmt(a)} $w ${fmt(b)} будет ${fmt(r)}!") { back() }; return }
        }
        if (s.contains("привет")) { speak("Привет! Я TENDOKI!") { back() }; return }
        if (s.contains("кто ты") || s.contains("как тебя зовут")) { speak("Я TENDOKI, умная колонка от NARLOW!") { back() }; return }
        if (s.contains("как дела")) { speak("Отлично! Скажи, какую песню включить.") { back() }; return }
        setMood(FaceView.Mood.HUH)
        speak("Хм, я не понял. Повтори, пожалуйста?") { setMood(FaceView.Mood.HUH, "Повтори, пожалуйста?") }
    }

    private fun playQuery(q: String) {
        if (!spotify.isInstalled()) { speak("На телефоне нет Spotify. Установи его из Google Play.") { setMood(FaceView.Mood.IDLE) }; return }
        val nice = q.replace(Regex("(\\d)\\s?д(?![а-я])"), "$1Д").replace(Regex("(\\d)\\s?d\\b", RegexOption.IGNORE_CASE), "$1Д")
        speak("Включаю «$nice»!") { startMusic(nice) { spotify.playSearch(nice) } }
    }

    /** Включить музыку: напрямую через плеер, а если его нет, через приложение Spotify. */
    private fun startMusic(what: String, play: () -> SpotifyControl.How) {
        askedAt = System.currentTimeMillis()
        if (spotify.hasAccess() && spotify.controller() == null) {
            // Плеер Spotify ещё не запущен: открываем Spotify, ждём и включаем через плеер.
            setMood(FaceView.Mood.THINK, "Запускаю Spotify…")
            spotify.openSpotify()
            main.postDelayed({
                play()
                setMood(FaceView.Mood.DANCE, "🎶 $what")
                comeBack()
            }, 3500)
            return
        }
        when (play()) {
            SpotifyControl.How.DIRECT -> setMood(FaceView.Mood.DANCE, "🎶 $what")
            SpotifyControl.How.OPENED_SPOTIFY -> { setMood(FaceView.Mood.DANCE, "🎶 $what"); comeBack() }
            SpotifyControl.How.FAILED -> speak("Spotify не открылся.") { setMood(FaceView.Mood.IDLE) }
        }
    }

    /** Spotify открывается, чтобы начать играть, а через пару секунд TENDOKI возвращается на экран. */
    private fun comeBack() {
        main.postDelayed({
            try {
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            } catch (e: Exception) { }
        }, 2500)
    }

    private fun fmt(d: Double): String = if (d == Math.floor(d) && !d.isInfinite()) d.toLong().toString() else String.format(Locale.US, "%.2f", d).trimEnd('0').trimEnd('.')

    // ---------------- маленькие помощники для экрана ----------------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun round(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = r }

    private fun label(t: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); gravity = Gravity.CENTER
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(6), 0, 0)
    }

    private fun edit(hint: String) = EditText(this).apply {
        this.hint = hint; setHintTextColor(mute); setTextColor(ink); textSize = 16f
        inputType = InputType.TYPE_CLASS_TEXT
        background = round(Color.rgb(48, 37, 30), dp(12).toFloat())
        setPadding(dp(14), 0, dp(14), 0)
        minHeight = dp(52)
    }

    private fun button(t: String, bgc: Int, fg: Int, onClick: () -> Unit) = Button(this).apply {
        text = t; setTextColor(fg); isAllCaps = false; textSize = 16f
        background = round(bgc, dp(12).toFloat())
        setOnClickListener { onClick() }
    }

    private fun full(top: Int = 0) = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }
}
