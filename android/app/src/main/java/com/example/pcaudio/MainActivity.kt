package com.example.pcaudio

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.method.DigitsKeyListener
import android.view.View
import android.widget.ImageView
import android.widget.ScrollView
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var ipInput: EditText
    private lateinit var micCheck: CheckBox
    private lateinit var button: Button
    private lateinit var statusView: TextView
    private lateinit var dot: View

    private val cBg = Color.parseColor("#14112B")
    private val cCard = Color.parseColor("#1F1A40")
    private val cField = Color.parseColor("#2A2455")
    private val cText = Color.parseColor("#F2EFFF")
    private val cMuted = Color.parseColor("#9A93C9")
    private val cAccent = Color.parseColor("#7C5CFF")
    private val cStop = Color.parseColor("#E5484D")
    private val cGreen = Color.parseColor("#3DDC97")
    private val cAmber = Color.parseColor("#FFB84D")
    private val cGrey = Color.parseColor("#6B6591")
    private val handler = Handler(Looper.getMainLooper())

    private val poll = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        window.statusBarColor = cBg
        window.navigationBarColor = cBg

        fun round(color: Int, r: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = r * dp
        }

        val scroll = ScrollView(this).apply {
            setBackgroundColor(cBg)
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(px(24), px(48), px(24), px(24))
        }

        val logo = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(px(84), px(84))
        }

        val title = TextView(this).apply {
            text = "PC Spekar"
            textSize = 26f
            setTextColor(cText)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, px(14), 0, 0)
        }

        val sub = TextView(this).apply {
            text = "ফোন = পিসির স্পিকার + মাইক"
            setTextColor(cMuted)
            gravity = Gravity.CENTER
            setPadding(0, px(4), 0, px(28))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(cCard, 20)
            setPadding(px(20), px(20), px(20), px(20))
        }

        val hint = TextView(this).apply {
            text = "পিসির প্রোগ্রামে যে আইপি দেখাচ্ছে সেটা দিন"
            setTextColor(cMuted)
            textSize = 13f
        }

        ipInput = EditText(this).apply {
            this.hint = "যেমন 192.168.10.225"
            setHintTextColor(cMuted)
            setTextColor(cText)
            textSize = 20f
            inputType = InputType.TYPE_CLASS_PHONE
            keyListener = DigitsKeyListener.getInstance("0123456789.")
            background = round(cField, 12)
            setPadding(px(16), px(14), px(16), px(14))
            setText(prefs.getString("ip", ""))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(10) }
        }

        micCheck = CheckBox(this).apply {
            text = "ফোনের মাইকও পিসিতে পাঠান\n(হেডফোন ব্যবহার করুন)"
            setTextColor(cText)
            buttonTintList = ColorStateList.valueOf(cAccent)
            isChecked = prefs.getBoolean("mic", false)
            setPadding(px(8), px(8), 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(12) }
        }

        card.addView(hint)
        card.addView(ipInput)
        card.addView(micCheck)

        button = Button(this).apply {
            text = "শুরু করুন"
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            stateListAnimator = null
            background = round(cAccent, 28)
            setOnClickListener {
                if (AudioService.isRunning) {
                    AudioService.status = "বন্ধ"
                    stopService(Intent(this@MainActivity, AudioService::class.java))
                } else {
                    begin()
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, px(56)
            ).apply { topMargin = px(24) }
        }

        dot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(px(12), px(12)).apply {
                rightMargin = px(10)
                topMargin = px(4)
            }
        }
        statusView = TextView(this).apply {
            text = "বন্ধ"
            textSize = 15f
            setTextColor(cText)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            background = round(cCard, 16)
            setPadding(px(18), px(16), px(18), px(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(20) }
            addView(dot)
            addView(statusView)
        }

        root.addView(logo)
        root.addView(title)
        root.addView(sub)
        root.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(button)
        root.addView(statusRow)
        scroll.addView(root)
        setContentView(scroll)
        refresh()
    }

    private fun begin() {
        val ip = ipInput.text.toString().trim()
        if (!Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(ip)) {
            Toast.makeText(this, "আইপি ঠিক নয়, যেমন 192.168.10.225", Toast.LENGTH_LONG).show()
            return
        }
        val mic = micCheck.isChecked
        if (mic && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2)
            return
        }
        getSharedPreferences("cfg", MODE_PRIVATE).edit()
            .putString("ip", ip)
            .putBoolean("mic", mic)
            .apply()
        val i = Intent(this, AudioService::class.java)
            .putExtra(AudioService.EXTRA_IP, ip)
            .putExtra(AudioService.EXTRA_MIC, mic)
        startForegroundService(i)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                begin()
            } else {
                micCheck.isChecked = false
                Toast.makeText(this, "মাইকের অনুমতি দেওয়া হয়নি, শুধু স্পিকার চালু হবে", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun refresh() {
        val running = AudioService.isRunning
        val st = AudioService.status
        button.text = if (running) "বন্ধ করুন" else "শুরু করুন"
        (button.background as GradientDrawable).setColor(if (running) cStop else cAccent)
        statusView.text = st
        val color = when {
            !running -> cGrey
            st.contains("✅") -> cGreen
            st.startsWith("এরর") || st.contains("হয়নি") -> cStop
            else -> cAmber
        }
        dot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(poll)
    }

    override fun onPause() {
        handler.removeCallbacks(poll)
        super.onPause()
    }
}
