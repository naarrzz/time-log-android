package com.narzalcaide.timelog

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat

/** The page's "Sure ka?" and other messages, looking like the iPhone's: glass (solid where Android can't blur), round buttons. */
internal object Ask {
    fun show(on: Activity, message: String, page: Int, english: Boolean, cancel: Boolean, answer: (Boolean) -> Unit) {
        val dark = ColorUtils.calculateLuminance(page) <= .5
        val ink = if (dark) 0xFFF7F5EB.toInt() else 0xFF16201D.toInt()
        val dialog = Dialog(on, R.style.Theme_TimeLog_Ask)
        dialog.setContentView(R.layout.dialog_ask)
        dialog.findViewById<TextView>(R.id.ask_text).run { text = message; setTextColor(ink) }
        var said = false
        fun say(yes: Boolean) { if (!said) { said = true; answer(yes); dialog.dismiss() } }
        dialog.findViewById<TextView>(R.id.ask_yes).run {
            setText(if (!cancel || english) R.string.ok else R.string.sure)
            look(this, ink); setOnClickListener { say(true) }
        }
        dialog.findViewById<TextView>(R.id.ask_no).run {
            setText(if (english) R.string.cancel else R.string.wag_na)
            look(this, ink); setOnClickListener { say(false) }
            visibility = if (cancel) View.VISIBLE else View.GONE
        }
        dialog.setOnDismissListener { say(false) }   // Back, or a tap beside it
        val d = on.resources.displayMetrics.density
        dialog.window?.run {
            val wide = minOf((320 * d).toInt(), on.resources.displayMetrics.widthPixels - (48 * d).toInt())
            setLayout(wide, ViewGroup.LayoutParams.WRAP_CONTENT)
            val blurs = Build.VERSION.SDK_INT >= 31 && on.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled
            setBackgroundDrawable(GradientDrawable().apply {
                cornerRadius = 34 * d
                setColor(ColorUtils.setAlphaComponent(if (dark) 0xFF2A3431.toInt() else Color.WHITE, if (blurs) 0x99 else 0xF7))
                setStroke((d / 2).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(Color.WHITE, if (dark) 0x33 else 0xCC))
            })
            if (blurs) setBackgroundBlurRadius((24 * d).toInt())
            WindowCompat.getInsetsController(this, decorView).isAppearanceLightStatusBars = !dark
        }
        dialog.show()
    }

    private fun look(button: TextView, ink: Int) {
        button.weight(500)
        button.setTextColor(ink)
        button.backgroundTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(0xFF7C877C.toInt(), 0x33))
    }
}
