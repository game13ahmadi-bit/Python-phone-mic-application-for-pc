package com.tahamic.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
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
import android.provider.Settings
import android.view.Gravity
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
    private var waitingForPermission = false
    private var waitingForUsbPermission = false
    private var pendingBluetoothAddress: String? = null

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
        card.addView(text("از Wi-Fi/هات‌اسپات، کابل USB یا بلوتوث کلاسیک استفاده کن.", 13, Color.rgb(174, 190, 205)).apply {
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

        val networkButton = button("اتصال از طریق شبکه و شروع میکروفون", Color.rgb(37, 112, 190), Color.WHITE)
        card.addView(networkButton, fullWidth(dp(54)).apply { topMargin = dp(12) })
        networkButton.setOnClickListener { requestMicAndStart() }

        val usbButton = button("اتصال از طریق USB Debugging", Color.rgb(34, 128, 104), Color.WHITE)
        card.addView(usbButton, fullWidth(dp(54)).apply { topMargin = dp(10) })
        usbButton.setOnClickListener { requestUsbMicAndStart() }

        val bluetoothButton = button("اتصال از طریق بلوتوث", Color.rgb(76, 91, 166), Color.WHITE)
        card.addView(bluetoothButton, fullWidth(dp(54)).apply { topMargin = dp(10) })
        bluetoothButton.setOnClickListener { requestBluetoothMic() }

        val stopButton = button("توقف میکروفون", Color.rgb(83, 47, 54), Color.rgb(255, 220, 220))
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
        root.addView(text("برای بلوتوث، ابتدا گوشی و کامپیوتر را از تنظیمات سیستم Pair کن.", 12, Color.rgb(136, 151, 166)).apply {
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
        pendingBluetoothAddress = null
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
        pendingBluetoothAddress = null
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

    private fun requestBluetoothMic() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQUEST_BLUETOOTH)
            return
        }
        showPairedBluetoothDevices()
    }

    @Suppress("DEPRECATION")
    private fun showPairedBluetoothDevices() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) {
            Toast.makeText(this, "این گوشی از بلوتوث پشتیبانی نمی‌کند.", Toast.LENGTH_LONG).show()
            return
        }

        val isEnabled = try { adapter.isEnabled } catch (_: SecurityException) { false }
        if (!isEnabled) {
            showBluetoothSettingsDialog("بلوتوث گوشی خاموش است. ابتدا آن را روشن کن.")
            return
        }

        val devices = try {
            adapter.bondedDevices.toList().sortedBy { it.name ?: it.address }
        } catch (_: SecurityException) {
            emptyList()
        }

        if (devices.isEmpty()) {
            showBluetoothSettingsDialog("کامپیوتر هنوز با گوشی Pair نشده است. ابتدا از تنظیمات بلوتوث ویندوز و گوشی، دو دستگاه را Pair کن.")
            return
        }

        val labels = devices.map { device ->
            "${device.name ?: "دستگاه بلوتوث"}  ·  ${device.address}"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("کامپیوتر Pair‌شده را انتخاب کن")
            .setItems(labels) { _, index ->
                startBluetoothMicForAddress(devices[index].address)
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    private fun showBluetoothSettingsDialog(message: String) {
        AlertDialog.Builder(this)
            .setMessage(message)
            .setPositiveButton("تنظیمات بلوتوث") { _, _ ->
                startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }
            .setNegativeButton("بعداً", null)
            .show()
    }

    private fun startBluetoothMicForAddress(address: String) {
        waitingForUsbPermission = false
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingBluetoothAddress = address
            waitingForPermission = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }
        startBluetoothStreaming(address)
    }

    private fun startStreaming(host: String) {
        val intent = Intent(this, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_START
            putExtra(AudioCaptureService.EXTRA_HOST, host)
            putExtra(AudioCaptureService.EXTRA_TRANSPORT, AudioCaptureService.TRANSPORT_TCP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        setStatus("در حال اتصال به $host …")
    }

    private fun startBluetoothStreaming(address: String) {
        val intent = Intent(this, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_START
            putExtra(AudioCaptureService.EXTRA_TRANSPORT, AudioCaptureService.TRANSPORT_BLUETOOTH)
            putExtra(AudioCaptureService.EXTRA_BLUETOOTH_ADDRESS, address)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        setStatus("در حال اتصال از طریق بلوتوث…")
    }

    private fun stopStreaming() {
        startService(Intent(this, AudioCaptureService::class.java).setAction(AudioCaptureService.ACTION_STOP))
        setStatus("درخواست توقف ارسال صدا…")
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == REQUEST_BLUETOOTH) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                showPairedBluetoothDevices()
            } else {
                setStatus("مجوز بلوتوث داده نشد.")
            }
            return
        }

        if (requestCode == REQUEST_MIC && waitingForPermission) {
            waitingForPermission = false
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                val bluetoothAddress = pendingBluetoothAddress
                if (bluetoothAddress != null) {
                    pendingBluetoothAddress = null
                    startBluetoothStreaming(bluetoothAddress)
                } else if (waitingForUsbPermission) {
                    requestUsbMicAndStart()
                } else {
                    requestMicAndStart()
                }
            } else {
                pendingBluetoothAddress = null
                setStatus("مجوز میکروفون داده نشد.")
            }
        }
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

    companion object {
        private const val REQUEST_MIC = 2001
        private const val REQUEST_BLUETOOTH = 2002
    }
}
