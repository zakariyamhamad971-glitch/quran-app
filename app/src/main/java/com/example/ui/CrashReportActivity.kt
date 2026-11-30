package com.example.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import com.example.MainActivity
import com.example.R
import com.example.StartupStabilityManager

class CrashReportActivity : Activity() {

  companion object {
    const val EXTRA_STACK_TRACE = "extra_stack_trace"
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContentView(R.layout.activity_crash)

    val stackTraceTv = findViewById<TextView>(R.id.crashStackTraceText)
    val copyBtn = findViewById<Button>(R.id.copyCrashButton)
    val shareBtn = findViewById<Button>(R.id.shareCrashButton)
    val restartBtn = findViewById<Button>(R.id.restartAppButton)

    val traceFromIntent = intent.getStringExtra(EXTRA_STACK_TRACE)
    val trace = if (!traceFromIntent.isNullOrBlank()) {
      traceFromIntent
    } else {
      StartupStabilityManager.readLastCrashReport(this)
    }

    val displayText = trace?.takeIf { it.isNotBlank() } ?: "لا توجد تفاصيل متاحة للخطأ."
    stackTraceTv.text = displayText

    copyBtn.setOnClickListener {
      runCatching {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Crash Report", displayText)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(this, "تم نسخ تقرير الخطأ", Toast.LENGTH_SHORT).show()
      }
    }

    shareBtn.setOnClickListener {
      runCatching {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_SUBJECT, "تقرير خطأ - قبسات")
          putExtra(Intent.EXTRA_TEXT, displayText)
        }
        startActivity(Intent.createChooser(sendIntent, "مشاركة تقرير الخطأ"))
      }
    }

    restartBtn.setOnClickListener {
      runCatching {
        val restartIntent = Intent(this, MainActivity::class.java).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(restartIntent)
        finish()
      }
    }
  }
}
