package top.yogiczy.mytv.tv.ui.view

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.core.data.entities.epg.Epg
import top.yogiczy.mytv.core.data.entities.epg.EpgList
import top.yogiczy.mytv.core.data.entities.epg.EpgList.Companion.match
import top.yogiczy.mytv.core.data.entities.epg.EpgList.Companion.recentProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme.Companion.isLive
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme.Companion.remainingMinutes
import top.yogiczy.mytv.tv.ui.utils.Configs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 全屏节目单浮层（View 实现，minSdk19，无 AndroidX/Compose/Media3/JSON）。
 *
 * - 初始隐藏（GONE），[show] 显示，[hide] 隐藏并取消自动关闭。
 * - 左侧频道列表：每行显示频道名 + 当前节目（`EpgList.recentProgramme`）。
 * - 右侧节目列表：显示选中频道的完整节目（`EpgList.match`，无数据时用 `Epg.empty`），
 *   行尾标记“直播中 / 回放 / 预约 / 已预约”。
 * - 顶部概要（ScrollView 承载）：当前频道正在播放 / 接下来节目（`EpgList.recentProgramme`）。
 * - 顶部 EditText 按频道名/节目单名筛选频道（忽略大小写）；[show] 的 `filter` 参数可设置初始筛选词。
 * - 节目点击：未来节目触发 [onProgrammeReserve]；已结束节目且 `supportPlayback=true` 触发
 *   [onProgrammePlayback]；正在直播的节目不触发动作（与旧 Compose 版行为一致）。
 * - 频道点击：切换右侧节目并触发 [onChannelSelected]（可选接线）。
 * - 返回键、触摸、滚动、焦点变化都会重置自动关闭计时（Configs.uiScreenAutoCloseDelay）。
 *
 * @param onProgrammePlayback 回放已结束节目
 * @param onProgrammeReserve 预约未来节目
 * @param onChannelSelected 选中频道（可选）
 * @param onClose 关闭请求（返回键、超时自动关闭）
 */
