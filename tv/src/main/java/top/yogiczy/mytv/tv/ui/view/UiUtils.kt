package top.yogiczy.mytv.tv.ui.view

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import top.yogiczy.mytv.tv.ui.utils.Configs

fun Context.dp(value: Int): Int {
    val ratio = Configs.uiDensityScaleRatio.takeIf { it > 0f } ?: 1f
    return (value * resources.displayMetrics.density * ratio).toInt()
}

fun Context.tvText(
    text: String,
    sizeSp: Float = 16f,
    color: Int = Color.WHITE,
): TextView = TextView(this).apply {
    this.text = text
    textSize = sizeSp * (Configs.uiFontScaleRatio.takeIf { it > 0f } ?: 1f)
    setTextColor(color)
    gravity = android.view.Gravity.CENTER_VERTICAL
    setPadding(dp(12), dp(8), dp(12), dp(8))
}

fun Context.tvButton(
    text: String,
    onClick: () -> Unit,
): TextView = tvText(text, 16f).apply {
    isFocusable = true
    isFocusableInTouchMode = true
    background = focusableBackground(false)
    setOnFocusChangeListener { _, hasFocus -> background = focusableBackground(hasFocus) }
    setOnClickListener { onClick() }
}

fun focusableBackground(focused: Boolean): GradientDrawable = GradientDrawable().apply {
    cornerRadius = 8f
    setColor(if (focused) Color.parseColor("#A8C8FF") else Color.parseColor("#33FFFFFF"))
}

fun Context.horizontal(children: List<View>, spacing: Int = 8): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        children.forEach {
            addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(spacing)
            })
        }
    }

fun Activity.applyFullscreen() {
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
    } else {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
            )
    }
}

fun Context.toast(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
