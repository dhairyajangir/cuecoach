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
    private lateinit var tierChip: TextView
    private lateinit var confidenceChip: TextView
    private lateinit var infoText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = OverlayPrefs(this)

        val padH = GlassUi.dp(this, 12f).toInt()
        val padV = GlassUi.dp(this, 6f).toInt()

        tierChip = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
            setPadding(GlassUi.dp(context, 10f).toInt(), GlassUi.dp(context, 4f).toInt(), GlassUi.dp(context, 10f).toInt(), GlassUi.dp(context, 4f).toInt())
        }

        confidenceChip = TextView(this).apply {
            setTextColor(GlassUi.TEXT_PRIMARY)
            textSize = 12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(GlassUi.dp(context, 8f).toInt(), 0, GlassUi.dp(context, 8f).toInt(), 0)
        }

        infoText = TextView(this).apply {
            setTextColor(GlassUi.TEXT_PRIMARY)
            textSize = 13f
            maxLines = 2
            setPadding(GlassUi.dp(context, 6f).toInt(), 0, GlassUi.dp(context, 10f).toInt(), 0)
        }

        table = TableView(this)
        table.onShotUpdated = { status ->
            infoText.text = status.message
            if (status.tier != null) {
                val (bg, fg) = GlassUi.tierBadge(this, status.tier)
                tierChip.text = status.tier
                tierChip.background = bg
                tierChip.setTextColor(fg)
                tierChip.visibility = TextView.VISIBLE
                confidenceChip.text = "${status.confidence}%"
                confidenceChip.visibility = TextView.VISIBLE
            } else {
                tierChip.visibility = TextView.GONE
                confidenceChip.visibility = TextView.GONE
            }
        }

        val topBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassCard(this@MainActivity, radiusDp = 16f, fillAlpha = 42)
            setPadding(padH, padV, padH, padV)
            addView(tierChip)
            addView(confidenceChip)
            addView(infoText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(pillButton(R.string.next_shot) { table.nextShot() })
            addView(pillButton(R.string.add_ball) { table.addBall() })
            addView(pillButton(R.string.reset) { table.reset() })
            if (Build.VERSION.SDK_INT >= 33) addView(pillButton(R.string.add_tile) { requestTile() })
        }

        overlayBtn = pillButton(
            if (OverlayService.isRunning) R.string.overlay_stop else R.string.overlay_start,
            accentColor = if (OverlayService.isRunning) GlassUi.ACCENT_CORAL else GlassUi.ACCENT_EMERALD,
        ) {
            toggleOverlayService()
        }

        val opacityLabel = TextView(this).apply {
            setTextColor(GlassUi.TEXT_MUTED)
            textSize = 12f
            typeface = Typeface.MONOSPACE
            text = "${getString(R.string.overlay_opacity)} ${(prefs.opacity * 100).toInt()}%"
            setPadding(GlassUi.dp(context, 12f).toInt(), 0, GlassUi.dp(context, 6f).toInt(), 0)
        }

        val opacityBar = SeekBar(this).apply {
            max = 90
            progress = ((prefs.opacity - 0.1f) * 100f).toInt().coerceIn(0, 90)
            progressTintList = ColorStateList.valueOf(GlassUi.ACCENT_CYAN)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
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
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            trackTintList = ColorStateList.valueOf(Color.argb(140, 56, 232, 255))
            setPadding(GlassUi.dp(context, 10f).toInt(), 0, 0, 0)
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
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            trackTintList = ColorStateList.valueOf(Color.argb(140, 52, 211, 153))
            setPadding(GlassUi.dp(context, 10f).toInt(), 0, 0, 0)
            setOnCheckedChangeListener { _, checked ->
                prefs.showMiniBubble = checked
                notifyOverlayRefresh()
            }
        }

        val overlayBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassCard(this@MainActivity, radiusDp = 16f, fillAlpha = 34)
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

        val gap = GlassUi.dp(this, 6f).toInt()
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
        overlayBtn.background = GlassUi.glassPill(
            this,
            accentColor = if (running) GlassUi.ACCENT_CORAL else GlassUi.ACCENT_EMERALD,
        )
    }

    private fun toggleOverlayService() {
        if (OverlayService.isRunning) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))
            overlayBtn.setText(R.string.overlay_start)
            overlayBtn.background = GlassUi.glassPill(this, accentColor = GlassUi.ACCENT_EMERALD)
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
            overlayBtn.background = GlassUi.glassPill(this, accentColor = GlassUi.ACCENT_CORAL)
        }
    }

    private fun notifyOverlayRefresh() {
        if (OverlayService.isRunning) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_REFRESH))
        }
    }

    private fun pillButton(label: Int, accentColor: Int? = null, onClick: () -> Unit) = Button(this).apply {
        setText(label)
        isAllCaps = false
        textSize = 12f
        setTextColor(if (accentColor != null) Color.rgb(6, 12, 22) else GlassUi.TEXT_PRIMARY)
        typeface = Typeface.create(Typeface.DEFAULT, if (accentColor != null) Typeface.BOLD else Typeface.NORMAL)
        background = GlassUi.glassPill(context, accentColor)
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        val ph = GlassUi.dp(context, 12f).toInt()
        val pv = GlassUi.dp(context, 7f).toInt()
        setPadding(ph, pv, ph, pv)
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            leftMargin = GlassUi.dp(context, 6f).toInt()
        }
        setOnClickListener { onClick() }
    }

    private fun keepClearOfSystemBars(root: LinearLayout) {
        val basePadH = GlassUi.dp(this, 12f).toInt()
        val basePadV = GlassUi.dp(this, 6f).toInt()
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

    /** Asks Android to offer the Quick Settings tile. Android 13 and later only. */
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
