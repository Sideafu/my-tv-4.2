package top.yogiczy.mytv.tv.ui.view

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import top.yogiczy.mytv.tv.ui.utils.Configs

/**
 * 频道号输入显示（右上角）
 *
 * - 初始隐藏
 * - 通过 [show] 显示并自动隐藏
 * - 不获取焦点、不拦截触摸
 */
class ChannelNumberView(context: Context) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { hide() }

    private val numberText = context.tvText("", 40f).apply {
        gravity = Gravity.CENTER_VERTICAL or Gravity.END
        setPadding(context.dp(20), context.dp(8), context.dp(20), context.dp(8))
        background = GradientDrawable().apply {
            cornerRadius = context.dp(8).toFloat()
            setColor(Color.argb(160, 0, 0, 0))
        }
        visibility = View.GONE
    }

    init {
        visibility = View.GONE
        isFocusable = false
        isClickable = false
        setBackgroundColor(Color.TRANSPARENT)
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        addView(
            numberText,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END,
            ).apply {
                topMargin = context.dp(16)
                rightMargin = context.dp(24)
            },
        )
    }

    /**
     * 显示频道号文本。
     *
     * @param text 要显示的文本（为空时隐藏）
     * @param autoHideDelay 自动隐藏延时，默认使用界面的自动关闭延时
     */
    fun show(text: String, autoHideDelay: Long = Configs.uiScreenAutoCloseDelay) {
        if (text.isBlank()) {
            hide()
            return
        }

        numberText.text = text
        numberText.visibility = View.VISIBLE
        visibility = View.VISIBLE

        handler.removeCallbacks(hideRunnable)
        if (autoHideDelay > 0L) {
            handler.postDelayed(hideRunnable, autoHideDelay)
        }
    }

    /**
     * 根据文本内容更新显示：为空时隐藏，否则显示。
     */
    fun update(text: String) {
        if (text.isBlank()) hide() else show(text)
    }

    fun hide() {
        handler.removeCallbacks(hideRunnable)
        numberText.visibility = View.GONE
        visibility = View.GONE
    }

    fun isShowing(): Boolean = visibility == View.VISIBLE

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(hideRunnable)
        super.onDetachedFromWindow()
    }
}
