package com.voice.call

import android.Manifest.permission.*
import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.*

class MainActivity : Activity() {
  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
    fun button(t: String, f: () -> Unit) = box.addView(Button(this).apply { text = t; setOnClickListener { f() } })
    button("1. Allow permissions") {
      requestPermissions(arrayOf(RECORD_AUDIO, CALL_PHONE, ANSWER_PHONE_CALLS, READ_CONTACTS, POST_NOTIFICATIONS), 1)
    }
    button("2. Enable voice lock") {
      startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(this, Admin::class.java)))
    }
    button("3. Battery: set app to Unrestricted") {
      startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
    val prefs = getSharedPreferences("s", MODE_PRIVATE)
    box.addView(TextView(this).apply { text = "\nVoice distance" })
    box.addView(Spinner(this).apply {
      adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item,
        listOf("Any (far also)", "Medium", "Near only"))
      setSelection(prefs.getInt("range", 0))
      onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, i: Int, id: Long) {
          prefs.edit().putInt("range", i).apply()
        }
        override fun onNothingSelected(p: AdapterView<*>?) {}
      }
    })
    button("START listening") {
      if (checkSelfPermission(RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        startForegroundService(Intent(this, VoiceService::class.java))
      else Toast.makeText(this, "Allow permissions first", Toast.LENGTH_SHORT).show()
    }
    button("STOP") { stopService(Intent(this, VoiceService::class.java)) }
    box.addView(TextView(this).apply {
      text = "\nSay: call Rahul • receive call • end call • battery • time • lock phone • wake up"
    })
    setContentView(ScrollView(this).apply { addView(box) })
  }
}
