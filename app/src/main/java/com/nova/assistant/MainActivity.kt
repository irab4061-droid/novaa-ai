package com.nova.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.*
import android.provider.AlarmClock
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.widget.*
import java.util.Locale

class MainActivity : Activity(), RecognitionListener {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("nova", MODE_PRIVATE) }
    private val colors = intArrayOf(Color.CYAN, 0xFF3D7BFF.toInt(), 0xFF9B5CFF.toInt(), 0xFFFF4FA3.toInt())
    private val langs = arrayOf("en-US", "bn-BD", "hi-IN")
    private val wake = setOf("nova", "noba", "নোভা", "নোবা", "नोवा")
    private lateinit var orb: OrbView
    private lateinit var status: TextView
    private lateinit var tts: TextToSpeech
    private var recognizer: SpeechRecognizer? = null
    private var session = false
    private var listening = false
    private var visible = false
    private var pendingHour = -1
    private var pendingMinute = 0
    private var after: (() -> Unit)? = null
    private var torchOn = false
    private var reply = "en-US"
    private val timeout = Runnable { sleep() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        orb = OrbView(this).apply {
            color = colors[prefs.getInt("color", 0)]
            setOnClickListener { tts.stop(); after = null; startSession("") }
        }
        status = TextView(this).apply { textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.WHITE) }
        val colorButton = Button(this).apply {
            text = "Orb colour"
            setOnClickListener {
                val i = (prefs.getInt("color", 0) + 1) % colors.size
                prefs.edit().putInt("color", i).apply()
                orb.color = colors[i]
            }
        }
        val langButton = Button(this).apply {
            text = "Speech: " + prefs.getString("lang", "en-US")
            setOnClickListener {
                val next = langs[(langs.indexOf(prefs.getString("lang", "en-US")) + 1) % langs.size]
                prefs.edit().putString("lang", next).apply()
                text = "Speech: $next"
                sleep()
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF05070F.toInt())
            setPadding(32, 48, 32, 32)
            addView(orb, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(status)
            addView(colorButton)
            addView(langButton)
        })
        tts = TextToSpeech(this) {}
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { handler.post { spoken() } }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { handler.post { spoken() } }
        })
        (getSystemService(CAMERA_SERVICE) as CameraManager).registerTorchCallback(object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(id: String, on: Boolean) { torchOn = on }
        }, handler)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    override fun onResume() {
        super.onResume()
        visible = true
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { status.text = "Speech recognition is not available"; return }
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { it.setRecognitionListener(this) }
        sleep()
    }

    override fun onPause() {
        visible = false
        session = false
        listening = false
        after = null
        handler.removeCallbacksAndMessages(null)
        tts.stop()
        recognizer?.destroy()
        recognizer = null
        super.onPause()
    }

    override fun onDestroy() { tts.shutdown(); super.onDestroy() }

    private fun listen(delay: Long = 300) {
        handler.postDelayed({
            if (!visible || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return@postDelayed
            recognizer?.cancel()
            listening = true
            recognizer?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.getString("lang", "en-US")))
        }, delay)
    }

    private fun sleep() {
        session = false
        pendingHour = -1
        listening = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        orb.mode = Mode.IDLE
        status.text = "Say “NOVA” or tap the orb"
        listen(800)
    }

    private fun say(text: String, then: () -> Unit) {
        listening = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        status.text = text
        orb.mode = Mode.SPEAKING
        after = then
        tts.language = Locale.forLanguageTag(reply)
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nova") != TextToSpeech.SUCCESS) handler.postDelayed({ spoken() }, 1200)
    }

    private fun spoken() { val next = after; after = null; next?.invoke() }

    private fun tr(en: String, bn: String, hi: String) = when (reply) { "bn-BD" -> bn; "hi-IN" -> hi; else -> en }

    private fun startSession(command: String) {
        session = true
        if (command.isEmpty()) say(tr("Yes?", "বলুন?", "जी?")) { listen(100) } else run(command)
    }

    private fun finishWith(text: String) = say(text) { sleep() }

    private fun run(input: String) {
        orb.mode = Mode.PROCESSING
        status.text = input
        var c = input.lowercase()
        "০১২৩৪৫৬৭৮৯".forEachIndexed { i, d -> c = c.replace(d, '0' + i) }
        "०१२३४५६७८९".forEachIndexed { i, d -> c = c.replace(d, '0' + i) }
        val words = c.split(" ")
        fun has(vararg k: String) = k.any { c.contains(it) }
        fun word(vararg k: String) = k.any { it in words }
        val am = word("am", "a.m.", "sokal", "সকাল", "सुबह")
        val pm = word("pm", "p.m.", "rat", "bikel", "রাত", "বিকেল", "शाम", "रात")

        if (word("cancel", "stop", "বাতিল", "रुको")) return finishWith(tr("Okay.", "ঠিক আছে।", "ठीक है।"))
        if (pendingHour >= 0) {
            if (am || pm) return alarm(pendingHour, pendingMinute, pm)
            return say(tr("AM or PM?", "সকাল নাকি রাত?", "सुबह या रात?")) { listen(100) }
        }
        if (has("flashlight", "torch", "টর্চ", "टॉर्च")) return torch(!(word("off", "bondho", "বন্ধ", "बंद")))
        if (has("battery", "ব্যাটারি", "बैटरी")) {
            val p = (getSystemService(BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            return finishWith(tr("Battery is at $p percent.", "ব্যাটারি $p শতাংশ।", "बैटरी $p प्रतिशत है।"))
        }
        if (has("alarm", "অ্যালার্ম", "अलार्म")) {
            val names = mapOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
                "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "সাতটায়" to 7, "সাত" to 7, "सात" to 7, "shat" to 7, "satta" to 7)
            val m = Regex("(\\d{1,2})(?::(\\d{2}))?").find(c)
            val hour = m?.groupValues?.get(1)?.toInt() ?: words.firstNotNullOfOrNull { names[it] }
            val minute = m?.groupValues?.get(2)?.toIntOrNull() ?: 0
            if (hour == null || hour > 23 || minute > 59) return finishWith(tr("Please say the alarm with a time.", "সময়সহ আবার বলুন।", "समय के साथ फिर बोलिए।"))
            if (hour == 0 || hour > 12) return setAlarm(hour, minute)
            if (am || pm) return alarm(hour, minute, pm)
            pendingHour = hour
            pendingMinute = minute
            return say(tr("AM or PM?", "সকাল নাকি রাত?", "सुबह या रात?")) { listen(100) }
        }
        if (has("open", "khulo", "খোল", "खोल")) {
            val wanted = c.replace("ইউটিউব", "youtube").replace("यूट्यूब", "youtube")
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val app = packageManager.queryIntentActivities(launcher, 0)
                .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
                .filter { wanted.contains(it.first.lowercase()) }.maxByOrNull { it.first.length }
                ?: return finishWith(tr("I couldn't find that app.", "অ্যাপটি পাইনি।", "वह ऐप नहीं मिला।"))
            val open = packageManager.getLaunchIntentForPackage(app.second) ?: return finishWith("I can't open that app.")
            return say(tr("Opening ${app.first}.", "${app.first} খুলছি।", "${app.first} खोल रही हूँ।")) { startActivity(open) }
        }
        finishWith(tr("I can't do that yet.", "এটা এখনো পারি না।", "यह अभी नहीं कर सकती।"))
    }

    private fun torch(on: Boolean) {
        try {
            val cm = getSystemService(CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            cm.setTorchMode(id, on)
        } catch (e: Exception) {
            return finishWith("I couldn't control the flashlight.")
        }
        handler.postDelayed({
            finishWith(if (torchOn != on) "The flashlight did not respond."
                else if (on) tr("Flashlight is on.", "টর্চ চালু হয়েছে।", "टॉर्च चालू है।")
                else tr("Flashlight is off.", "টর্চ বন্ধ হয়েছে।", "टॉर्च बंद है।"))
        }, 500)
    }

    private fun alarm(hour: Int, minute: Int, pm: Boolean) = setAlarm(hour % 12 + if (pm) 12 else 0, minute)

    private fun setAlarm(hour: Int, minute: Int) {
        val i = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        try { startActivity(i) } catch (e: Exception) { return finishWith("No clock app accepted the alarm.") }
        val time = "%d:%02d".format(hour, minute)
        finishWith(tr("I asked your clock to set $time.", "$time এর অ্যালার্ম ঘড়িতে পাঠিয়েছি।", "$time का अलार्म घड़ी को भेजा है।"))
    }

    override fun onResults(results: Bundle?) {
        if (!listening) return
        listening = false
        handler.removeCallbacks(timeout)
        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
        reply = if (text.any { it in '\u0980'..'\u09FF' }) "bn-BD" else if (text.any { it in '\u0900'..'\u097F' }) "hi-IN" else "en-US"
        val words = text.split(" ")
        val at = words.indexOfFirst { it.lowercase().trim(',', '.', '!') in wake }
        val command = if (at >= 0) words.drop(at + 1).joinToString(" ") else text
        when {
            session && command.isNotEmpty() -> run(command)
            !session && at >= 0 -> startSession(command)
            session -> sleep()
            else -> listen()
        }
    }

    override fun onError(error: Int) {
        if (!listening) return
        listening = false
        if (session) sleep() else listen(1500)
    }

    override fun onReadyForSpeech(params: Bundle?) {
        if (session) { orb.mode = Mode.LISTENING; status.text = "Listening…"; handler.postDelayed(timeout, 3000) }
    }
    override fun onBeginningOfSpeech() { handler.removeCallbacks(timeout) }
    override fun onRmsChanged(rmsdB: Float) { orb.level = (rmsdB / 10f).coerceIn(0f, 1f) }
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() { if (session) orb.mode = Mode.PROCESSING }
    override fun onPartialResults(partialResults: Bundle?) {}
    override fun onEvent(eventType: Int, params: Bundle?) {}
}
