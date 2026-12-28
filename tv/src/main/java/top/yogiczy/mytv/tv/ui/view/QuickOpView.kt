package top.yogiczy.mytv.tv.ui.view

import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.core.data.entities.epg.EpgList
import top.yogiczy.mytv.core.data.entities.epg.EpgList.Companion.recentProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme.Companion.remainingMinutes
import top.yogiczy.mytv.tv.ui.utils.Configs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 快捷操作浮层（View 实现，minSdk19，无 AndroidX/Compose/Media3/JSON）。
 *
 * - 初始隐藏（GONE），[show] 显示，[hide] 隐藏并取消自动关闭。
 * - 顶部显示当前直播源、频道号、日期时间；底部显示频道名、线路序号、当前/下一节目。
 * - 按钮顺序：节目单 / 多线路 / 播放控制 / 显示模式 / 清除缓存 / 更多设置。
 * - 所有按钮动作都通过构造回调交给调用方处理，本类不直接改配置或清缓存。
 * - 返回键、触摸、任意按键、焦点变化都会重置自动关闭计时（Configs.uiScreenAutoCloseDelay）。
 *
 * 回调均为可选（默认空实现），按需接线即可。
 *
 * @param onShowChannelUrl 点击“多线路”：打开 [ChannelUrlView]（多线路/URL 选择）
 * @param onClearCache 点击“清除缓存”
 * @param onShowDisplayMode 点击“显示模式”：打开显示模式/画面比例选择
 * @param onShowSettings 点击“更多设置”
 * @param onClose 关闭请求（返回键、点击空白处、超时自动关闭）
 * @param onShowEpg 点击“节目单”
 * @param onShowVideoPlayerController 点击“播放控制”
 */
class QuickOpView(
    context: Context,
    private val onShowChannelUrl: () -> Unit = {},
    private val onClearCache: () -> Unit = {},
    private val onShowDisplayMode: () -> Unit = {},
    private val onShowSettings: () -> Unit = {},
    private val onClose: () -> Unit = {},
    private val onShowEpg: () -> Unit = {},
    private val onShowVideoPlayerController: () -> Unit = {},
) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("MM-dd E", Locale.getDefault())

    private val sourceText = context.tvText("", 16f, Color.parseColor("#C4C6CF"))
    private val channelNoText = context.tvText("", 24f, Color.WHITE)
    private val timeText = context.tvText("", 16f, Color.WHITE)
    private val channelNameText = context.tvText("", 28f, Color.WHITE)
    private val lineText = context.tvText("", 14f, Color.parseColor("#C4C6CF"))
    private val programmeText = context.tvText("", 15f, Color.parseColor("#E6E6E6"))
    private val buttons = mutableListOf<TextView>()

    private var currentChannel: Channel = Channel()
    private var currentUrlIdx: Int = 0
    private var channelNumber: String = ""
    private var epgListData: EpgList = EpgList()

    private val autoClose = Runnable {
        hide()
        onClose()
    }

    init {
        visibility = GONE
        setBackgroundColor(Color.argb(128, 0, 0, 0))
        isFocusable = true
        isFocusableInTouchMode = true
        setOnClickListener {
            hide()
            onClose()
        }

        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(24), context.dp(16), context.dp(24), context.dp(16))
            addView(
                sourceText,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(channelNoText)
            addView(timeText)
        }

        val buttonRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val buttonScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(
                buttonRow,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        listOf(
            "节目单" to onShowEpg,
            "多线路" to onShowChannelUrl,
            "播放控制" to onShowVideoPlayerController,
            "显示模式" to onShowDisplayMode,
            "清除缓存" to onClearCache,
            "更多设置" to onShowSettings,
        ).forEach { (label, action) ->
            val button = actionButton(label) { action() }
            buttons.add(button)
            buttonRow.addView(
                button,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    marginEnd = context.dp(12)
                },
            )
        }

        val bottom = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(24), context.dp(16), context.dp(24), context.dp(20))
            addView(channelNameText)
            addView(lineText)
            addView(programmeText)
            addView(
                buttonScroll,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    topMargin = context.dp(12)
                },
            )
        }

        addView(
            top,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            ),
        )
        addView(
            bottom,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
    }

    /**
     * 显示浮层并刷新内容。
     *
     * @param current 当前频道
     * @param currentUrlIdx 当前线路下标（从 0 开始）
     * @param channelNumber 频道号文本，例如 "01"
     * @param epgList 节目单数据，用于显示当前/下一节目
     */
    fun show(
        current: Channel = Channel(),
        currentUrlIdx: Int = 0,
        channelNumber: String = "",
        epgList: EpgList = EpgList(),
    ) {
        currentChannel = current
        this.currentUrlIdx = currentUrlIdx
        this.channelNumber = channelNumber
        epgListData = epgList

        updateInfo()
        visibility = View.VISIBLE
        resetAutoClose()
        post { buttons.firstOrNull()?.requestFocus() }
    }

    fun hide() {
        visibility = View.GONE
        handler.removeCallbacks(autoClose)
    }

    /** 由外部（例如时间刷新逻辑）更新顶部时间文本。 */
    fun refreshTime(text: String) {
        timeText.text = text
    }

    /** 重新读取当前频道/节目信息（不改变显示状态）。 */
    fun refresh() {
        updateInfo()
        resetAutoClose()
    }

    private fun actionButton(label: String, onClick: () -> Unit): TextView {
        return context.tvText(label, 16f).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            gravity = Gravity.CENTER
            setPadding(context.dp(20), context.dp(12), context.dp(20), context.dp(12))
            background = focusableBackground(false)
            setOnFocusChangeListener { _, hasFocus ->
                background = focusableBackground(hasFocus)
                if (hasFocus) resetAutoClose()
            }
            setOnClickListener {
                resetAutoClose()
                onClick()
            }
        }
    }

    private fun updateInfo() {
        sourceText.text = runCatching { Configs.iptvSourceCurrent.name }.getOrDefault("")
        channelNoText.text = channelNumber
        updateTime()
        channelNameText.text = currentChannel.name.ifBlank { "未知频道" }
        val total = currentChannel.urlList.size.coerceAtLeast(1)
        lineText.text = "线路 ${(currentUrlIdx + 1).coerceIn(1, total)} / $total"
        updateProgramme()
    }

    private fun updateTime() {
        val now = Date()
        timeText.text = "${dateFormat.format(now)}  ${timeFormat.format(now)}"
    }

    private fun updateProgramme() {
        val recent = epgListData.recentProgramme(currentChannel)
        val now = recent?.now
        val next = recent?.next
        val currentTime = System.currentTimeMillis()
        programmeText.text = buildString {
            if (now != null) {
                append("正在播放  ")
                append(timeFormat.format(Date(now.startAt)))
                append("-")
                append(timeFormat.format(Date(now.endAt)))
                append("  ")
                append(now.title)
                if (Configs.uiShowEpgProgrammeProgress) {
                    append("（剩余 ")
                    append(now.remainingMinutes(currentTime).coerceAtLeast(0))
                    append(" 分钟）")
                }
            } else {
                append("暂无节目单")
            }
            if (next != null) {
                append("\n接下来  ")
                append(timeFormat.format(Date(next.startAt)))
                append("  ")
                append(next.title)
            }
        }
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
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) {
                    hide()
                    onClose()
                }
                return true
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
