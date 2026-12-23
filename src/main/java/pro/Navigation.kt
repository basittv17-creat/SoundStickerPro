package pro

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.soundsticker.studio.R.string as S

fun Studio.homeActionCard(title: String, subtitle: String, glyph: String, color: Int,
                          darkText: Boolean = false, action: () -> Unit) {
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        background = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(22).toFloat()
            setStroke(dp(1), if (darkText) 0x55a87900 else 0x337c4bd2)
        }
        setPadding(dp(18), dp(18), dp(18), dp(18))
        contentDescription = title + ". " + subtitle
    }
    val icon = TextView(this).apply {
        text = glyph
        textSize = 30f
        gravity = Gravity.CENTER
        setTextColor(if (darkText) 0xff3b2500.toInt() else android.graphics.Color.WHITE)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (darkText) 0x33ffffff else 0x30ffffff)
        }
    }
    card.addView(icon, LinearLayout.LayoutParams(dp(64), dp(64)))
    val words = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), 0, dp(4), 0)
    }
    words.addView(TextView(this).apply {
        text = title
        textSize = 19f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (darkText) 0xff281400.toInt() else android.graphics.Color.WHITE)
    })
    words.addView(TextView(this).apply {
        text = subtitle
        textSize = 13f
        setTextColor(if (darkText) 0xff543c16.toInt() else 0xfff4eaff.toInt())
        setPadding(0, dp(4), 0, 0)
    })
    card.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
    card.setOnClickListener { safe(action) }
    body.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
}

fun Studio.generateScreen() {
    clear("generate")
    label(s(S.generate_stickers), 25f)
    label(s(S.generate_desc), 14f)
    homeActionCard(s(S.picture_to_sticker), s(S.picture_desc), "▧", 0xff6500d8.toInt()) {
        pick(1, "image/*")
    }
    homeActionCard(s(S.video_to_stickers), s(S.video_desc), "▶", 0xffffbe2e.toInt(), true) {
        pick(5, "video/*")
    }
    button(S.home) { home() }
}
