package com.cuecoach

import android.app.Activity
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var table: TableView
    private lateinit var prefs: OverlayPrefs
    private lateinit var overlayBtn: Button
    private lateinit var headlineText: TextView
    private lateinit var detailText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = OverlayPrefs(this)

        val padH = GlassUi.dp(this, 14f).toInt()
        val padV = GlassUi.dp(this, 8f).toInt()

        headlineText = TextView(this).apply {
            setTextColor(GlassUi.TEXT_PRIMARY)
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
        }

        detailText = TextView(this).apply {
            setTextColor(GlassUi.TEXT_MUTED)
            textSize = 12f
            maxLines = 1
        }

        val infoStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(headlineText)
            addView(detailText)
        }

        table = TableView(this)
        table.onShotUpdated = { status ->
            headlineText.text = status.headline
            detailText.text = status.detail
            detailText.visibility = if (status.detail.isEmpty()) TextView.GONE else TextView.VISIBLE
        }

        val topBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassCard(this@MainActivity, radiusDp = 16f, fillAlpha = 16)
            setPadding(padH, padV, padH, padV)
            addView(infoStack, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(pillButton(R.string.next_shot) { table.nextShot() })
            addView(pillButton(R.string.add_ball) { table.addBall() })
            addView(pillButton(R.string.reset) { table.reset() })
            if (Build.VERSION.SDK_INT >= 33) addView(pillButton(R.string.add_tile) { requestTile() })
        }

        overlayBtn = pillButton(
            if (OverlayService.isRunning) R.string.overlay_stop else R.string.overlay_start,
            primary = !OverlayService.isRunning,
            danger = OverlayService.isRunning,
        ) {
            toggleOverlayService()
        }

        val opacityLabel = TextView(this).apply {
            setTextColor(GlassUi.TEXT_MUTED)
            textSize = 12f
            text = "${getString(R.string.overlay_opacity)} ${(prefs.opacity * 100).toInt()}%"
            setPadding(GlassUi.dp(context, 14f).toInt(), 0, GlassUi.dp(context, 6f).toInt(), 0)
        }

        val opacityBar = SeekBar(this).apply {
            max = 90
            progress = ((prefs.opacity - 0.1f) * 100f).toInt().coerceIn(0, 90)
            progressTintList = ColorStateList.valueOf(GlassUi.ACCENT_BRASS)
            thumbTintList = ColorStateList.valueOf(GlassUi.TEXT_PRIMARY)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = (10 + progress) / 100f
                    prefs.opacity = value
                    opacityLabel.text = "${getString(R.string.overlay_opacity)} ${10 + progress}%"
                    notifyOverlayRefresh()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }

        val enabledSwitch = Switch(this).apply {
            text = getString(R.string.overlay_toggle)
            setTextColor(GlassUi.TEXT_PRIMARY)
            textSize = 12f
            isChecked = prefs.enabled
            thumbTintList = ColorStateList.valueOf(GlassUi.TEXT_PRIMARY)
            trackTintList = ColorStateList.valueOf(Color.argb(120, 226, 185, 111))
            setPadding(GlassUi.dp(context, 12f).toInt(), 0, 0, 0)
            setOnCheckedChangeListener { _, checked ->
                prefs.enabled = checked
                notifyOverlayRefresh()
            }
        }

        val bubbleSwitch = Switch(this).apply {
            text = getString(R.string.overlay_bubble)
            setTextColor(GlassUi.TEXT_PRIMARY)
            textSize = 12f
            isChecked = prefs.showMiniBubble
            thumbTintList = ColorStateList.valueOf(GlassUi.TEXT_PRIMARY)
            trackTintList = ColorStateList.valueOf(Color.argb(90, 255, 255, 255))
            setPadding(GlassUi.dp(context, 12f).toInt(), 0, 0, 0)
            setOnCheckedChangeListener { _, checked ->
                prefs.showMiniBubble = checked
                notifyOverlayRefresh()
            }
        }

        val overlayBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassCard(this@MainActivity, radiusDp = 16f, fillAlpha = 14)
            setPadding(padH, padV, padH, padV)
            addView(overlayBtn)
            addView(enabledSwitch)
            addView(bubbleSwitch)
            addView(opacityLabel)
            addView(opacityBar, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(pillButton(R.string.overlay_perm_usage) {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            })
        }

        val gap = GlassUi.dp(this, 8f).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.ambientBackground()
            setPadding(gap * 2, gap, gap * 2, gap)
            addView(topBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = gap })
            addView(table, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(overlayBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = gap })
        }
        keepClearOfSystemBars(root)
        setContentView(root)

        savedInstanceState?.getFloatArray(LAYOUT)?.let { table.restoreLayout(it) }
            ?: table.reset()
    }

    override fun onResume() {
        super.onResume()
        refreshOverlayButton()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putFloatArray(LAYOUT, table.saveLayout())
    }

    private fun refreshOverlayButton() {
        val running = OverlayService.isRunning
        overlayBtn.setText(if (running) R.string.overlay_stop else R.string.overlay_start)
        overlayBtn.setTextColor(if (running) Color.rgb(18, 12, 12) else Color.rgb(16, 14, 10))
        overlayBtn.background = GlassUi.glassPill(this, primary = !running, danger = running)
    }

    private fun toggleOverlayService() {
        if (OverlayService.isRunning) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))
            refreshOverlayButton()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, R.string.overlay_perm_draw, Toast.LENGTH_SHORT).show()
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")),
            )
            return
        }
        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(projectionManager.createScreenCaptureIntent(), REQ_MEDIA_PROJECTION)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_MEDIA_PROJECTION && resultCode == RESULT_OK && data != null) {
            val intent = Intent(this, OverlayService::class.java).apply {
                putExtra(OverlayService.EXTRA_RESULT_CODE, resultCode)
                putExtra(OverlayService.EXTRA_RESULT_DATA, data)
            }
            startForegroundService(intent)
            overlayBtn.setText(R.string.overlay_stop)
            overlayBtn.setTextColor(Color.rgb(18, 12, 12))
            overlayBtn.background = GlassUi.glassPill(this, danger = true)
        }
    }

    private fun notifyOverlayRefresh() {
        if (OverlayService.isRunning) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_REFRESH))
        }
    }

    private fun pillButton(
        label: Int,
        primary: Boolean = false,
        danger: Boolean = false,
        onClick: () -> Unit,
    ) = Button(this).apply {
        setText(label)
        isAllCaps = false
        textSize = 12f
        val filled = primary || danger
        setTextColor(if (filled) Color.rgb(16, 14, 10) else GlassUi.TEXT_PRIMARY)
        typeface = Typeface.create(Typeface.DEFAULT, if (filled) Typeface.BOLD else Typeface.NORMAL)
        background = GlassUi.glassPill(context, primary = primary, danger = danger)
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        val ph = GlassUi.dp(context, 13f).toInt()
        val pv = GlassUi.dp(context, 7f).toInt()
        setPadding(ph, pv, ph, pv)
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            leftMargin = GlassUi.dp(context, 6f).toInt()
        }
        setOnClickListener { onClick() }
    }

    private fun keepClearOfSystemBars(root: LinearLayout) {
        val basePadH = GlassUi.dp(this, 12f).toInt()
        val basePadV = GlassUi.dp(this, 8f).toInt()
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val safe = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
                )
                view.setPadding(
                    safe.left + basePadH,
                    safe.top + basePadV,
                    safe.right + basePadH,
                    safe.bottom + basePadV,
                )
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    insets.systemWindowInsetLeft + basePadH,
                    insets.systemWindowInsetTop + basePadV,
                    insets.systemWindowInsetRight + basePadH,
                    insets.systemWindowInsetBottom + basePadV,
                )
            }
            insets
        }
    }

    private fun requestTile() {
        if (Build.VERSION.SDK_INT < 33) return
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, OpenTileService::class.java),
            getString(R.string.app_name),
            Icon.createWithResource(this, R.drawable.ic_tile),
            mainExecutor,
        ) { result ->
            if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                Toast.makeText(this, R.string.tile_already_added, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private companion object {
        const val LAYOUT = "layout"
        const val REQ_MEDIA_PROJECTION = 8001
    }
}
