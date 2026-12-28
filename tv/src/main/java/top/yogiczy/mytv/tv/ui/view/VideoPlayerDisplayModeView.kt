package top.yogiczy.mytv.tv.ui.view

import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import top.yogiczy.mytv.tv.ui.utils.Configs
import top.yogiczy.mytv.tv.ui.utils.VideoPlayerDisplayMode

/**
 * 显示模式选择浮层（View 实现，minSdk19，无 AndroidX/Compose/Media3/JSON）。
 *
 * - 初始隐藏（GONE），[show] 显示并聚焦当前模式，[hide] 隐藏并取消自动关闭。
 * - 右侧面板列出 [VideoPlayerDisplayMode] 全部模式，上下键循环选择（首尾相接），
 *   确认键选中并回调 [onDisplayModeSelected]；选中后不自动关闭。
 * - 提供 [onApplyToGlobal] 时，列表末尾追加“应用到全局”项。
 * - 返回键、触摸、任意按键、焦点变化都会重置自动关闭计时（Configs.uiScreenAutoCloseDelay）。
 * - 本类不直接改配置或播放器，全部动作通过回调交给调用方。
 *
 * @param currentDisplayModeProvider 当前显示模式
 * @param onDisplayModeSelected 选中某个显示模式
 * @param onApplyToGlobal 点击“应用到全局”；为 null 时不显示该项
 * @param onClose 关闭请求（返回键、点击空白处、超时自动关闭）
 */
class VideoPlayerDisplayModeView(
    context: Context,
    private val currentDisplayModeProvider: () -> VideoPlayerDisplayMode = {
        Configs.videoPlayerDisplayMode
    },
    private val onDisplayModeSelected: (VideoPlayerDisplayMode) -> Unit = {},
    private val onApplyToGlobal: (() -> Unit)? = null,
    private val onClose: () -> Unit = {},
) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val modes = VideoPlayerDisplayMode.entries

    private var currentMode: VideoPlayerDisplayMode = currentDisplayModeProvider()
    private var selectedPosition: Int = 0

    private val headerText = context.tvText("显示模式", 18f)

    private val listView = ListView(context).apply {
        divider = null
        setSelector(android.R.color.transparent)
        isFocusable = true
        isFocusableInTouchMode = true
        clipToPadding = false
        setPadding(0, 0, 0, 0)
    }

    private val adapter = object : BaseAdapter() {
        override fun getCount(): Int = modes.size + if (onApplyToGlobal != null) 1 else 0

        override fun getItem(position: Int): Any? =
            if (position < modes.size) modes[position] else null

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView as? TextView ?: context.tvText("", 18f).apply {
                setPadding(context.dp(20), context.dp(12), context.dp(20), context.dp(12))
            }
            view.text = if (position < modes.size) {
                val mode = modes[position]
                val mark = if (mode == currentMode) "●" else "○"
                "$mark ${mode.label}"
            } else {
                "应用到全局"
            }
            view.background = focusableBackground(position == selectedPosition)
            return view
        }
    }

    private val autoClose = Runnable {
        hide()
        onClose()
    }

    init {
        visibility = View.GONE
        setBackgroundColor(Color.argb(128, 0, 0, 0))
        setOnClickListener {
            hide()
            onClose()
        }

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(235, 0, 0, 0))
            setPadding(context.dp(16), context.dp(20), context.dp(16), context.dp(20))
            isClickable = true
            setOnClickListener { }
        }
        panel.addView(headerText)
        panel.addView(
            listView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ),
        )
        addView(
            panel,
            FrameLayout.LayoutParams(
                context.dp(320),
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.END,
            ),
        )

        listView.adapter = adapter
        listView.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                selectedPosition = position
                adapter.notifyDataSetChanged()
                resetAutoClose()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        listView.setOnItemClickListener { _, _, position, _ ->
            resetAutoClose()
            if (position < modes.size) {
                val mode = modes[position]
                selectedPosition = position
                currentMode = mode
                onDisplayModeSelected(mode)
                adapter.notifyDataSetChanged()
            } else {
                onApplyToGlobal?.invoke()
            }
        }
        listView.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) resetAutoClose()
        }
    }

    /**
     * 显示选择浮层，选中并聚焦当前显示模式。
     */
    fun show() {
        currentMode = currentDisplayModeProvider()
        selectedPosition = modes.indexOf(currentMode).coerceAtLeast(0)
        adapter.notifyDataSetChanged()
        visibility = View.VISIBLE
        resetAutoClose()
        post {
            listView.requestFocus()
            listView.setSelection(selectedPosition)
        }
    }

    /**
     * 隐藏选择浮层并取消自动关闭。
     */
    fun hide() {
        visibility = View.GONE
        handler.removeCallbacks(autoClose)
    }

    /**
     * 重新读取当前显示模式并刷新列表（不改变显示状态）。
     */
    fun refresh() {
        currentMode = currentDisplayModeProvider()
        selectedPosition = modes.indexOf(currentMode).coerceAtLeast(0)
        adapter.notifyDataSetChanged()
    }

    private fun resetAutoClose() {
        handler.removeCallbacks(autoClose)
        val delay = Configs.uiScreenAutoCloseDelay
        if (delay <= 0L || delay == Long.MAX_VALUE) return
        handler.postDelayed(autoClose, delay)
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (event != null) {
            resetAutoClose()
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_BACK -> {
                        if (event.repeatCount == 0) {
                            hide()
                            onClose()
                        }
                        return true
                    }

                    KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        val count = adapter.count
                        if (count > 0) {
                            val current = selectedPosition.coerceIn(0, count - 1)
                            val next = if (event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                                (current + 1) % count
                            } else {
                                (current - 1 + count) % count
                            }
                            selectedPosition = next
                            adapter.notifyDataSetChanged()
                            listView.setSelection(next)
                            return true
                        }
                    }

                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_DPAD_RIGHT -> return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev?.actionMasked == MotionEvent.ACTION_DOWN) resetAutoClose()
        return super.dispatchTouchEvent(ev)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(autoClose)
    }
}
