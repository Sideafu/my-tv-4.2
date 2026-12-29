package top.yogiczy.mytv.tv.ui.view

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeReserveList
import top.yogiczy.mytv.core.data.entities.epgsource.EpgSource
import top.yogiczy.mytv.core.data.entities.epgsource.EpgSourceList
import top.yogiczy.mytv.core.data.entities.iptvsource.IptvSource
import top.yogiczy.mytv.core.data.entities.iptvsource.IptvSourceList
import top.yogiczy.mytv.core.data.repositories.epg.EpgRepository
import top.yogiczy.mytv.core.data.repositories.iptv.IptvRepository
import top.yogiczy.mytv.core.data.utils.Constants
import top.yogiczy.mytv.core.data.utils.Logger
import top.yogiczy.mytv.core.data.utils.SP
import top.yogiczy.mytv.core.util.utils.humanizeMs
import top.yogiczy.mytv.tv.ui.utils.Configs
import top.yogiczy.mytv.tv.ui.utils.Configs.IptvHybridMode
import top.yogiczy.mytv.tv.ui.utils.Configs.UiTimeShowMode
import top.yogiczy.mytv.tv.ui.utils.Configs.VideoPlayerRenderMode
import top.yogiczy.mytv.tv.ui.utils.VideoPlayerDisplayMode
import top.yogiczy.mytv.tv.utlis.HttpServer

