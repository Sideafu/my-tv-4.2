package top.yogiczy.mytv.tv.ui.view

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroup
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList.Companion.channelList
import top.yogiczy.mytv.core.data.entities.channel.ChannelList
import top.yogiczy.mytv.core.data.entities.epg.Epg
import top.yogiczy.mytv.core.data.entities.epg.EpgList
import top.yogiczy.mytv.core.data.entities.epg.EpgList.Companion.match
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme.Companion.remainingMinutes
import top.yogiczy.mytv.tv.ui.utils.Configs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 频道选台面板（View 实现，minSdk19，无 AndroidX/Compose/Media3）。
 *
 * - 初始隐藏（GONE），`show()` 显示，`hide()` 隐藏并取消自动关闭。
 * - `show(channelGroups, current, epgList = EpgList())` 保持旧两参调用兼容。
 * - 普通模式：两列（分组/频道）；经典模式（Configs.uiUseClassicPanelScreen）：三列（分组/频道/节目单）。
 * - 节目单列按焦点频道用 `EpgList.match` 显示完整节目列表，无节目时显示“暂无节目”。
 * - 过滤隐藏分组（Configs.iptvChannelGroupHiddenList），保留“我的收藏”组（启用且非空）。
 * - 长按 OK / 菜单键收藏或取消收藏（Configs.iptvChannelFavoriteList + Toast）。
 * - 任意按键/滚动/列表焦点变化/触摸都会重置自动关闭计时（Configs.uiScreenAutoCloseDelay）。
 */
