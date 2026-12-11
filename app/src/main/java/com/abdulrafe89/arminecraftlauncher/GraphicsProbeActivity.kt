package com.abdulrafe89.arminecraftlauncher

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.abdulrafe89.launcher.renderer.GraphicsProbeView

/** Diagnostic GPU surface. Minecraft game rendering is gated separately on its LWJGL bridge. */
class GraphicsProbeActivity : Activity() {
    private lateinit var gpuInfo: TextView
    private lateinit var probe: GraphicsProbeView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 14, 10)
        window.navigationBarColor = Color.rgb(8, 14, 10)
        probe = GraphicsProbeView(this)
        probe.listener = GraphicsProbeView.Listener { capabilities ->
            gpuInfo.text = buildString {
                appendLine(capabilities.summary)
                appendLine("Vendor: ${capabilities.vendor}")
                appendLine("GLES 3: ${if (capabilities.supportsGles3) "available" else "not reported"}")
                append("Extensions: ${capabilities.extensions.size}")
            }
        }
        val overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(0xEE101A16.toInt())
            addView(TextView(this@GraphicsProbeActivity).apply {
                text = "GPU / EGL CHECK"
                textSize = 11f
                setTextColor(0xFF70E08B.toInt())
            })
            gpuInfo = TextView(this@GraphicsProbeActivity).apply {
                text = "Creating an Android GLES context…"
                textSize = 13f
                setTextColor(Color.WHITE)
                setPadding(0, dp(8), 0, 0)
            }
            addView(gpuInfo)
            addView(TextView(this@GraphicsProbeActivity).apply {
                text = "This verifies the device graphics surface only. It is not Minecraft gameplay; Minecraft's LWJGL/GLFW Android bridge is still a separate requirement."
                textSize = 12f
                setTextColor(0xFF9DB1A2.toInt())
                setPadding(0, dp(8), 0, 0)
            })
            addView(TextView(this@GraphicsProbeActivity).apply {
                text = "Close"
                gravity = Gravity.CENTER
                setTextColor(0xFF08100A.toInt())
                setPadding(dp(16), dp(10), dp(16), dp(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xFF70E08B.toInt()); cornerRadius = dp(12).toFloat()
                }
                setOnClickListener { finish() }
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12) })
        }
        setContentView(FrameLayout(this).apply {
            addView(probe, FrameLayout.LayoutParams(-1, -1))
            addView(overlay, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        })
    }

    override fun onResume() { super.onResume(); probe.onResume(); probe.requestProbe() }
    override fun onPause() { probe.onPause(); super.onPause() }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
