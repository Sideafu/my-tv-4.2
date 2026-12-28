package top.yogiczy.mytv.tv.ui.view

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * 遥控器操作说明（全屏）
 *
 * - 初始隐藏
 * - 通过 [show] / [hide] 控制显示
 * - 列表展示按键及短按/长按/双击操作
 * - 返回键关闭
 */
class GuideView(
    context: Context,
    private val onClose: (() -> Unit)? = null,
) : FrameLayout(context) {
    data class GuideItem(
        val label: String,
        val onTap: String? = null,
        val onLongPress: String? = null,
        val onDoubleTap: String? = null,
    )

    private val scrollView: ScrollView
    private val itemsContainer: LinearLayout

    init {
        visibility = View.GONE
        isFocusable = true
        isFocusableInTouchMode = true
        setBackgroundColor(Color.parseColor("#1A1C1E"))
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )

        val rootLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(80), context.dp(40), context.dp(80), context.dp(40))
        }

        val titleText = context.tvText("操作说明", 28f).apply {
            setPadding(0, 0, 0, context.dp(4))
        }
        val hintText = context.tvText("按返回键关闭", 14f, Color.argb(160, 255, 255, 255)).apply {
            setPadding(0, 0, 0, context.dp(16))
        }

        scrollView = ScrollView(context).apply {
            isFocusable = false
            isVerticalScrollBarEnabled = true
        }
        itemsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollView.addView(
            itemsContainer,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        rootLayout.addView(
            titleText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        rootLayout.addView(
            hintText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        rootLayout.addView(
            scrollView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ),
        )

        addView(
            rootLayout,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        setItems(DEFAULT_ITEMS)
    }

    /**
     * 设置要展示的按键说明列表。
     */
    fun setItems(items: List<GuideItem>) {
        itemsContainer.removeAllViews()
        items.forEachIndexed { index, item ->
            itemsContainer.addView(
                buildItemView(item),
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (index > 0) topMargin = context.dp(12)
                },
            )
        }
    }

    fun show() {
        visibility = View.VISIBLE
        scrollView.scrollTo(0, 0)
        requestFocus()
    }

    fun hide() {
        visibility = View.GONE
    }

    fun isShowing(): Boolean = visibility == View.VISIBLE

    private fun buildItemView(item: GuideItem): View {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(16), context.dp(12), context.dp(16), context.dp(12))
            background = GradientDrawable().apply {
                cornerRadius = context.dp(8).toFloat()
                setColor(Color.parseColor("#22FFFFFF"))
            }
        }

        container.addView(
            context.tvText(item.label, 20f).apply { setPadding(0, 0, 0, 0) },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        fun addAction(prefix: String, value: String?) {
            if (value.isNullOrBlank()) return
            container.addView(
                context.tvText("$prefix$value", 14f, Color.argb(190, 255, 255, 255)).apply {
                    setPadding(0, context.dp(2), 0, 0)
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        addAction("短按：", item.onTap)
        addAction("长按：", item.onLongPress)
        addAction("双击：", item.onDoubleTap)

        return container
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (visibility != View.VISIBLE) return super.dispatchKeyEvent(event)

        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val callback = onClose
                if (callback != null) callback() else hide()
            }
            return true
        }

        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    scrollView.scrollBy(0, context.dp(80))
                    return true
                }

                KeyEvent.KEYCODE_DPAD_UP -> {
                    scrollView.scrollBy(0, -context.dp(80))
                    return true
                }

                KeyEvent.KEYCODE_PAGE_DOWN -> {
                    scrollView.scrollBy(0, context.dp(240))
                    return true
                }

                KeyEvent.KEYCODE_PAGE_UP -> {
                    scrollView.scrollBy(0, -context.dp(240))
                    return true
                }
            }
        }

        return super.dispatchKeyEvent(event)
    }

    companion object {
        val DEFAULT_ITEMS: List<GuideItem> = listOf(
            GuideItem(
                label = "确认键",
                onTap = "打开选台界面；选择频道",
                onLongPress = "打开设置界面；收藏/取消收藏频道",
            ),
            GuideItem(label = "设置键", onTap = "打开设置界面"),
            GuideItem(label = "方向键上", onTap = "上一个频道"),
            GuideItem(label = "方向键下", onTap = "下一个频道", onLongPress = "打开播放控制"),
            GuideItem(label = "方向键左", onTap = "上一个线路", onLongPress = "打开节目单"),
            GuideItem(label = "方向键右", onTap = "下一个线路", onLongPress = "打开多线路"),
            GuideItem(label = "返回键", onTap = "返回", onDoubleTap = "退出应用"),
        )
    }
}