class EpgView(
    context: Context,
    private val onProgrammePlayback: (EpgProgramme) -> Unit = {},
    private val onProgrammeReserve: (EpgProgramme) -> Unit = {},
    private val onChannelSelected: (Channel) -> Unit = {},
    private val onClose: () -> Unit = {},
) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val channelTitle = context.tvText("频道", 14f, Color.parseColor("#C4C6CF"))
    private val programmeTitle = context.tvText("", 18f, Color.WHITE)
    private val summaryText = context.tvText("", 14f, Color.parseColor("#E6E6E6"))
    private val filterInput = EditText(context)
    private val channelList = ListView(context)
    private val programmeList = ListView(context)

    private val channelAdapter = ChannelAdapter()
    private val programmeAdapter = ProgrammeAdapter()

    private var epgListData: EpgList = EpgList()
    private var allChannels: List<Channel> = emptyList()
    private var filteredChannels: List<Channel> = emptyList()
    private var selectedChannel: Channel = Channel()
    private var filterKeyword: String = ""
    private var supportPlayback: Boolean = false

    private val autoClose = Runnable {
        hide()
        onClose()
    }

    init {
        visibility = GONE
        setBackgroundColor(Color.parseColor("#1A1C1E"))
        isFocusable = true

        filterInput.apply {
            hint = "筛选频道"
            setSingleLine()
            textSize = 16f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#8A8C94"))
            setPadding(context.dp(12), context.dp(8), context.dp(12), context.dp(8))
            background = focusableBackground(false)
            isFocusable = true
            isFocusableInTouchMode = true
            setOnFocusChangeListener { _, hasFocus ->
                background = focusableBackground(hasFocus)
                resetAutoClose()
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                }

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                }

                override fun afterTextChanged(s: Editable?) {
                    filterKeyword = s?.toString().orEmpty()
                    applyFilter()
                }
            })
        }

        val titleText = context.tvText("节目单", 24f, Color.WHITE).apply {
            setPadding(0, 0, 0, 0)
        }
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                titleText,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(
                filterInput,
                LinearLayout.LayoutParams(context.dp(220), LinearLayout.LayoutParams.WRAP_CONTENT),
            )
        }
        val summaryScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(summaryText)
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(24), context.dp(16), context.dp(24), context.dp(8))
            addView(headerRow)
            addView(
                summaryScroll,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    context.dp(88),
                ).apply {
                    topMargin = context.dp(8)
                },
            )
        }

        channelTitle.setPadding(0, 0, 0, context.dp(4))
        programmeTitle.setPadding(0, 0, 0, context.dp(4))
        val channelColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(24), context.dp(8), context.dp(12), context.dp(20))
            addView(channelTitle)
            addView(
                channelList,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f,
                ),
            )
        }
        val programmeColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(12), context.dp(8), context.dp(24), context.dp(20))
            addView(programmeTitle)
            addView(
                programmeList,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f,
                ),
            )
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                channelColumn,
                LinearLayout.LayoutParams(context.dp(280), LinearLayout.LayoutParams.MATCH_PARENT),
            )
            addView(
                programmeColumn,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f),
            )
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(
                header,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
            addView(
                body,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f,
                ),
            )
        }
        addView(
            content,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        setupListViews()
    }

    /**
     * 显示节目单。
     *
     * @param epgList 节目单数据
     * @param currentChannel 当前播放频道（会自动加入频道列表）
     * @param channels 频道列表；为空时退化为 `epgList` 中的频道
     * @param filter 初始频道筛选词（频道名或节目单名，忽略大小写）
     * @param supportPlayback 是否允许点击已结束节目触发回放
     */
    fun show(
        epgList: EpgList = EpgList(),
        currentChannel: Channel = Channel(),
        channels: List<Channel> = emptyList(),
        filter: String = "",
        supportPlayback: Boolean = false,
    ) {
        epgListData = epgList
        this.supportPlayback = supportPlayback
        allChannels = channels.ifEmpty {
            epgList.map { Channel(name = it.channel, epgName = it.channel) }
        }
        if (currentChannel.name.isNotBlank() && allChannels.none { it == currentChannel }) {
            allChannels = listOf(currentChannel) + allChannels
        }
        selectedChannel = if (currentChannel.name.isNotBlank() &&
            allChannels.any { it == currentChannel }
        ) {
            currentChannel
        } else {
            allChannels.firstOrNull() ?: Channel()
        }
        filterKeyword = filter
        if (filterInput.text.toString() != filter) filterInput.setText(filter)

        visibility = View.VISIBLE
        applyFilter()
        resetAutoClose()
        post { channelList.requestFocus() }
    }

    fun hide() {
        visibility = View.GONE
        handler.removeCallbacks(autoClose)
    }

    /** 重新渲染（例如预约状态变化后调用）。 */
    fun refresh() {
        applyFilter()
        resetAutoClose()
    }

    private fun setupListViews() {
        channelList.adapter = channelAdapter
        programmeList.adapter = programmeAdapter

        listOf(channelList, programmeList).forEach { lv ->
            lv.divider = ColorDrawable(Color.TRANSPARENT)
            lv.dividerHeight = 0
            lv.selector = listSelector()
            lv.setOnScrollListener(object : AbsListView.OnScrollListener {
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
            lv.setOnFocusChangeListener { _, _ -> resetAutoClose() }
        }

        channelList.setOnItemClickListener { _, _, position, _ ->
            val channel = channelAdapter.items.getOrNull(position) ?: return@setOnItemClickListener
            selectedChannel = channel
            updateProgrammeList()
            updateSummary()
            onChannelSelected(channel)
            resetAutoClose()
        }

        programmeList.setOnItemClickListener { _, _, position, _ ->
            val programme = programmeAdapter.items.getOrNull(position)
                ?: return@setOnItemClickListener
            resetAutoClose()
            val now = System.currentTimeMillis()
            when {
                programme.startAt > now -> {
                    onProgrammeReserve(programme)
                    post {
                        programmeAdapter.notifyDataSetChanged()
                        updateSummary()
                    }
                }

                programme.endAt < now && supportPlayback -> onProgrammePlayback(programme)
            }
        }
    }

    private fun applyFilter() {
        val keyword = filterKeyword.trim()
        filteredChannels = if (keyword.isEmpty()) {
            allChannels
        } else {
            allChannels.filter {
                it.name.contains(keyword, ignoreCase = true) ||
                    it.epgName.contains(keyword, ignoreCase = true)
            }
        }
        if (filteredChannels.none { it == selectedChannel }) {
            selectedChannel = filteredChannels.firstOrNull() ?: Channel()
        }
        channelAdapter.items = filteredChannels
        channelAdapter.notifyDataSetChanged()
        val selectedIdx = filteredChannels.indexOf(selectedChannel)
        if (selectedIdx >= 0) channelList.setSelection(selectedIdx)

        updateProgrammeList()
        updateSummary()
    }

    private fun updateProgrammeList() {
        val channel = selectedChannel
        val epg = epgListData.match(channel)
        val programmes = epg?.programmeList?.takeIf { it.isNotEmpty() }
            ?: Epg.empty(channel).programmeList
        programmeAdapter.items = programmes
        programmeAdapter.notifyDataSetChanged()
        programmeTitle.text = channel.name.ifBlank { "节目单" }
        val liveIdx = programmes.indexOfFirst { it.isLive() }
        if (liveIdx >= 0) programmeList.setSelection(liveIdx)
    }

    private fun updateSummary() {
        val channel = selectedChannel
        val recent = epgListData.recentProgramme(channel)
        val now = System.currentTimeMillis()
        summaryText.text = buildString {
            append("当前频道：")
            append(channel.name.ifBlank { "未知频道" })
            val nowProgramme = recent?.now
            val nextProgramme = recent?.next
            if (nowProgramme != null) {
                append("\n正在播放  ")
                append(timeFormat.format(Date(nowProgramme.startAt)))
                append("-")
                append(timeFormat.format(Date(nowProgramme.endAt)))
                append("  ")
                append(nowProgramme.title)
                if (Configs.uiShowEpgProgrammeProgress) {
                    append("（剩余 ")
                    append(nowProgramme.remainingMinutes(now).coerceAtLeast(0))
                    append(" 分钟）")
                }
            } else {
                append("\n暂无节目单")
            }
            if (nextProgramme != null) {
                append("\n接下来  ")
                append(timeFormat.format(Date(nextProgramme.startAt)))
                append("  ")
                append(nextProgramme.title)
            }
        }
    }

    private fun hasReserved(programme: EpgProgramme): Boolean {
        return runCatching {
            Configs.epgChannelReserveList.any { it.test(selectedChannel, programme) }
        }.getOrDefault(false)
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

    private inner class ChannelAdapter : BaseAdapter() {
        var items: List<Channel> = emptyList()

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val channel = items[position]
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(context.dp(12), context.dp(8), context.dp(12), context.dp(8))
                addView(
                    context.tvText(channel.name.ifBlank { "未知频道" }, 16f, Color.WHITE).apply {
                        setPadding(0, 0, 0, 0)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    },
                )
                val nowTitle = epgListData.recentProgramme(channel)?.now?.title
                addView(
                    context.tvText(
                        nowTitle?.takeIf { it.isNotBlank() } ?: "暂无节目",
                        12f,
                        Color.parseColor("#A0A3AD"),
                    ).apply {
                        setPadding(0, 0, 0, 0)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    },
                )
            }
            return row
        }
    }

    private inner class ProgrammeAdapter : BaseAdapter() {
        var items: List<EpgProgramme> = emptyList()

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val programme = items[position]
            val now = System.currentTimeMillis()
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(12), context.dp(8), context.dp(12), context.dp(8))
                addView(
                    context.tvText(timeFormat.format(Date(programme.startAt)), 14f, Color.parseColor("#C4C6CF")).apply {
                        setPadding(0, 0, 0, 0)
                    },
                    LinearLayout.LayoutParams(
                        context.dp(64),
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )
                addView(
                    context.tvText(programme.title.ifBlank { "未知节目" }, 16f, Color.WHITE).apply {
                        setPadding(0, 0, 0, 0)
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                    },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
                )
                val status = statusText(programme, now)
                if (status.isNotEmpty()) {
                    addView(
                        context.tvText(status, 14f, Color.parseColor("#A8C8FF")).apply {
                            setPadding(0, 0, 0, 0)
                        },
                    )
                }
            }
            return row
        }

        private fun statusText(programme: EpgProgramme, now: Long): String {
            return when {
                programme.isLive() -> "直播中"
                programme.endAt < now -> if (supportPlayback) "回放" else ""
                programme.startAt > now -> if (hasReserved(programme)) "已预约" else "预约"
                else -> ""
            }
        }
    }
}
