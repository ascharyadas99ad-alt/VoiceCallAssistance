package com.voice.call

import android.app.*
import android.app.admin.DevicePolicyManager
import android.content.*
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.*
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.speech.*
import android.speech.tts.*
import android.telecom.TelecomManager
import java.text.SimpleDateFormat
import java.util.*

class VoiceService : Service() {
  private val main = Handler(Looper.getMainLooper())
  private var rec: SpeechRecognizer? = null
  private lateinit var tts: TextToSpeech
  private var wake: PowerManager.WakeLock? = null
  private var peak = 0f
  private var alive = true
  private val restart = Runnable { listen() }

  override fun onBind(i: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("v", "Voice", NotificationManager.IMPORTANCE_LOW))
    val n = Notification.Builder(this, "v").setContentTitle("Voice Call is listening")
      .setSmallIcon(android.R.drawable.ic_btn_speak_now)
      .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
      .build()
    if (Build.VERSION.SDK_INT >= 30) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    else startForeground(1, n)
    wake = getSystemService(PowerManager::class.java)
      .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "voice:listen").apply { acquire() }
    tts = TextToSpeech(this) {}
    tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
      override fun onDone(id: String?) = again(200)
      @Deprecated("Deprecated in Java")
      override fun onError(id: String?) = again(200)
    })
    listen()
  }

  private fun again(ms: Long) {
    main.removeCallbacks(restart)
    if (alive) main.postDelayed(restart, ms)
  }

  private fun listen() {
    rec?.destroy()
    peak = 0f
    rec = SpeechRecognizer.createSpeechRecognizer(this).apply {
      setRecognitionListener(object : RecognitionListener {
        override fun onResults(b: Bundle) {
          val said = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.lowercase()
          // Loudness stands in for distance; tune these values for your phone
          val need = floatArrayOf(-10f, 4f, 7f)[getSharedPreferences("s", MODE_PRIVATE).getInt("range", 0)]
          if (said == null || peak < need || !handle(said.trim())) again(200)
        }
        override fun onError(e: Int) = again(if (e == SpeechRecognizer.ERROR_NO_MATCH) 200 else 1500)
        override fun onRmsChanged(v: Float) { if (v > peak) peak = v }
        override fun onReadyForSpeech(b: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(b: Bundle?) {}
        override fun onEvent(t: Int, b: Bundle?) {}
      })
      startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN"))
    }
  }

  private fun say(t: String) { tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "u") }

  /** Returns true if it spoke (listening restarts after speech). */
  private fun handle(s: String): Boolean {
    val telecom = getSystemService(TelecomManager::class.java)
    try {
      when {
        s in listOf("receive call", "receive the call", "answer call", "pick up") -> { telecom.acceptRingingCall(); return false }
        s in listOf("end call", "cut call", "reject call", "cut the call") -> { telecom.endCall(); return false }
        s.startsWith("call ") -> call(s.removePrefix("call ").trim())
        s.contains("battery") -> say("Battery is ${getSystemService(BatteryManager::class.java)
          .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} percent")
        s == "time" || s.contains("what time") || s.contains("the time") ->
          say("The time is " + SimpleDateFormat("h:mm a", Locale.US).format(Date()))
        s == "lock" || s == "lock phone" || s == "lock the phone" -> {
          val dpm = getSystemService(DevicePolicyManager::class.java)
          if (dpm.isAdminActive(ComponentName(this, Admin::class.java))) { dpm.lockNow(); return false }
          say("Please enable voice lock in the app")
        }
        s == "wake up" || s.startsWith("unlock") -> {
          @Suppress("DEPRECATION")
          getSystemService(PowerManager::class.java).newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "voice:screen").acquire(8000)
          say("Screen is on. Please unlock with your finger or pin")
        }
        else -> return false
      }
    } catch (e: SecurityException) { say("Permission missing") }
    return true
  }

  private fun call(name: String) {
    val found = linkedMapOf<String, String>()
    contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER),
      "${Phone.DISPLAY_NAME} LIKE ?", arrayOf("$name%"), null)?.use {
      while (it.moveToNext()) found.putIfAbsent(it.getString(0).lowercase(), it.getString(1))
    }
    val number = found[name] ?: found.values.singleOrNull()
    when {
      number != null -> {
        getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", number, null), Bundle())
        say("Calling $name")
      }
      found.isEmpty() -> say("No contact named $name")
      else -> say("Many contacts found. Say the full name: " + found.keys.take(3).joinToString())
    }
  }

  override fun onDestroy() {
    alive = false
    main.removeCallbacks(restart)
    rec?.destroy()
    tts.shutdown()
    wake?.release()
    super.onDestroy()
  }
}
