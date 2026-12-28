package top.yogiczy.mytv.tv.ui.view

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.core.data.utils.ChannelUtil
import top.yogiczy.mytv.core.util.utils.isIPv6
import top.yogiczy.mytv.tv.ui.utils.Configs

/**
 * 频道线路（多线路/URL）选择浮层（View 实现，minSdk19，无 AndroidX/Compose/Media3/JSON）。
 *
 * - 初始隐藏（GONE），[show] 显示，[hide] 隐藏并取消自动关闭。
 * - 单列列表展示频道全部线路：行首“线路N”（当前线路追加“（当前线路）”），行尾显示类型标签
 *   （混合 / 回放 / IPV6 / IPV4，由 [ChannelUtil] 与 `isIPv6` 判断）。
 * - 点击某行触发 [onUrlSelected]（返回该线路 URL），由调用方切换线路后调用 [hide]。
 * - 不显示网络测速延迟（旧 Compose 版会在线程中测速），避免引入额外网络依赖。
 * - 返回键、超时都会关闭并触发 [onClose]。
 *
 * @param onUrlSelected 选中某条线路（返回该线路的 URL）
 * @param onClose 关闭请求（返回键、超时自动关闭）
 */
class ChannelUrlView(
    context: Context,
    private val onUrlSelected: (String) -> Unit = {},
    private val onClose: () -> Unit = {},
) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val lineTitle = context.tvText("", 24f, Color.WHITE)
    private val lineList = ListView(context)
    private val lineAdapter = LineAdapter()

    private var urlItems: List<String> = emptyList()
    private var highlightUrl: String? = null

    private val autoClose = Runnable {
        hide()
        onClose()
    }

    init {
        visibility = GONE
        setBackgroundColor(Color.argb(190, 0, 0, 0))
        isFocusable = true
        isFocusableInTouchMode = true

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(24), context.dp(20), context.dp(24), context.dp(20))
            addView(
                lineTitle,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
            addView(
                lineList,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f,
                ).apply {
                    topMargin = context.dp(8)
                },
            )
        }
        addView(
            panel,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        setupListView()
    }

    /**
     * 显示线路选择浮层。
     *
     * @param channel 当前频道
     * @param currentUrlIdx 当前线路下标（从 0 开始；越界时取最后一个）
     */
    fun show(
        channel: Channel = Channel(),
        currentUrlIdx: Int = 0,
    ) {
        urlItems = channel.urlList.ifEmpty { Channel.EXAMPLE.urlList }
        val idx = currentUrlIdx.coerceIn(0, urlItems.size - 1)
        highlightUrl = urlItems.getOrNull(idx)

        lineTitle.text = "${channel.name.ifBlank { "未知频道" }}  线路 ${urlItems.size}"
        lineAdapter.items = urlItems
        lineAdapter.notifyDataSetChanged()
        lineList.setSelection(idx)

        visibility = View.VISIBLE
        resetAutoClose()
        post { lineList.requestFocus() }
    }

    fun hide() {
        visibility = View.GONE
        handler.removeCallbacks(autoClose)
    }

    private fun setupListView() {
        lineList.adapter = lineAdapter
        lineList.divider = ColorDrawable(Color.TRANSPARENT)
        lineList.dividerHeight = 0
        lineList.selector = listSelector()
        lineList.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {
                resetAutoClose()
            }

            override fun onScroll(
                view: AbsListView?,
                firstVisibleItem: Int,
                visibleItemCount: Int,
                totalItemCount: Int,
            ) {
                resetAutoClose()
            }
        })
        lineList.setOnFocusChangeListener { _, _ -> resetAutoClose() }
        lineList.setOnItemClickListener { _, _, position, _ ->
            val url = lineAdapter.items.getOrNull(position) ?: return@setOnItemClickListener
            highlightUrl = url
            resetAutoClose()
            onUrlSelected(url)
        }
    }

    private fun listSelector(): StateListDrawable {
        val focused = GradientDrawable().apply {
            cornerRadius = 8f
            setColor(Color.parseColor("#403C8CFF"))
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_selected), focused)
            addState(intArrayOf(android.R.attr.state_pressed), focused)
            addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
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

    private inner class LineAdapter : BaseAdapter() {
        var items: List<String> = emptyList()

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val url = items[position]
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
            }

            val title = context.tvText(
                "线路 ${position + 1}" + if (url == highlightUrl) "（当前线路）" else "",
                18f,
                Color.WHITE,
            ).apply {
                setPadding(0, 0, 0, 0)
            }
            row.addView(
                title,
                LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f,
                ),
            )

            val tags = mutableListOf<String>()
            if (ChannelUtil.isHybridWebViewUrl(url)) {
                tags.add(ChannelUtil.getHybridWebViewUrlProvider(url))
            } else if (ChannelUtil.urlSupportPlayback(url)) {
                tags.add("回放")
            }
            tags.add(if (url.isIPv6()) "IPV6" else "IPV4")

            tags.forEach { tag ->
                row.addView(
                    context.tvText(tag, 12f, Color.parseColor("#A0A3AD")).apply {
                        setPadding(0, 0, context.dp(8), 0)
                    },
                )
            }
            return row
        }
    }
}
