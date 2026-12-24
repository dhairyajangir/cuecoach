package com.cuecoach

import android.app.Activity
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = OverlayPrefs(this)

        val info = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            maxLines = 2
            setPadding(24, 0, 24, 0)
        }
        table = TableView(this)
        table.onShotChanged = { info.text = it }

        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(info, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(button(R.string.next_shot) { table.nextShot() })
            addView(button(R.string.add_ball) { table.addBall() })
            addView(button(R.string.reset) { table.reset() })
            if (Build.VERSION.SDK_INT >= 33) addView(button(R.string.add_tile) { requestTile() })
        }

        overlayBtn = button(if (OverlayService.isRunning) R.string.overlay_stop else R.string.overlay_start) {
            toggleOverlayService()
        }

        val opacityLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            text = "${getString(R.string.overlay_opacity)} ${(prefs.opacity * 100).toInt()}%"
            setPadding(16, 0, 8, 0)
        }

        val opacityBar = SeekBar(this).apply {
            max = 90
            progress = ((prefs.opacity - 0.1f) * 100f).toInt().coerceIn(0, 90)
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
            setTextColor(Color.WHITE)
            isChecked = prefs.enabled
            setOnCheckedChangeListener { _, checked ->
                prefs.enabled = checked
                notifyOverlayRefresh()
            }
        }

        val bubbleSwitch = Switch(this).apply {
            text = getString(R.string.overlay_bubble)
            setTextColor(Color.WHITE)
            isChecked = prefs.showMiniBubble
            setPadding(16, 0, 0, 0)
            setOnCheckedChangeListener { _, checked ->
                prefs.showMiniBubble = checked
                notifyOverlayRefresh()
            }
        }

        val overlayBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(16, 4, 16, 4)
            addView(overlayBtn)
            addView(enabledSwitch)
            addView(bubbleSwitch)
            addView(opacityLabel)
            addView(opacityBar, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(button(R.string.overlay_perm_usage) {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            })
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(24, 32, 52))
            addView(bar, MATCH_PARENT, WRAP_CONTENT)
            addView(overlayBar, MATCH_PARENT, WRAP_CONTENT)
            addView(table, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        keepClearOfSystemBars(root)
        setContentView(root)

        savedInstanceState?.getFloatArray(LAYOUT)?.let { table.restoreLayout(it) }
            ?: table.reset()
    }

    override fun onResume() {
        super.onResume()
        overlayBtn.setText(if (OverlayService.isRunning) R.string.overlay_stop else R.string.overlay_start)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putFloatArray(LAYOUT, table.saveLayout())
    }

    private fun toggleOverlayService() {
        if (OverlayService.isRunning) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))
            overlayBtn.setText(R.string.overlay_start)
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
        }
    }

    private fun notifyOverlayRefresh() {
        if (OverlayService.isRunning) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_REFRESH))
        }
    }

    private fun button(label: Int, onClick: () -> Unit) = Button(this).apply {
        setText(label)
        setOnClickListener { onClick() }
    }

    private fun keepClearOfSystemBars(root: LinearLayout) {
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val safe = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
                )
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom,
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
