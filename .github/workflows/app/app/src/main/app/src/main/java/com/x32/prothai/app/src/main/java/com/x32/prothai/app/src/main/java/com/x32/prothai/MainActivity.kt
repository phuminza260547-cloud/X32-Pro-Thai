package com.x32.prothai

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var engine: X32Engine
    private val faderViews = arrayOfNulls<FaderMeterView>(32)
    private val muteButtons = arrayOfNulls<Button>(32)
    private var currentBusTarget = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        engine = X32Engine(
            onParameterUpdated = { addr, fVal, iVal, _ ->
                runOnUiThread { updateUiFromOsc(addr, fVal, iVal) }
            },
            onMeterUpdated = { levels ->
                runOnUiThread {
                    for (i in 0 until minOf(32, levels.size)) {
                        faderViews[i]?.meterLevel = levels[i]
                    }
                }
            }
        )

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121212"))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(12, 8, 12, 8)
            setBackgroundColor(Color.parseColor("#212121"))
        }

        val ipInput = EditText(this).apply {
            setText("192.168.1.100")
            setTextColor(Color.WHITE)
            hint = "IP มิกเซอร์ X32"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnConnect = Button(this).apply {
            text = "เชื่อมต่อ X32 จริง"
            setOnClickListener {
                engine.connect(ipInput.text.toString(), offline = false)
                Toast.makeText(context, "กำลังเชื่อมต่อ X32...", Toast.LENGTH_SHORT).show()
            }
        }

        val btnSof = Button(this).apply {
            text = "โหมด: Main LR"
            setOnClickListener {
                val options = arrayOf("Main LR (หลัก)") + Array(16) { "ส่งออก Bus ${it + 1}" }
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("เลือกเป้าหมายเฟดเดอร์ (Sends on Fader)")
                    .setItems(options) { _, which ->
                        currentBusTarget = which
                        text = if (which == 0) "โหมด: Main LR" else "โหมด: Bus $which"
                        refreshAllFaders()
                    }.show()
            }
        }

        topBar.addView(ipInput)
        topBar.addView(btnConnect)
        topBar.addView(btnSof)
        rootLayout.addView(topBar)

        val scrollView = HorizontalScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val stripContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(6, 6, 6, 6)
        }

        for (i in 0 until 32) {
            val chNum = i + 1
            val chStr = String.format("%02d", chNum)

            val strip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(4, 4, 4, 4)
                layoutParams = LinearLayout.LayoutParams(155, ViewGroup.LayoutParams.MATCH_PARENT)
            }

            val btnEq = Button(this).apply {
                text = "EQ $chNum"
                textSize = 11f
                setOnClickListener { showEqDialog(chNum) }
            }

            val btnMute = Button(this).apply {
                text = "เปิดเสียง"
                textSize = 10f
                setBackgroundColor(Color.parseColor("#2E7D32"))
                setTextColor(Color.WHITE)
                setOnClickListener {
                    val addr = "/ch/$chStr/mix/on"
                    val cur = (engine.stateMap[addr] as? Int) ?: 1
                    engine.setInt(addr, if (cur == 1) 0 else 1)
                }
            }
            muteButtons[i] = btnMute

            val fader = FaderMeterView(this).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                onFaderChanged = { newVal ->
                    val addr = if (currentBusTarget == 0) "/ch/$chStr/mix/fader"
                    else "/ch/$chStr/mix/${String.format("%02d", currentBusTarget)}/level"
                    engine.setFloat(addr, newVal)
                }
            }
            faderViews[i] = fader

            val label = TextView(this).apply {
                text = "CH $chStr"
                setTextColor(Color.LTGRAY)
                gravity = Gravity.CENTER
            }

            strip.addView(btnEq)
            strip.addView(btnMute)
            strip.addView(fader)
            strip.addView(label)
            stripContainer.addView(strip)
        }

        scrollView.addView(stripContainer)
        rootLayout.addView(scrollView)
        setContentView(rootLayout)

        engine.connect("", offline = true)
    }

    private fun showEqDialog(chNum: Int) {
        val chStr = String.format("%02d", chNum)
        val eqView = EqGraphView(this).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 450)
            for (b in 0..3) {
                val bandNum = b + 1
                bandFreq[b] = (engine.stateMap["/ch/$chStr/eq/$bandNum/f"] as? Float) ?: 0.5f
                bandGain[b] = (engine.stateMap["/ch/$chStr/eq/$bandNum/g"] as? Float) ?: 0.5f
            }
            onBandChanged = { bIdx, freq, gain ->
                val bandNum = bIdx + 1
                engine.setFloat("/ch/$chStr/eq/$bandNum/f", freq)
                engine.setFloat("/ch/$chStr/eq/$bandNum/g", gain)
            }
        }

        AlertDialog.Builder(this)
            .setTitle("ปรับ 4-Band EQ - แชนเนล $chNum")
            .setView(eqView)
            .setPositiveButton("ปิด", null)
            .show()
    }

    private fun refreshAllFaders() {
        for (i in 0 until 32) {
            val chStr = String.format("%02d", i + 1)
            val addr = if (currentBusTarget == 0) "/ch/$chStr/mix/fader"
            else "/ch/$chStr/mix/${String.format("%02d", currentBusTarget)}/level"
            faderViews[i]?.faderValue = (engine.stateMap[addr] as? Float) ?: 0f
        }
    }

    private fun updateUiFromOsc(addr: String, fVal: Float?, iVal: Int?) {
        if (!addr.startsWith("/ch/")) return
        val chNum = addr.substring(4, 6).toIntOrNull() ?: return
        val idx = chNum - 1
        if (idx !in 0..31) return

        if (addr.endsWith("/mix/on") && iVal != null) {
            val isOn = iVal == 1
            muteButtons[idx]?.text = if (isOn) "เปิดเสียง" else "ปิด (MUTE)"
            muteButtons[idx]?.setBackgroundColor(Color.parseColor(if (isOn) "#2E7D32" else "#C62828"))
        } else if (fVal != null) {
            val suffix = if (currentBusTarget == 0) "/mix/fader"
            else "/mix/${String.format("%02d", currentBusTarget)}/level"
            if (addr.endsWith(suffix)) faderViews[idx]?.faderValue = fVal
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        engine.stop()
    }
}
