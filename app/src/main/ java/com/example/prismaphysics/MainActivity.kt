package com.example.prismaphysics

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class MainActivity : AppCompatActivity() {

    // Flip to false to test plain TextView (no XML inflation)
    private val testXmlLayout = true

    override fun onCreate(savedInstanceState: Bundle?) {
        installCrashCatcher()
        super.onCreate(savedInstanceState)

        if (showSavedCrashIfAny()) {
            return
        }

        try {
            if (testXmlLayout) {
                setContentView(R.layout.activity_main)
                val tv = TextView(this).apply {
                    text = "XML INFLATED OK"
                    textSize = 20f
                    setTextColor(0xFFFFFFFF.toInt())
                    setBackgroundColor(0xAA000000.toInt())
                    setPadding(32, 140, 32, 32)
                }
                addContentView(
                    tv,
                    android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            } else {
                setContentView(
                    TextView(this).apply {
                        text = "UI OK (NO XML)"
                        textSize = 24f
                        setTextColor(0xFFFFFFFF.toInt())
                        setBackgroundColor(0xFF121212.toInt())
                        setPadding(32, 140, 32, 32)
                    }
                )
            }
        } catch (e: Throwable) {
            saveCrash(e)
            showCrashDialog("onCreate / setContentView failed", Log.getStackTraceString(e), deleteAfter = false)
        }
    }

    private fun installCrashCatcher() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            saveCrash(throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun saveCrash(throwable: Throwable) {
        val trace = Log.getStackTraceString(throwable)
        runCatching { File(filesDir, "last_crash.txt").writeText(trace) }
        runCatching { getExternalFilesDir(null)?.let { File(it, "crash.txt").writeText(trace) } }
    }

    private fun showSavedCrashIfAny(): Boolean {
        val file = File(filesDir, "last_crash.txt")
        if (!file.exists()) return false
        val trace = file.readText()
        showCrashDialog("Caught Previous Crash", trace, deleteAfter = true)
        return true
    }

    private fun showCrashDialog(title: String, trace: String, deleteAfter: Boolean) {
        if (deleteAfter) {
            runCatching { File(filesDir, "last_crash.txt").delete() }
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(trace.take(3500))
            .setPositiveButton("Copy") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("CrashLog", trace))
            }
            .setNegativeButton("Close", null)
            .show()
    }
}
