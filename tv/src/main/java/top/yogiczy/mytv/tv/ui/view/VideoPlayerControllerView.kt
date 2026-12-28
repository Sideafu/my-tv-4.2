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
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import top.yogiczy.mytv.tv.ui.utils.Configs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * 播放控制浮层（View 实现，minSdk19，无 AndroidX/Compose/Media3/JSON）。
 *
 * - 初始隐藏（GONE），[show] 显示并请求焦点，[hide] 隐藏并取消所有回调。
 * - 底部面板包含：播放/暂停、停止并重新播放、上一线路/下一线路、显示模式、
 *   快退/快进（1 分钟、10 分钟）、进度条与起止时间。
 * - 播放/暂停/停止/切换线路/显示模式/跳转进度全部通过构造回调交给调用方处理，
 *   本类不直接改播放器或配置。
 * - 快退/快进沿用旧实现：基于 [durationProvider] 的 (start, end) 计算，连续点击
 *   合并 1000ms 后回调 [onSeekTo]（相对 start 的位置）。
 * - 可见期间每 500ms 刷新一次进度与按钮状态；返回键关闭并回调 [onClose]。
 *
 * @param isPlayingProvider 当前是否正在播放
 * @param isBufferingProvider 当前是否缓冲中
 * @param currentPositionProvider 当前播放位置（毫秒，可为绝对时间戳）
 * @param durationProvider 返回 (start, end) 的起止时间（毫秒）
 * @param lineLabelProvider 线路文本，例如 "线路 1 / 3"；空字符串则不显示
 * @param displayModeLabelProvider 显示模式文本，用于按钮标签
 * @param onPlay 播放
 * @param onPause 暂停
 * @param onStop 停止当前播放并重新播放当前线路
 * @param onSwitchLine 切换线路，参数为 -1（上一条）或 1（下一条）
 * @param onShowDisplayMode 打开显示模式选择
 * @param onSeekTo 跳转到相对 start 的位置（毫秒）
 * @param onClose 关闭请求（返回键、点击空白处）
 */