class ChannelPanelView(
    context: Context,
    private val onChannelSelected: (Channel) -> Unit,
    private val onClose: () -> Unit,
) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val groupTitle = context.tvText("分组", 14f, Color.parseColor("#C4C6CF"))
    private val channelTitle = context.tvText("频道", 14f, Color.parseColor("#C4C6CF"))
    private val epgTitle = context.tvText("节目单", 14f, Color.parseColor("#C4C6CF"))
    private val groupList = ListView(context)
    private val channelList = ListView(context)
    private val epgList = ListView(context)
    private val channelNoText = context.tvText("", 22f, Color.WHITE)
    private val timeText = context.tvText("", 14f, Color.WHITE)

    private lateinit var epgColumn: LinearLayout

    private var allGroups: List<ChannelGroup> = emptyList()
    private var allChannels: List<Channel> = emptyList()
    private var groups: List<ChannelGroup> = emptyList()
    private var channels: List<Channel> = emptyList()
    private var selectedGroup = 0
    private var currentChannel: Channel = Channel()
    private var focusedChannel: Channel = Channel()
    private var epgListData: EpgList = EpgList()

    private val groupAdapter = TextAdapter()
    private val channelAdapter = ChannelAdapter()
    private val epgAdapter = EpgAdapter()

    private val autoClose = Runnable { onClose() }
    private var suppressSelectClick = false

    init {
        visibility = GONE
        setBackgroundColor(Color.argb(190, 0, 0, 0))
        isFocusable = true

        val left = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(24), context.dp(20), context.dp(12), context.dp(20))
            addView(groupTitle)
            addView(groupList, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        val middle = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(12), context.dp(20), context.dp(12), context.dp(20))
            addView(channelTitle)
            addView(channelList, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        epgColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(12), context.dp(20), context.dp(24), context.dp(20))
            addView(epgTitle)
            addView(epgList, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            visibility = GONE
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(left, LinearLayout.LayoutParams(context.dp(280), LinearLayout.LayoutParams.MATCH_PARENT))
            addView(middle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            addView(epgColumn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        addView(body, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addView(channelNoText, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            topMargin = context.dp(16); rightMargin = context.dp(24)
        })
        addView(timeText, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            topMargin = context.dp(48); rightMargin = context.dp(24)
        })

        setupListViews()
        setOnClickListener { }
    }

    private fun setupListViews() {
        groupList.adapter = groupAdapter
        channelList.adapter = channelAdapter
        epgList.adapter = epgAdapter

        listOf(groupList, channelList, epgList).forEach { lv ->
            lv.divider = ColorDrawable(Color.TRANSPARENT)
            lv.dividerHeight = 0
            lv.selector = listSelector()
            lv.setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {
                    resetAutoClose()
                }

                override fun onScroll(view: AbsListView?, firstVisibleItem: Int, visibleItemCount: Int, totalItemCount: Int) {
                    resetAutoClose()
                }
            })
            lv.setOnFocusChangeListener { _, hasFocus -> if (hasFocus) resetAutoClose() }
        }

        groupList.setOnItemSelectedListener(object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                resetAutoClose()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        })
        epgList.setOnItemSelectedListener(object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                resetAutoClose()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        })
        channelList.setOnItemSelectedListener(object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                resetAutoClose()
                focusedChannel = channels.getOrNull(position) ?: currentChannel
                updateEpg()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        })

        groupList.setOnItemClickListener { _, _, position, _ ->
            selectedGroup = position
            updateChannels()
            channelList.requestFocus()
            resetAutoClose()
        }
        channelList.setOnItemClickListener { _, _, position, _ ->
            if (position in channels.indices) {
                onChannelSelected(channels[position])
                hide()
            }
        }

        groupList.setOnKeyListener { _, keyCode, event ->
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (event.action == KeyEvent.ACTION_DOWN) channelList.requestFocus()
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> true
                else -> false
            }
        }
        channelList.setOnKeyListener { _, keyCode, event ->
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> when (event.action) {
                    KeyEvent.ACTION_DOWN -> when {
                        event.repeatCount == 1 -> {
                            suppressSelectClick = true
                            toggleFavorite(selectedChannel())
                            true
                        }
                        event.repeatCount > 1 -> true
                        else -> false
                    }
                    KeyEvent.ACTION_UP -> {
                        if (suppressSelectClick) {
                            suppressSelectClick = false
                            true
                        } else false
                    }
                    else -> false
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (event.action == KeyEvent.ACTION_DOWN) groupList.requestFocus()
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (event.action == KeyEvent.ACTION_DOWN && epgColumn.visibility == View.VISIBLE) {
                        epgList.requestFocus()
                    }
                    true
                }
                else -> false
            }
        }
        epgList.setOnKeyListener { _, keyCode, event ->
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (event.action == KeyEvent.ACTION_DOWN) channelList.requestFocus()
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> true
                else -> false
            }
        }
    }

    fun show(channelGroups: ChannelGroupList, current: Channel, epgList: EpgList = EpgList()) {
        currentChannel = current
        focusedChannel = current
        epgListData = epgList
        allChannels = channelGroups.channelList
        allGroups = channelGroups.filter { it.name !in Configs.iptvChannelGroupHiddenList }

        rebuildGroups()
        selectedGroup = groups.indexOfFirst { it.channelList.any { c -> c == current } }.coerceAtLeast(0)

        epgColumn.visibility = if (Configs.uiUseClassicPanelScreen) View.VISIBLE else View.GONE
        visibility = View.VISIBLE

        updateChannels()
        channelNoText.text = (allChannels.indexOfFirst { it == current } + 1).coerceAtLeast(1).toString().padStart(2, '0')

        resetAutoClose()
        post { channelList.requestFocus() }
    }

    fun hide() {
        visibility = GONE
        handler.removeCallbacks(autoClose)
    }

    fun refreshTime(text: String) {
        timeText.text = text
    }

    private fun rebuildGroups() {
        val favoriteNames = Configs.iptvChannelFavoriteList
        val favoriteChannels = allChannels.filter { it.name in favoriteNames }
        val list = mutableListOf<ChannelGroup>()
        if (Configs.iptvChannelFavoriteEnable && favoriteChannels.isNotEmpty()) {
            list.add(ChannelGroup("我的收藏", ChannelList(favoriteChannels)))
        }
        list.addAll(allGroups)
        groups = list
    }

    private fun updateChannels() {
        val group = groups.getOrNull(selectedGroup)
        channels = group?.channelList ?: emptyList()

        groupAdapter.items = groups.map { it.name }
        groupAdapter.highlight = groups.firstOrNull { g -> g.channelList.any { it == currentChannel } }?.name
        groupAdapter.notifyDataSetChanged()

        channelAdapter.items = channels
        channelAdapter.notifyDataSetChanged()
        channelTitle.text = group?.name ?: "频道"

        groupList.setSelection(selectedGroup.coerceAtMost(groups.lastIndex.coerceAtLeast(0)))
        val currentIdx = channels.indexOfFirst { it == currentChannel }
        val sel = if (currentIdx >= 0) currentIdx else 0
        channelList.setSelection(sel)
        focusedChannel = channels.getOrNull(sel) ?: currentChannel

        updateEpg()
    }

    private fun updateEpg() {
        if (epgColumn.visibility != View.VISIBLE) return
        val channel = focusedChannel
        val epg = epgListData.match(channel)
        val programmes = epg?.programmeList?.takeIf { it.isNotEmpty() }
            ?: Epg.empty(channel).programmeList

        epgTitle.text = channel.name.ifBlank { "节目单" }
        epgAdapter.items = programmes
        epgAdapter.notifyDataSetChanged()

        val now = System.currentTimeMillis()
        val liveIdx = programmes.indexOfFirst { now >= it.startAt && now <= it.endAt }
        epgList.setSelection(if (liveIdx >= 0) liveIdx else 0)
    }

    private fun toggleFavorite(channel: Channel) {
        if (channel.name.isBlank()) return
        val set = Configs.iptvChannelFavoriteList.toMutableSet()
        val removed = channel.name in set
        if (removed) set.remove(channel.name) else set.add(channel.name)
        Configs.iptvChannelFavoriteList = set
        context.toast(if (removed) "已取消收藏：${channel.name}" else "已收藏：${channel.name}")

        val groupName = groups.getOrNull(selectedGroup)?.name
        rebuildGroups()
        selectedGroup = groups.indexOfFirst { it.name == groupName }.coerceAtLeast(0)
        updateChannels()
        resetAutoClose()
    }

    private fun selectedChannel(): Channel {
        val pos = channelList.selectedItemPosition
        return channels.getOrNull(pos) ?: channels.firstOrNull() ?: currentChannel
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
        handler.postDelayed(autoClose, Configs.uiScreenAutoCloseDelay)
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (event != null) {
            resetAutoClose()
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_MENU) {
                toggleFavorite(selectedChannel())
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev?.actionMasked == MotionEvent.ACTION_DOWN) resetAutoClose()
        return super.dispatchTouchEvent(ev)
    }

    private inner class TextAdapter : BaseAdapter() {
        var items: List<String> = emptyList()
        var highlight: String? = null

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: context.tvText("", 17f).apply {
                isFocusable = false
                setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val name = items[position]
            tv.text = name
            tv.setTextColor(if (name == highlight) Color.parseColor("#A8C8FF") else Color.WHITE)
            return tv
        }
    }

    private inner class ChannelAdapter : BaseAdapter() {
        var items: List<Channel> = emptyList()

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: context.tvText("", 17f).apply {
                isFocusable = false
                setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val channel = items[position]
            val favorite = channel.name in Configs.iptvChannelFavoriteList
            val number = (allChannels.indexOfFirst { it == channel } + 1).coerceAtLeast(1)
            tv.text = buildString {
                append(number.toString().padStart(2, '0'))
                append(" ")
                if (favorite) append("★ ")
                append(channel.name)
            }
            tv.setTextColor(if (channel == currentChannel) Color.parseColor("#A8C8FF") else Color.WHITE)
            return tv
        }
    }

    private inner class EpgAdapter : BaseAdapter() {
        var items: List<EpgProgramme> = emptyList()

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: context.tvText("", 15f).apply {
                isFocusable = false
                setPadding(context.dp(12), context.dp(8), context.dp(12), context.dp(8))
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            val p = items[position]
            val now = System.currentTimeMillis()
            val live = now >= p.startAt && now <= p.endAt
            tv.text = buildString {
                append(timeFormat.format(Date(p.startAt)))
                append("-")
                append(timeFormat.format(Date(p.endAt)))
                append(" ")
                append(p.title)
                if (live) {
                    append("  ▶")
                    if (Configs.uiShowEpgProgrammeProgress) append(" ${p.remainingMinutes(now)}分钟")
                }
            }
            tv.setTextColor(if (live) Color.parseColor("#FFB74D") else Color.WHITE)
            return tv
        }
    }
}