class SettingsView(
    context: Context,
    private val onClose: () -> Unit,
    private val onReload: () -> Unit,
    private val onShowGuide: (() -> Unit)? = null,
) : FrameLayout(context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val categoryList = ListView(context)
    private val content = LinearLayout(context)
    private val title = context.tvText("设置", 24f)
    private val categories = listOf(
        "关于", "应用", "直播源", "节目单", "预约", "界面", "收藏", "更新",
        "播放器", "网络", "调试", "日志", "推送",
    )
    private var categoryIdx = 0
    private var focusedRow = 0
    private val updateManager = UpdateManager(context, scope) {
        if (visibility == View.VISIBLE) refresh()
    }

    init {
        visibility = View.GONE
        setBackgroundColor(Color.parseColor("#1A1C1E"))
        isFocusable = true
        val left = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(24), context.dp(20), context.dp(12), context.dp(20))
            addView(title)
            addView(categoryList, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        val right = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(12), context.dp(20), context.dp(24), context.dp(20))
            addView(content, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(left, LinearLayout.LayoutParams(context.dp(220), LinearLayout.LayoutParams.MATCH_PARENT))
            addView(
                ScrollView(context).apply { addView(right) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f),
            )
        }
        addView(
            body,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        categoryList.adapter = CategoryAdapter()
        categoryList.divider = ColorDrawable(Color.TRANSPARENT)
        categoryList.setSelector(ColorDrawable(Color.TRANSPARENT))
        categoryList.isFocusable = true
        categoryList.isFocusableInTouchMode = true
        categoryList.setOnItemSelectedListener(object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position != categoryIdx) {
                    categoryIdx = position
                    focusedRow = 0
                    rebuild()
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
            }
        })
        categoryList.setOnItemClickListener { _, _, position, _ ->
            if (position != categoryIdx) {
                categoryIdx = position
                focusedRow = 0
                rebuild()
            }
            focusContent(0)
        }
        categoryList.setOnKeyListener { _, keyCode, _ ->
            if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                focusContent(focusedRow)
                true
            } else false
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        scope.cancel()
    }

    fun show() {
        visibility = View.VISIBLE
        rebuild()
        categoryList.setSelection(categoryIdx)
        categoryList.requestFocus()
    }

    fun hide() {
        visibility = View.GONE
    }

    private fun refresh() {
        rebuild()
        if (visibility == View.VISIBLE) {
            focusContent(focusedRow)
        }
    }

    private fun focusContent(index: Int) {
        val count = content.childCount
        if (count == 0) {
            categoryList.requestFocus()
            return
        }
        content.getChildAt(index.coerceIn(0, count - 1)).requestFocus()
    }

    private fun rebuild() {
        (categoryList.adapter as? CategoryAdapter)?.notifyDataSetChanged()
        content.removeAllViews()
        val items = when (categoryIdx) {
            0 -> aboutItems()
            1 -> appItems()
            2 -> iptvItems()
            3 -> epgItems()
            4 -> reserveItems()
            5 -> uiItems()
            6 -> favoriteItems()
            7 -> updateItems()
            8 -> playerItems()
            9 -> httpItems()
            10 -> debugItems()
            11 -> logItems()
            else -> pushItems()
        }
        items.forEachIndexed { index, (name, summary, action) ->
            content.addView(row(index, name, summary, action))
        }
    }

    private fun row(index: Int, name: String, summary: String, action: () -> Unit): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
            isFocusable = true
            isFocusableInTouchMode = true
            background = focusableBackground(false)
        }
        row.setOnFocusChangeListener { _, hasFocus ->
            row.background = focusableBackground(hasFocus)
            if (hasFocus) focusedRow = index
        }
        row.setOnClickListener { action() }
        row.setOnKeyListener { _, keyCode, _ ->
            if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
                categoryList.requestFocus()
                true
            } else false
        }
        row.addView(
            context.tvText(name, 17f),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        row.addView(context.tvText(summary, 13f, Color.parseColor("#C4C6CF")))
        return row
    }

    private fun onOff(value: Boolean): String = if (value) "开" else "关"

    private fun currentVersion(): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    } catch (_: Exception) {
        "0.0.0"
    }

    private fun aboutItems(): List<Triple<String, String, () -> Unit>> {
        return listOf(
            Triple("应用名称", Constants.APP_TITLE, {}),
            Triple("应用版本", currentVersion(), {}),
            Triple("代码仓库", "GitHub", { openQr(Constants.APP_REPO) }),
            Triple("使用说明", "遥控器操作说明", { showGuide() }),
            Triple("推送地址", HttpServer.serverUrl, { openQr(HttpServer.serverUrl) }),
        )
    }

    private fun appItems(): List<Triple<String, String, () -> Unit>> = listOf(
        Triple("开机自启", onOff(Configs.appBootLaunch), {
            Configs.appBootLaunch = !Configs.appBootLaunch
            refresh()
        }),
        Triple("用户协议", if (Configs.appAgreementAgreed) "已同意" else "未同意", {
            Configs.appAgreementAgreed = true
            refresh()
        }),
        Triple("恢复默认设置", "清除全部设置并恢复默认值", { confirmReset() }),
        Triple("检查更新", updateSummary(), { checkOrDownloadUpdate() }),
    )

    private fun iptvItems(): List<Triple<String, String, () -> Unit>> = listOf(
        Triple("当前直播源", Configs.iptvSourceCurrent.name, { selectIptvSource() }),
        Triple("添加直播源", "名称,URL / 本地文件", { inputIptvSource() }),
        Triple("删除直播源", "共${Configs.iptvSourceList.size}个", { deleteIptvSource() }),
        Triple("换台反转", onOff(Configs.iptvChannelChangeFlip), {
            Configs.iptvChannelChangeFlip = !Configs.iptvChannelChangeFlip
            refresh()
        }),
        Triple("频道分组管理", "已隐藏${Configs.iptvChannelGroupHiddenList.size}个分组", {
            selectChannelGroups()
        }),
        Triple("缓存时间", "${Configs.iptvSourceCacheTime / 3_600_000} 小时", {
            val options = arrayOf("1 小时", "6 小时", "24 小时")
            AlertDialog.Builder(context).setTitle("缓存时间").setItems(options) { _, i ->
                Configs.iptvSourceCacheTime = listOf(1L, 6L, 24L)[i] * 3_600_000L
                refresh()
                onReload()
            }.show()
        }),
        Triple("混合模式", hybridModeLabel(Configs.iptvHybridMode), {
            val options = arrayOf("关闭", "直播源优先", "网页优先")
            AlertDialog.Builder(context).setTitle("混合模式").setItems(options) { _, i ->
                Configs.iptvHybridMode = listOf(
                    IptvHybridMode.DISABLE,
                    IptvHybridMode.IPTV_FIRST,
                    IptvHybridMode.HYBRID_FIRST,
                )[i]
                refresh()
                onReload()
            }.show()
        }),
        Triple("数字选台", onOff(Configs.iptvChannelNoSelectEnable), {
            Configs.iptvChannelNoSelectEnable = !Configs.iptvChannelNoSelectEnable
            refresh()
        }),
        Triple("清除数据缓存", "直播源/节目单缓存", { clearDataCache() }),
    )

    private fun epgItems(): List<Triple<String, String, () -> Unit>> = listOf(
        Triple("启用节目单", onOff(Configs.epgEnable), {
            Configs.epgEnable = !Configs.epgEnable
            refresh()
            onReload()
        }),
        Triple("当前节目单", Configs.epgSourceCurrent.name, { selectEpgSource() }),
        Triple("添加节目单", "名称,URL", { inputEpgSource() }),
        Triple("删除节目单", "共${Configs.epgSourceList.size}个", { deleteEpgSource() }),
        Triple("刷新阈值", "${Configs.epgRefreshTimeThreshold} 点", {
            inputNumber("刷新阈值", Configs.epgRefreshTimeThreshold) {
                Configs.epgRefreshTimeThreshold = it
                refresh()
                onReload()
            }
        }),
    )

    private fun reserveItems(): List<Triple<String, String, () -> Unit>> {
        val reserves = Configs.epgChannelReserveList
        val list = mutableListOf(
            Triple("当前已预约", "${reserves.size}个节目", {}),
            Triple("清空全部预约", "短按立即清空全部预约", {
                Configs.epgChannelReserveList = EpgProgrammeReserveList()
                refresh()
            }),
        )
        reserves.forEach { reserve ->
            list.add(Triple(reserve.channel, reserve.programme, {
                Configs.epgChannelReserveList = EpgProgrammeReserveList(
                    reserves.filterNot { it == reserve }
                )
                refresh()
            }))
        }
        return list
    }

    private fun favoriteItems(): List<Triple<String, String, () -> Unit>> = listOf(
        Triple("收藏启用", onOff(Configs.iptvChannelFavoriteEnable), {
            Configs.iptvChannelFavoriteEnable = !Configs.iptvChannelFavoriteEnable
            refresh()
        }),
        Triple("当前已收藏", "${Configs.iptvChannelFavoriteList.size}个频道", {}),
        Triple("清空全部收藏", "短按立即清空全部收藏", {
            Configs.iptvChannelFavoriteList = emptySet()
            refresh()
        }),
        Triple("显示收藏列表", onOff(Configs.iptvChannelFavoriteListVisible), {
            Configs.iptvChannelFavoriteListVisible = !Configs.iptvChannelFavoriteListVisible
            refresh()
        }),
        Triple("收藏换台边界跳出", onOff(Configs.iptvChannelFavoriteChangeBoundaryJumpOut), {
            Configs.iptvChannelFavoriteChangeBoundaryJumpOut =
                !Configs.iptvChannelFavoriteChangeBoundaryJumpOut
            refresh()
        }),
    )

    private fun httpItems(): List<Triple<String, String, () -> Unit>> = listOf(
        Triple("HTTP请求重试次数", Constants.HTTP_RETRY_COUNT.toString(), {}),
        Triple("HTTP请求重试间隔时间", "${Constants.HTTP_RETRY_INTERVAL / 1000} 秒", {}),
    )

    private fun logItems(): List<Triple<String, String, () -> Unit>> =
        Logger.history.sortedByDescending { it.time }.map { log ->
            Triple("${log.level.toString()[0]} ${log.tag}", log.message, {})
        }

    private fun uiItems(): List<Triple<String, String, () -> Unit>> = listOf(
        Triple("显示节目进度", onOff(Configs.uiShowEpgProgrammeProgress), {
            Configs.uiShowEpgProgrammeProgress = !Configs.uiShowEpgProgrammeProgress
            refresh()
        }),
        Triple("常驻节目进度", onOff(Configs.uiShowEpgProgrammePermanentProgress), {
            Configs.uiShowEpgProgrammePermanentProgress = !Configs.uiShowEpgProgrammePermanentProgress
            refresh()
        }),
        Triple("显示台标", onOff(Configs.uiShowChannelLogo), {
            Configs.uiShowChannelLogo = !Configs.uiShowChannelLogo
            refresh()
        }),
        Triple("经典选台", onOff(Configs.uiUseClassicPanelScreen), {
            Configs.uiUseClassicPanelScreen = !Configs.uiUseClassicPanelScreen
            refresh()
        }),
        Triple("时间显示", Configs.uiTimeShowMode.name, {
            val options = arrayOf("隐藏", "常显", "整点", "半点")
            AlertDialog.Builder(context).setTitle("时间显示").setItems(options) { _, i ->
                Configs.uiTimeShowMode = UiTimeShowMode.entries[i]
                refresh()
            }.show()
        }),
        Triple("界面密度", "${Configs.uiDensityScaleRatio}", {
            inputFloat("界面密度", Configs.uiDensityScaleRatio) {
                Configs.uiDensityScaleRatio = it
                refresh()
            }
        }),
        Triple("字体缩放", "${Configs.uiFontScaleRatio}", {
            inputFloat("字体缩放", Configs.uiFontScaleRatio) {
                Configs.uiFontScaleRatio = it
                refresh()
            }
        }),
        Triple("超时自动关闭界面", autoCloseLabel(Configs.uiScreenAutoCloseDelay), {
            selectAutoCloseDelay()
        }),
        Triple("焦点优化", onOff(Configs.uiFocusOptimize), {
            Configs.uiFocusOptimize = !Configs.uiFocusOptimize
            refresh()
        }),
    )

    private fun playerItems(): List<Triple<String, String, () -> Unit>> = listOf(
        Triple("User-Agent", Configs.videoPlayerUserAgent, {
            inputText("User-Agent", Configs.videoPlayerUserAgent) {
                Configs.videoPlayerUserAgent = it
                refresh()
                onReload()
            }
        }),
        Triple("加载超时", "${Configs.videoPlayerLoadTimeout / 1000} 秒", {
            inputNumber("加载超时（秒）", (Configs.videoPlayerLoadTimeout / 1000).toInt()) {
                Configs.videoPlayerLoadTimeout = it * 1000L
                refresh()
                onReload()
            }
        }),
        Triple("显示模式", Configs.videoPlayerDisplayMode.label, {
            val modes = VideoPlayerDisplayMode.entries
            AlertDialog.Builder(context).setTitle("显示模式").setItems(modes.map { it.label }.toTypedArray()) { _, i ->
                Configs.videoPlayerDisplayMode = modes[i]
                refresh()
            }.show()
        }),
        Triple("渲染方式", Configs.videoPlayerRenderMode.label, {
            val modes = VideoPlayerRenderMode.entries
            AlertDialog.Builder(context).setTitle("渲染方式").setItems(modes.map { it.label }.toTypedArray()) { _, i ->
                Configs.videoPlayerRenderMode = modes[i]
                refresh()
                onReload()
            }.show()
        }),
        Triple("强制音频软解", onOff(Configs.videoPlayerForceAudioSoftDecode), {
            Configs.videoPlayerForceAudioSoftDecode = !Configs.videoPlayerForceAudioSoftDecode
            refresh()
            onReload()
        }),
        Triple("停止上一媒体项", onOff(Configs.videoPlayerStopPreviousMediaItem), {
            Configs.videoPlayerStopPreviousMediaItem = !Configs.videoPlayerStopPreviousMediaItem
            refresh()
            onReload()
        }),
        Triple("跳过多帧渲染", onOff(Configs.videoPlayerSkipMultipleFramesOnSameVSync), {
            Configs.videoPlayerSkipMultipleFramesOnSameVSync =
                !Configs.videoPlayerSkipMultipleFramesOnSameVSync
            refresh()
            onReload()
        }),
    )

    private fun updateItems(): List<Triple<String, String, () -> Unit>> = listOf(
        Triple("更新通道", updateChannelLabel(Configs.updateChannel), {
            val options = arrayOf("stable", "beta")
            val labels = arrayOf("稳定版", "测试版")
            AlertDialog.Builder(context).setTitle("更新通道").setItems(labels) { _, i ->
                if (Configs.updateChannel != options[i]) {
                    Configs.updateChannel = options[i]
                    updateManager.reset()
                    refresh()
                }
            }.show()
        }),
        Triple("更新强提醒", onOff(Configs.updateForceRemind), {
            Configs.updateForceRemind = !Configs.updateForceRemind
            refresh()
        }),
        Triple("检查更新", updateSummary(), { checkOrDownloadUpdate() }),
    )

    private fun debugItems(): List<Triple<String, String, () -> Unit>> = listOf(
        Triple("显示 FPS", onOff(Configs.debugShowFps), {
            Configs.debugShowFps = !Configs.debugShowFps
            refresh()
        }),
        Triple("播放器信息", onOff(Configs.debugShowVideoPlayerMetadata), {
            Configs.debugShowVideoPlayerMetadata = !Configs.debugShowVideoPlayerMetadata
            refresh()
        }),
        Triple("布局网格", onOff(Configs.debugShowLayoutGrids), {
            Configs.debugShowLayoutGrids = !Configs.debugShowLayoutGrids
            refresh()
        }),
    )

    private fun pushItems(): List<Triple<String, String, () -> Unit>> = listOf(
        Triple("设置服务地址", HttpServer.serverUrl, { openQr(HttpServer.serverUrl) }),
        Triple("查看二维码", "扫码打开设置页面", { openQr(HttpServer.serverUrl) }),
    )

    private fun hybridModeLabel(mode: IptvHybridMode): String = when (mode) {
        IptvHybridMode.DISABLE -> "关闭"
        IptvHybridMode.IPTV_FIRST -> "直播源优先"
        IptvHybridMode.HYBRID_FIRST -> "网页优先"
    }

    private fun updateChannelLabel(channel: String): String = when (channel) {
        "stable" -> "稳定版"
        "beta" -> "测试版"
        else -> channel
    }

    private fun autoCloseLabel(delay: Long): String =
        if (delay == Long.MAX_VALUE) "不关闭" else delay.humanizeMs()

    private fun updateSummary(): String = when {
        updateManager.isChecking -> "检查中..."
        updateManager.isDownloading -> "下载中 ${updateManager.downloadProgress}%"
        updateManager.isUpdateDownloaded -> "新版本已下载，点击安装"
        updateManager.isUpdateAvailable -> "发现新版本 ${updateManager.latestRelease?.version ?: ""}"
        else -> "点击检查"
    }

    private fun checkOrDownloadUpdate() {
        when {
            updateManager.isUpdateDownloaded -> updateManager.installDownloaded()
            updateManager.isUpdateAvailable -> updateManager.downloadAndInstall()
            else -> updateManager.checkUpdate(
                currentVersion(),
                Configs.updateChannel,
                Configs.updateForceRemind,
            )
        }
    }

    private fun confirmReset() {
        AlertDialog.Builder(context)
            .setTitle("恢复默认设置")
            .setMessage("将清除全部设置并恢复默认值，是否继续？")
            .setPositiveButton("恢复") { _, _ ->
                SP.clear()
                updateManager.reset()
                context.toast("已恢复默认设置")
                refresh()
                onReload()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showGuide() {
        if (onShowGuide != null) {
            onShowGuide.invoke()
            return
        }
        val text = listOf(
            "确认键：短按 打开选台界面/选择频道；长按 打开设置界面/收藏或取消收藏频道",
            "设置键：打开设置界面",
            "方向键上：上一个频道",
            "方向键下：下一个频道（长按 打开播放控制）",
            "方向键左：上一个线路（长按 打开节目单）",
            "方向键右：下一个线路（长按 打开多线路）",
            "返回键：返回（双击 退出应用）",
        ).joinToString("\n")
        val textView = TextView(context).apply {
            setText(text)
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(context.dp(24), context.dp(16), context.dp(24), context.dp(16))
            setLineSpacing(0f, 1.3f)
        }
        AlertDialog.Builder(context)
            .setTitle("使用说明")
            .setView(ScrollView(context).apply { addView(textView) })
            .setPositiveButton("关闭", null)
            .show()
    }

    private fun selectAutoCloseDelay() {
        val options = mutableListOf(
            5_000L to "5秒",
            15_000L to "15秒",
            30_000L to "30秒",
            60_000L to "60秒",
            300_000L to "5分钟",
            Long.MAX_VALUE to "不关闭",
        )
        val current = Configs.uiScreenAutoCloseDelay
        if (options.none { it.first == current }) {
            options.add(0, current to autoCloseLabel(current))
        }
        val labels = options.map { it.second }.toTypedArray()
        AlertDialog.Builder(context).setTitle("超时自动关闭界面").setItems(labels) { _, i ->
            Configs.uiScreenAutoCloseDelay = options[i].first
            refresh()
        }.show()
    }

    private fun selectIptvSource() {
        val sources = Configs.iptvSourceList
        if (sources.isEmpty()) {
            context.toast("暂无可选直播源")
            return
        }
        val names = sources.map { it.name }.toTypedArray()
        AlertDialog.Builder(context).setTitle("选择直播源").setItems(names) { _, i ->
            val selected = sources[i]
            if (selected != Configs.iptvSourceCurrent) {
                Configs.iptvSourceCurrent = selected
                Configs.iptvLastChannelIdx = 0
                Configs.iptvChannelGroupHiddenList = emptySet()
                scope.launch {
                    try {
                        IptvRepository(selected).clearCache()
                    } catch (_: Exception) {
                    }
                    refresh()
                    onReload()
                }
            } else {
                refresh()
            }
        }.show()
    }

    private fun inputIptvSource() {
        val input = EditText(context).apply {
            hint = "名称,URL（本地文件用 /path）"
            setText("")
            setPadding(context.dp(16), context.dp(8), context.dp(16), context.dp(8))
        }
        AlertDialog.Builder(context).setTitle("添加直播源").setView(input)
            .setPositiveButton("添加") { _, _ ->
                val raw = input.text.toString().trim()
                val parts = raw.split(",", limit = 2)
                if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    val source = IptvSource(parts[0].trim(), parts[1].trim(), parts[1].startsWith("/"))
                    Configs.iptvSourceList = IptvSourceList(Configs.iptvSourceList + source)
                    Configs.iptvSourceCurrent = source
                    Configs.iptvLastChannelIdx = 0
                    Configs.iptvChannelGroupHiddenList = emptySet()
                    refresh()
                    onReload()
                } else {
                    context.toast("请输入：名称,URL")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun deleteIptvSource() {
        val sources = Configs.iptvSourceList
        if (sources.isEmpty()) {
            context.toast("暂无可删除的直播源")
            return
        }
        val names = sources.map {
            "${it.name}（${if (it.isLocal) "本地" else "远程"}）"
        }.toTypedArray()
        AlertDialog.Builder(context).setTitle("删除直播源").setItems(names) { _, i ->
            val target = sources[i]
            val remaining = IptvSourceList(sources - target)
            Configs.iptvSourceList = remaining
            if (Configs.iptvSourceCurrent == target) {
                Configs.iptvSourceCurrent =
                    remaining.firstOrNull() ?: Constants.IPTV_SOURCE_LIST.first()
                Configs.iptvLastChannelIdx = 0
                Configs.iptvChannelGroupHiddenList = emptySet()
                onReload()
            }
            refresh()
        }.show()
    }

    private fun selectChannelGroups() {
        scope.launch {
            try {
                val groups = IptvRepository(Configs.iptvSourceCurrent)
                    .getChannelGroupList(Configs.iptvSourceCacheTime)
                val names = groups.map { it.name }.toTypedArray()
                if (names.isEmpty()) {
                    context.toast("暂无频道分组")
                    return@launch
                }
                val checked = BooleanArray(names.size) {
                    names[it] in Configs.iptvChannelGroupHiddenList
                }
                AlertDialog.Builder(context)
                    .setTitle("隐藏频道分组")
                    .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                        checked[which] = isChecked
                    }
                    .setPositiveButton("确定") { _, _ ->
                        Configs.iptvChannelGroupHiddenList =
                            names.filterIndexed { index, _ -> checked[index] }.toSet()
                        refresh()
                        onReload()
                    }
                    .setNegativeButton("取消", null)
                    .show()
            } catch (ex: Exception) {
                context.toast(ex.message ?: "获取频道分组失败")
            }
        }
    }

    private fun clearDataCache() {
        scope.launch {
            try {
                Configs.iptvSourceList.forEach { IptvRepository(it).clearCache() }
                Configs.epgSourceList.forEach { EpgRepository(it).clearCache() }
                Configs.iptvPlayableHostList = emptySet()
                context.toast("缓存已清除")
                refresh()
                onReload()
            } catch (ex: Exception) {
                context.toast(ex.message ?: "清除缓存失败")
            }
        }
    }

    private fun selectEpgSource() {
        val sources = Configs.epgSourceList
        if (sources.isEmpty()) {
            context.toast("暂无可选节目单")
            return
        }
        val names = sources.map { it.name }.toTypedArray()
        AlertDialog.Builder(context).setTitle("选择节目单").setItems(names) { _, i ->
            val selected = sources[i]
            if (selected != Configs.epgSourceCurrent) {
                Configs.epgSourceCurrent = selected
                scope.launch {
                    try {
                        EpgRepository(selected).clearCache()
                    } catch (_: Exception) {
                    }
                    refresh()
                    onReload()
                }
            } else {
                refresh()
            }
        }.show()
    }

    private fun inputEpgSource() {
        val input = EditText(context).apply {
            hint = "名称,URL"
            setText("")
            setPadding(context.dp(16), context.dp(8), context.dp(16), context.dp(8))
        }
        AlertDialog.Builder(context).setTitle("添加节目单").setView(input)
            .setPositiveButton("添加") { _, _ ->
                val raw = input.text.toString().trim()
                val parts = raw.split(",", limit = 2)
                if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    val source = EpgSource(parts[0].trim(), parts[1].trim())
                    Configs.epgSourceList = EpgSourceList(Configs.epgSourceList + source)
                    Configs.epgSourceCurrent = source
                    refresh()
                    onReload()
                } else {
                    context.toast("请输入：名称,URL")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun deleteEpgSource() {
        val sources = Configs.epgSourceList
        if (sources.isEmpty()) {
            context.toast("暂无可删除的节目单")
            return
        }
        val names = sources.map { it.name }.toTypedArray()
        AlertDialog.Builder(context).setTitle("删除节目单").setItems(names) { _, i ->
            val target = sources[i]
            val remaining = EpgSourceList(sources - target)
            Configs.epgSourceList = remaining
            if (Configs.epgSourceCurrent == target) {
                Configs.epgSourceCurrent =
                    remaining.firstOrNull() ?: Constants.EPG_SOURCE_LIST.first()
                onReload()
            }
            refresh()
        }.show()
    }

    private fun inputText(title: String, value: String, onDone: (String) -> Unit) {
        val input = EditText(context).apply {
            setText(value)
            setPadding(context.dp(16), context.dp(8), context.dp(16), context.dp(8))
        }
        AlertDialog.Builder(context).setTitle(title).setView(input)
            .setPositiveButton("确定") { _, _ -> onDone(input.text.toString()) }
            .setNegativeButton("取消", null).show()
    }

    private fun inputNumber(title: String, value: Int, onDone: (Int) -> Unit) {
        val input = EditText(context).apply {
            setText(value.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            setPadding(context.dp(16), context.dp(8), context.dp(16), context.dp(8))
        }
        AlertDialog.Builder(context).setTitle(title).setView(input)
            .setPositiveButton("确定") { _, _ -> input.text.toString().toIntOrNull()?.let(onDone) }
            .setNegativeButton("取消", null).show()
    }

    private fun inputFloat(title: String, value: Float, onDone: (Float) -> Unit) {
        val input = EditText(context).apply {
            setText(value.toString())
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setPadding(context.dp(16), context.dp(8), context.dp(16), context.dp(8))
        }
        AlertDialog.Builder(context).setTitle(title).setView(input)
            .setPositiveButton("确定") { _, _ -> input.text.toString().toFloatOrNull()?.let(onDone) }
            .setNegativeButton("取消", null).show()
    }

    private fun openQr(text: String) {
        val image = ImageView(context).apply {
            setImageBitmap(createQrBitmap(text, context.dp(220)))
            setPadding(context.dp(16), context.dp(16), context.dp(16), context.dp(16))
        }
        AlertDialog.Builder(context).setTitle(text).setView(image).setPositiveButton("关闭", null).show()
    }

    private inner class CategoryAdapter : BaseAdapter() {
        override fun getCount() = categories.size
        override fun getItem(position: Int) = categories[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: context.tvText("", 17f).apply {
                isFocusable = false
                setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
            }
            tv.text = categories[position]
            tv.setTextColor(if (position == categoryIdx) Color.parseColor("#A8C8FF") else Color.WHITE)
            return tv
        }
    }
}
