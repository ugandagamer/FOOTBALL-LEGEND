package com.joselegend.udl

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.method.ScrollingMovementMethod
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.badlogic.gdx.backends.android.AndroidApplication
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class AndroidLauncher : AndroidApplication() {

    private var showingError = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Catch crashes on render/GL threads
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val report = buildReport("Uncaught exception on thread: ${thread.name}", throwable)
            saveCrash(report)
            Handler(Looper.getMainLooper()).post {
                showErrorScreen(report)
            }
        }

        // Catch crashes during LibGDX startup
        try {
            applyCutoutAndImmersiveMode()

            val config = AndroidApplicationConfiguration().apply {
                useImmersiveMode = true
                useAccelerometer = false
                useCompass = false
                // Required for 3D MatchScreen (ModelBatch / depth sorting)
                depth = 24
                stencil = 8
            }
            initialize(UdlGame(), config)

            // Re-apply after initialize() in case LibGDX resets window flags
            applyCutoutAndImmersiveMode()
        } catch (t: Throwable) {
            val report = buildReport("Exception during LibGDX initialize()", t)
            saveCrash(report)
            showErrorScreen(report)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!showingError && hasFocus) {
            applyCutoutAndImmersiveMode()
        }
    }

    override fun onResume() {
        if (!showingError) {
            try {
                super.onResume()
                applyCutoutAndImmersiveMode()
            } catch (t: Throwable) {
                showErrorScreen(buildReport("Exception in onResume()", t))
            }
        }
    }

    override fun onPause() {
        if (!showingError) super.onPause()
    }

    override fun onDestroy() {
        if (!showingError) super.onDestroy()
    }

    private fun applyCutoutAndImmersiveMode() {
        try {
            val attrs = window.attributes
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            window.attributes = attrs

            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        } catch (e: Throwable) {
            Log.w("UDL_UI", "Failed applying cutout/immersive mode", e)
        }
    }

    private fun buildReport(header: String, t: Throwable): String {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        sw.appendLine("=== UDL CRASH REPORT ===")
        sw.appendLine("Where: $header")
        sw.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        sw.appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        sw.appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        sw.appendLine("Package: $packageName")
        sw.appendLine("------------------------")
        t.printStackTrace(pw)
        pw.flush()
        return sw.toString()
    }

    private fun saveCrash(report: String) {
        try {
            File(filesDir, "last_crash.txt").writeText(report)
            Log.e("UDL_CRASH", report)
        } catch (e: Throwable) {
            Log.e("UDL_CRASH", "Failed saving crash report", e)
        }
    }

    private fun showErrorScreen(report: String) {
        showingError = true
        runOnUiThread {
            try {
                val d = resources.displayMetrics.density

                val root = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundColor(Color.parseColor("#1A0000"))
                    setPadding(
                        (16 * d).toInt(),
                        (56 * d).toInt(),
                        (16 * d).toInt(),
                        (24 * d).toInt()
                    )
                }

                val title = TextView(this).apply {
                    text = "UDL CRASHED — COPY LOG BELOW"
                    setTextColor(Color.parseColor("#FF5555"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                    gravity = Gravity.CENTER
                }

                val copyBtn = Button(this).apply {
                    text = "COPY FULL ERROR LOG"
                    setOnClickListener {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("UDL crash log", report))
                        Toast.makeText(
                            this@AndroidLauncher,
                            "Copied! Paste it in the chat.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }

                val textView = TextView(this).apply {
                    text = report
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    typeface = Typeface.MONOSPACE
                    setTextIsSelectable(true)
                    movementMethod = ScrollingMovementMethod()
                }

                val scroll = ScrollView(this).apply {
                    addView(textView)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        0,
                        1f
                    )
                }

                root.addView(title)
                root.addView(copyBtn)
                root.addView(scroll)

                setContentView(root)
            } catch (e: Throwable) {
                Log.e("UDL_CRASH", "Could not build crash UI", e)
            }
        }
    }
}
