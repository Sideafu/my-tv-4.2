package top.yogiczy.mytv.tv.ui.view

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import top.yogiczy.mytv.core.data.utils.Constants
import top.yogiczy.mytv.tv.ui.utils.Configs
import top.yogiczy.mytv.tv.ui.utils.Configs.UiTimeShowMode
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * 时间/日期显示（右上角）
 *
 * - 初始隐藏
 * - 根据 [Configs.uiTimeShowMode] 决定是否显示以及时间格式
 * - 由调用方每秒调用 [update] 驱动
 * - 不获取焦点、不拦截触摸
 */
class DateTimeView(context: Context) : FrameLayout(context) {
    private val dateText = context.tvText("", 14f, Color.argb(200, 255, 255, 255)).apply {
        gravity = Gravity.END
        setPadding(0, 0, 0, 0)
    }

    private val timeText = context.tvText("", 24f).apply {
        gravity = Gravity.END
        setPadding(0, 0, 0, 0)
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

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            addView(dateText, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(timeText, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        addView(
            column,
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
     * 根据当前时间刷新显示。
     */
    fun update(now: Long = System.currentTimeMillis()) {
        val mode = Configs.uiTimeShowMode
        val visible = when (mode) {
            UiTimeShowMode.HIDDEN -> false
            UiTimeShowMode.ALWAYS -> true
            UiTimeShowMode.EVERY_HOUR -> isInShowWindow(now, 60 * 60 * 1000L)
            UiTimeShowMode.HALF_HOUR -> isInShowWindow(now, 30 * 60 * 1000L)
        }

        if (!visible) {
            visibility = View.GONE
            return
        }

        dateText.text = SimpleDateFormat("MM/dd EEE", Locale.getDefault()).format(now)
        timeText.text = SimpleDateFormat(
            if (mode == UiTimeShowMode.ALWAYS) "HH:mm" else "HH:mm:ss",
            Locale.getDefault(),
        ).format(now)
        visibility = View.VISIBLE
    }

    private fun isInShowWindow(now: Long, period: Long): Boolean {
        val offset = now % period
        return offset <= Constants.UI_TIME_SCREEN_SHOW_DURATION + 1000L ||
            offset >= period - Constants.UI_TIME_SCREEN_SHOW_DURATION
    }
}