class VideoPlayerControllerView(
    context: Context,
    private val isPlayingProvider: () -> Boolean = { false },
    private val isBufferingProvider: () -> Boolean = { false },
    private val currentPositionProvider: () -> Long = { 0L },
    private val durationProvider: () -> Pair<Long, Long> = { 0L to 0L },
    private val lineLabelProvider: () -> String = { "" },
    private val displayModeLabelProvider: () -> String = { Configs.videoPlayerDisplayMode.label },
    private val onPlay: () -> Unit = {},
    private val onPause: () -> Unit = {},
    private val onStop: () -> Unit = {},
    private val onSwitchLine: (Int) -> Unit = {},
    private val onShowDisplayMode: () -> Unit = {},
    private val onSeekTo: (Long) -> Unit = {},
    private val onClose: () -> Unit = {},
) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    private var pendingSeek: Long? = null

    private val headerText = context.tvText("播放控制", 18f)
    private val playPauseBtn = context.tvButton("播放") { togglePlay() }
    private val stopBtn = context.tvButton("停止并重新播放") {
        onStop()
        refresh()
    }
    private val prevLineBtn = context.tvButton("上一线路") {
        onSwitchLine(-1)
        refresh()
    }
    private val nextLineBtn = context.tvButton("下一线路") {
        onSwitchLine(1)
        refresh()
    }
    private val lineText = context.tvText("", 14f, Color.parseColor("#C4C6CF"))
    private val displayModeBtn = context.tvButton("显示模式：原始") {
        onShowDisplayMode()
        refresh()
    }
    private val rewind10Btn = context.tvButton("后退10分") { seekForward(10 * 60 * 1000L) }
    private val rewind1Btn = context.tvButton("后退1分") { seekForward(60 * 1000L) }
    private val forward1Btn = context.tvButton("前进1分") { seekNext(60 * 1000L) }
    private val forward10Btn = context.tvButton("前进10分") { seekNext(10 * 60 * 1000L) }
    private val startText = context.tvText("00:00:00", 14f)
    private val posText = context.tvText("00:00:00 / 00:00:00", 14f)
    private val progressBar = ProgressBar(
        context,
        null,
        android.R.attr.progressBarStyleHorizontal,
    ).apply {
        max = 1000
    }

    private val tick = object : Runnable {
        override fun run() {
            if (visibility == View.VISIBLE) {
                refresh()
                handler.postDelayed(this, 500L)
            }
        }
    }

    private val seekRunnable = Runnable {
        pendingSeek?.let { position ->
            val start = durationProvider().first
            onSeekTo(position - start)
        }
        pendingSeek = null
        refresh()
    }

    init {
        visibility = View.GONE
        setBackgroundColor(Color.argb(96, 0, 0, 0))
        setOnClickListener {
            hide()
            onClose()
        }

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(220, 0, 0, 0))
            setPadding(context.dp(24), context.dp(16), context.dp(24), context.dp(20))
            isClickable = true
            setOnClickListener { }
        }

        panel.addView(headerText)

        val controlRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        addRowButton(controlRow, playPauseBtn)
        addRowButton(controlRow, stopBtn)
        addRowButton(controlRow, prevLineBtn)
        addRowButton(controlRow, nextLineBtn)
        controlRow.addView(
            lineText,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        panel.addView(controlRow)

        val optionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        addRowButton(optionRow, displayModeBtn)
        panel.addView(optionRow)

        val seekRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        addRowButton(seekRow, rewind10Btn)
        addRowButton(seekRow, rewind1Btn)
        addRowButton(seekRow, forward1Btn)
        addRowButton(seekRow, forward10Btn)
        panel.addView(seekRow)

        val progressRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        progressRow.addView(startText)
        progressRow.addView(
            progressBar,
            LinearLayout.LayoutParams(0, context.dp(8), 1f).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginStart = context.dp(8)
                marginEnd = context.dp(8)
            },
        )
        progressRow.addView(posText)
        panel.addView(progressRow)

        addView(
            panel,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
    }

    /**
     * 显示控制浮层并刷新状态。
     */
    fun show() {
        pendingSeek = null
        visibility = View.VISIBLE
        refresh()
        handler.removeCallbacks(tick)
        handler.post(tick)
        post { playPauseBtn.requestFocus() }
    }

    /**
     * 隐藏控制浮层并取消定时刷新/待执行的跳转。
     */
    fun hide() {
        visibility = View.GONE
        handler.removeCallbacks(tick)
        handler.removeCallbacks(seekRunnable)
        pendingSeek = null
    }

    /**
     * 重新读取播放器状态并刷新界面（不改变显示状态）。
     */
    fun refresh() {
        val buffering = isBufferingProvider()
        val playing = isPlayingProvider()

        playPauseBtn.text = when {
            buffering -> "缓冲中…"
            playing -> "暂停"
            else -> "播放"
        }

        displayModeBtn.text = "显示模式：${displayModeLabelProvider()}"

        val line = lineLabelProvider()
        lineText.text = line
        lineText.visibility = if (line.isBlank()) View.GONE else View.VISIBLE

        val (start, end) = durationProvider()
        val current = pendingSeek ?: currentPositionProvider()
        startText.text = timeFormat.format(Date(start))
        posText.text = "${timeFormat.format(Date(current))} / ${timeFormat.format(Date(end))}"

        val process = if (end > start) {
            ((current - start).toFloat() / (end - start).toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        progressBar.progress = (process * progressBar.max).toInt()
    }

    private fun togglePlay() {
        if (isBufferingProvider()) return
        if (isPlayingProvider()) onPause() else onPlay()
        refresh()
    }

    private fun seekForward(ms: Long) {
        val start = durationProvider().first
        val current = pendingSeek ?: currentPositionProvider()
        pendingSeek = max(start, current - ms)
        scheduleSeek()
    }

    private fun seekNext(ms: Long) {
        val end = durationProvider().second
        val current = pendingSeek ?: currentPositionProvider()
        pendingSeek = min(
            if (end <= 0L) Long.MAX_VALUE else min(end, System.currentTimeMillis()),
            current + ms,
        )
        scheduleSeek()
    }

    private fun scheduleSeek() {
        handler.removeCallbacks(seekRunnable)
        handler.postDelayed(seekRunnable, 1000L)
        refresh()
    }

    private fun addRowButton(row: LinearLayout, button: TextView) {
        row.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginEnd = context.dp(12)
            },
        )
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (event != null) {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.repeatCount == 0) {
                    hide()
                    onClose()
                }
                return true
            }
            if (event.action == KeyEvent.ACTION_DOWN) refresh()
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev?.actionMasked == MotionEvent.ACTION_DOWN) refresh()
        return super.dispatchTouchEvent(ev)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(tick)
        handler.removeCallbacks(seekRunnable)
    }
}
