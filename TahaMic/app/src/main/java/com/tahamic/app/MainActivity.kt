package com.tahamic.app

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var ipField: EditText
    private lateinit var statusText: TextView
    private lateinit var discoverButton: Button
    private lateinit var connectButton: Button
    private lateinit var stopButton: Button
    private var waitingForPermission = false
    private var waitingForUsbPermission = false

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val message = intent?.getStringExtra(AudioCaptureService.EXTRA_STATUS) ?: return
            runOnUiThread { setStatus(message) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(AudioCaptureService.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(statusReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(statusReceiver, filter)
        }
    }

    override fun onStop() {
        try { unregisterReceiver(statusReceiver) } catch (_: Exception) { }
        super.onStop()
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.rgb(16, 24, 32)) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(28), dp(24), dp(30))
        }
        scroll.addView(root, ViewGroup.LayoutParams(-1, -2))

        val logo = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        root.addView(logo, LinearLayout.LayoutParams(dp(112), dp(112)).apply { bottomMargin = dp(12) })

        root.addView(text("TahaMic", 30, Color.WHITE, true).apply { gravity = Gravity.CENTER })
        root.addView(text("میکروفون بی‌سیم گوشی برای کامپیوتر", 14, Color.rgb(170, 184, 198)).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(26))
        })

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = rounded(Color.rgb(29, 42, 56), 20)
        }
        root.addView(card, LinearLayout.LayoutParams(-1, -2))
        card.addView(text("اتصال به کامپیوتر", 18, Color.WHITE, true))
        card.addView(text("می‌توانی از Wi-Fi/هات‌اسپات یا کابل USB با USB Debugging استفاده کنی.", 13, Color.rgb(174, 190, 205)).apply {
            setPadding(0, dp(7), 0, dp(15))
        })

        ipField = EditText(this).apply {
            hint = "IP کامپیوتر (اختیاری)"
            setSingleLine(true)
            textSize = 16f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(143, 157, 172))
            setPadding(dp(14), 0, dp(14), 0)
            background = rounded(Color.rgb(16, 24, 32), 12)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        card.addView(ipField, LinearLayout.LayoutParams(-1, dp(54)).apply { bottomMargin = dp(12) })

        discoverButton = button("پیدا کردن خودکار کامپیوتر", Color.rgb(48, 73, 96), Color.WHITE)
        card.addView(discoverButton, fullWidth(dp(52)))
        discoverButton.setOnClickListener { discoverPc() }

        connectButton = button("اتصال از طریق شبکه و شروع میکروفون", Color.rgb(37, 112, 190), Color.WHITE)
        card.addView(connectButton, fullWidth(dp(54)).apply { topMargin = dp(12) })
        connectButton.setOnClickListener { requestMicAndStart() }

        val usbButton = button("اتصال از طریق USB Debugging", Color.rgb(34, 128, 104), Color.WHITE)
        card.addView(usbButton, fullWidth(dp(54)).apply { topMargin = dp(10) })
        usbButton.setOnClickListener { requestUsbMicAndStart() }

        stopButton = button("توقف میکروفون", Color.rgb(83, 47, 54), Color.rgb(255, 220, 220))
        card.addView(stopButton, fullWidth(dp(50)).apply { topMargin = dp(10) })
        stopButton.setOnClickListener { stopStreaming() }

        statusText = text("وضعیت: آمادهٔ اتصال", 14, Color.rgb(141, 216, 173), true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(20), dp(8), dp(5))
        }
        root.addView(statusText, LinearLayout.LayoutParams(-1, -2))
        root.addView(text("کیفیت صدا: PCM · 48 kHz · 16-bit · Mono", 12, Color.rgb(136, 151, 166)).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(12))
        })
        root.addView(text("ارتباط محلی و بدون رمز است. فقط به هات‌اسپات خودت وصل باش.", 12, Color.rgb(136, 151, 166)).apply {
            gravity = Gravity.CENTER
        })

        setContentView(scroll)
    }

    private fun discoverPc() {
        discoverButton.isEnabled = false
        setStatus("در حال جست‌وجوی کامپیوتر در هات‌اسپات…")
        Thread {
            val ip = ServerDiscovery.discover()
            runOnUiThread {
                discoverButton.isEnabled = true
                if (ip != null) {
                    ipField.setText(ip)
                    setStatus("کامپیوتر پیدا شد: $ip")
                } else {
                    setStatus("کامپیوتری پیدا نشد؛ IP را دستی وارد کن.")
                    Toast.makeText(this, "برنامهٔ ویندوز را اجرا کن و اجازهٔ فایروال را بده.", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun requestUsbMicAndStart() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            waitingForPermission = true
            waitingForUsbPermission = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }
        waitingForUsbPermission = false
        startStreaming("127.0.0.1")
    }

    private fun requestMicAndStart() {
        val host = ipField.text.toString().trim()
        if (host.isBlank()) {
            Toast.makeText(this, "اول کامپیوتر را پیدا کن یا IP آن را وارد کن.", Toast.LENGTH_LONG).show()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            waitingForPermission = true
            waitingForUsbPermission = false
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }
        waitingForUsbPermission = false
        startStreaming(host)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC && waitingForPermission) {
            waitingForPermission = false
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (waitingForUsbPermission) requestUsbMicAndStart() else requestMicAndStart()
            } else {
                setStatus("مجوز میکروفون داده نشد.")
            }
        }
    }

    private fun startStreaming(host: String) {
        val intent = Intent(this, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_START
            putExtra(AudioCaptureService.EXTRA_HOST, host)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        setStatus("در حال اتصال به $host …")
    }

    private fun stopStreaming() {
        startService(Intent(this, AudioCaptureService::class.java).setAction(AudioCaptureService.ACTION_STOP))
        setStatus("درخواست توقف ارسال صدا…")
    }

    private fun setStatus(message: String) {
        statusText.text = "وضعیت: $message"
    }

    private fun text(value: String, size: Int, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun button(label: String, backgroundColor: Int, foregroundColor: Int) = Button(this).apply {
        text = label
        textSize = 14f
        isAllCaps = false
        setTextColor(foregroundColor)
        background = rounded(backgroundColor, 14)
        stateListAnimator = null
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun fullWidth(height: Int) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object { private const val REQUEST_MIC = 2001 }
}
