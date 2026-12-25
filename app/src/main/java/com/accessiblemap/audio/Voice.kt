package com.accessiblemap.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.speech.tts.TextToSpeech
import com.accessiblemap.R
import java.util.Locale

/** Short sounds played when the finger touches something on the map (from Navia, Apache-2.0). */
enum class Earcon { NONE, POINT, WAY, AREA, EDGE, DONE }

/**
 * App-wide speech + sound. Uses its own TextToSpeech so map exploration speaks
 * immediately (flushing the previous item) instead of queueing behind TalkBack.
 */
object Voice {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null
    private lateinit var pool: SoundPool
    private val sounds = HashMap<Earcon, Int>()

    var speechRate = 1.1f
        set(value) { field = value; tts?.setSpeechRate(value); hq?.setSpeechRate(value) }

    fun init(context: Context) {
        val app = context.applicationContext
        pool = SoundPool.Builder()
            .setMaxStreams(3)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            ).build()
        sounds[Earcon.POINT] = pool.load(app, R.raw.point_touch, 1)
        sounds[Earcon.WAY] = pool.load(app, R.raw.way_touch, 1)
        sounds[Earcon.AREA] = pool.load(app, R.raw.beep, 1)
        sounds[Earcon.EDGE] = pool.load(app, R.raw.ding, 1)
        sounds[Earcon.DONE] = pool.load(app, R.raw.success, 1)

        initHq(app)
        tts = TextToSpeech(app) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault().takeIf {
                    tts?.isLanguageAvailable(it) ?: TextToSpeech.LANG_NOT_SUPPORTED >= TextToSpeech.LANG_AVAILABLE
                } ?: Locale.US
                speechRate = com.accessiblemap.settings.Settings.speechRate
                tts?.setSpeechRate(speechRate)
                if (com.accessiblemap.settings.Settings.urdu) setUrdu(true)
                tts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                ready = true
                pending?.let { speak(it) }
                pending = null
            }
        }
    }

    // ---- High-quality voice for information a button gives (What's here, Lock, Forward...) ----
    // A second speech engine: Google's, with a natural English female voice. The phone's default
    // engine (e.g. Eloquence) stays for fast map exploration.
    private var hq: TextToSpeech? = null
    private var hqReady = false
    /** Name of the voice in use, for Settings / testing. */
    var hqVoiceName: String? = null
        private set
    private val FEMALE = listOf(
        "en-us-x-tpf-local", "en-us-x-sfg-local", "en-us-x-iob-local", "en-us-x-iog-local", "en-us-x-tpc-local",
        "en-gb-x-gba-local", "en-gb-x-gbc-local", "en-gb-x-gbg-local", "en-au-x-aua-local", "en-au-x-auc-local",
        "en-in-x-ena-local", "en-in-x-ahp-local",
        "en-us-x-tpf-network", "en-us-x-sfg-network", "en-us-x-iob-network", "en-gb-x-gba-network",
    )

    private fun initHq(app: Context) {
        hq = TextToSpeech(app, { status ->
            val t = hq
            if (status != TextToSpeech.SUCCESS || t == null) return@TextToSpeech
            val voices = try { t.voices?.toList() ?: emptyList() } catch (e: Exception) { emptyList() }
            val byName = voices.associateBy { it.name }
            val pick = FEMALE.firstNotNullOfOrNull { byName[it]?.takeIf { v -> !v.features.contains("notInstalled") } }
                ?: voices.filter {
                    it.locale.language == "en" && !it.isNetworkConnectionRequired &&
                        it.quality >= android.speech.tts.Voice.QUALITY_HIGH &&
                        !it.features.contains("notInstalled") && !it.name.contains("male", true)
                }.maxByOrNull { it.quality }
            android.util.Log.i("Voice", "HQ pick=${pick?.name} of ${voices.count { it.locale.language == "en" }} English voices")
            if (pick == null) return@TextToSpeech      // no good voice: keep using the default one
            t.voice = pick
            hqVoiceName = pick.name
            t.setSpeechRate(speechRate)
            t.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            hqReady = true
        }, "com.google.android.tts")
    }

    private fun hqOk() = hqReady && !com.accessiblemap.settings.Settings.urdu

    /** Information a button gave: spoken in the high-quality female voice (now, interrupting). */
    fun info(text: String) {
        if (!hqOk()) { speak(text); return }
        tts?.stop()
        hq?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "i")
    }

    /** Like [info], but after what is being said. */
    fun infoQueue(text: String) {
        if (!hqOk()) { queue(text); return }
        hq?.speak(text, TextToSpeech.QUEUE_ADD, null, "iq")
    }

    /** Speak now, interrupting whatever was being said. */
    fun speak(text: String) {
        hq?.stop()
        if (!ready) { pending = text; return }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u")
    }

    /** Speak after whatever is currently being said. */
    fun queue(text: String) {
        if (!ready) { pending = (pending?.plus(". ") ?: "") + text; return }
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "q")
    }

    fun stop() { tts?.stop(); hq?.stop() }

    /** True while something is being said. */
    fun busy() = tts?.isSpeaking == true || hq?.isSpeaking == true

    /** Switch between Urdu and the phone's language. Returns false if no Urdu voice is installed. */
    fun setUrdu(urdu: Boolean): Boolean {
        val t = tts ?: return false
        if (!urdu) { t.language = Locale.getDefault(); return true }
        for (loc in listOf(Locale("ur", "PK"), Locale("ur", "IN"), Locale("ur"))) {
            if (t.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE) { t.language = loc; return true }
        }
        return false
    }

    fun play(e: Earcon, volume: Float = 0.6f) {
        val id = sounds[e] ?: return
        pool.play(id, volume, volume, 1, 0, 1f)
    }
}
