package com.narzalcaide.timelog

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils

/** One version's changes, from changes.json. */
data class Release(val version: String, val notes: List<String>)

/** The update popup: Punla's, in Time Log's colors and the look picked in Settings (not the phone's). */
internal class UpdateDialog(private val activity: Activity, page: Int, private val english: Boolean) {
    private val light = ColorUtils.calculateLuminance(page) > .5
    private val dim = !light && ColorUtils.calculateLuminance(page) > .012   // Dim's own background, not the dark one's
    private val card = if (light) Color.WHITE else if (dim) 0xFF2A3431.toInt() else 0xFF1A2220.toInt()
    private val ink = if (light) 0xFF16201D.toInt() else 0xFFF7F5EB.toInt()
    private val soft = if (light) 0xFF55605A.toInt() else 0xFFB3BDB7.toInt()
    private val fill = ColorUtils.compositeColors(if (light) 0x21606C58 else 0x24BECDC3, card)
    private val button = if (light) 0xFF16201D.toInt() else 0xFFF7F5EB.toInt()
    private val onButton = if (light) 0xFFF7F5EB.toInt() else 0xFF16201D.toInt()
    private val inter = activity.resources.getFont(R.font.inter)

    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()
    private fun say(en: String, fil: String) = if (english) en else fil

    private fun label(s: String, size: Float, color: Int, weight: Int = 400, top: Int = 0) = TextView(activity).apply {
        text = s
        textSize = size
        setTextColor(color)
        typeface = inter
        weight(weight)
        setLineSpacing(0f, 1.1f)
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) }
    }

    private fun button(s: String, back: Int, front: Int, onTap: () -> Unit) = label(s, 16f, front, 600).apply {
        val shape = GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(back) }
        background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(front, 50)), shape, null)
        gravity = Gravity.CENTER
        minHeight = dp(48)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        isFocusable = true
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
            }
        }
        setOnClickListener { onTap() }
    }

    private fun list(releases: List<Release>) = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPaddingRelative(0, 0, dp(12), 0)   // room for the scroll bar
        releases.forEachIndexed { i, r ->
            if (releases.size > 1) addView(label(r.version, 13f, soft, 600, top = if (i == 0) 0 else 14))
            r.notes.forEachIndexed { j, note ->
                addView(LinearLayout(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(if (j == 0 && releases.size == 1) 0 else 5) }
                    addView(label("•", 16f, soft).apply { layoutParams = LinearLayout.LayoutParams(dp(16), WRAP_CONTENT); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO })
                    addView(label(note, 16f, ink).apply { layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f) })
                })
            }
        }
    }

    fun show(latest: String, installed: String, releases: List<Release>, onUpdate: () -> Unit, onLater: () -> Unit): Dialog {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { cornerRadius = dp(28).toFloat(); setColor(card) }
            setPadding(dp(22), dp(22), dp(22), dp(18))
        }
        box.addView(label(say("Update Time Log", "I-update ang Time Log"), 21f, ink, 700).apply { if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true })
        box.addView(label(say("Version $latest is out. You have $installed.", "Version $latest na. $installed ang sa'yo."), 15f, soft, top = 4))
        if (releases.isNotEmpty()) box.addView(CappedScroll(activity, activity.resources.displayMetrics.heightPixels * 2 / 5).apply {
            isVerticalFadingEdgeEnabled = true   // a faded edge shows there is more to scroll
            setFadingEdgeLength(dp(28))
            isScrollbarFadingEnabled = false
            addView(list(releases))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(16) }
        })
        box.addView(label(say("Tap Update, then Install. Your logs stay.", "I-tap ang Update, tapos Install. Maiiwan ang logs mo."), 13f, soft, top = 16))
        box.addView(LinearLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(16) }
            addView(button(say("Later", "Mamaya"), fill, ink) { dialog.dismiss(); onLater() }.apply { layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(10) } })
            addView(button("Update", button, onButton) { dialog.dismiss(); onUpdate() }.apply { layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f) })
        })
        // The whole popup scrolls too, for very large text or a phone on its side.
        dialog.setContentView(ScrollView(activity).apply { isVerticalScrollBarEnabled = false; addView(box) })
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(minOf(activity.resources.displayMetrics.widthPixels - dp(40), dp(440)), WRAP_CONTENT)
        }
        dialog.show()
        return dialog
    }

    /** As tall as its text, up to [cap]; it can be scrolled inside the popup's own scroll. */
    private class CappedScroll(context: Context, private val cap: Int) : ScrollView(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST))

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            if (canScrollVertically(1) || canScrollVertically(-1)) parent?.requestDisallowInterceptTouchEvent(true)
            return super.onInterceptTouchEvent(ev)
        }
    }
}
