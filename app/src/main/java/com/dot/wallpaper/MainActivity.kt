package com.dot.wallpaper

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.*

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("dot", 0) }
    private lateinit var layout: LinearLayout
    private lateinit var preview: WallpaperPreviewView
    private lateinit var settingsScroll: ScrollView
    private val sectionViews = linkedMapOf<String, TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderSettings()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun heading(value: String) {
        val header = TextView(this).apply {
            text = value
            textSize = 17f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.rgb(90, 174, 194))
            setPadding(0, dp(20), 0, dp(8))
        }
        layout.addView(header)
        sectionViews[value] = header
    }

    private fun note(value: String) {
        layout.addView(TextView(this).apply {
            text = value
            textSize = 13f
            setPadding(0, dp(4), 0, dp(8))
        })
    }

    private fun button(value: String, action: () -> Unit) {
        layout.addView(Button(this).apply {
            text = value
            setOnClickListener { action() }
        })
    }

    private fun toggle(title: String, key: String, default: Boolean = true) {
        layout.addView(Switch(this).apply {
            text = title
            isChecked = prefs.getBoolean(key, default)
            setPadding(0, dp(7), 0, dp(7))
            setOnCheckedChangeListener { _, value -> prefs.edit().putBoolean(key, value).apply() }
        })
    }

    private fun slider(title: String, key: String, low: Int, high: Int, default: Int, step: Int = 1, suffix: String = "") {
        val value = prefs.getInt(key, default).coerceIn(low, high)
        val label = TextView(this).apply { text = "$title: $value$suffix" }
        layout.addView(label)
        layout.addView(SeekBar(this).apply {
            max = (high - low) / step
            progress = (value - low) / step
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val next = low + progress * step
                    label.text = "$title: $next$suffix"
                    if (fromUser) prefs.edit().putInt(key, next).apply()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        })
    }

    private fun choice(title: String, key: String, options: Array<String>, default: String) {
        val control = Button(this).apply { text = "$title: " + prefs.getString(key, default) }
        layout.addView(control)
        control.setOnClickListener {
            val index = options.indexOf(prefs.getString(key, default))
            AlertDialog.Builder(this).setTitle(title)
                .setSingleChoiceItems(options, index) { dialog, position ->
                    prefs.edit().putString(key, options[position]).apply()
                    dialog.dismiss()
                    control.text = "$title: " + options[position]
                }.setNegativeButton("Cancel", null).show()
        }
    }

    private fun color(title: String, key: String, default: Int) {
        val value = String.format("#%06X", prefs.getInt(key, default) and 0xFFFFFF)
        val control = Button(this).apply { text = "$title: $value" }
        layout.addView(control)
        control.setOnClickListener {
            val input = EditText(this).apply { setSingleLine(true); setText(String.format("#%06X", prefs.getInt(key, default) and 0xFFFFFF)) }
            val dialog = AlertDialog.Builder(this).setTitle(title)
                .setMessage("Enter a color as #RRGGBB.")
                .setView(input).setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null).create()
            dialog.setOnShowListener {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val raw = input.text.toString().trim()
                    if (!raw.matches(Regex("#[0-9a-fA-F]{6}"))) input.error = "Use #RRGGBB"
                    else {
                        prefs.edit().putInt(key, Color.parseColor(raw)).apply()
                        dialog.dismiss()
                        control.text = "$title: " + raw.uppercase()
                    }
                }
            }
            dialog.show()
        }
    }

    private fun renderSettings() {
        val oldScroll = if (::settingsScroll.isInitialized) settingsScroll.scrollY else 0
        sectionViews.clear()
        layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(28))
        }
        note("Customize below and see the result in the live preview above. Changes save automatically.")
        button("Set live wallpaper") {
            startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                    ComponentName(this, DotWallpaper::class.java)))
        }
        heading("WALLPAPER INTERACTION")
        val mode = TextView(this).apply {
            textSize = 16f
            setPadding(0, dp(8), 0, dp(8))
        }
        layout.addView(mode)
        val options = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        val disabled = RadioButton(this).apply {
            id = android.view.View.generateViewId()
            text = "OFF — Display only"
        }
        val enabled = RadioButton(this).apply {
            id = android.view.View.generateViewId()
            text = "ON — Interactive wallpaper"
        }
        options.addView(disabled)
        options.addView(enabled)
        layout.addView(options)
        val clock = Switch(this).apply {
            text = "Tap clock to switch layouts"
            isChecked = prefs.getBoolean("tap_clock", true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("tap_clock", checked).apply()
            }
        }
        val apps = Switch(this).apply {
            text = "Tap showcased icons to launch apps"
            isChecked = prefs.getBoolean("tap_apps", true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("tap_apps", checked).apply()
            }
        }
        layout.addView(clock)
        layout.addView(apps)
        fun updateInteraction(active: Boolean) {
            mode.text = if (active) "Interaction: ENABLED" else "Interaction: DISABLED"
            clock.isEnabled = active
            apps.isEnabled = active
        }
        val active = prefs.getBoolean("interactive", false)
        options.check(if (active) enabled.id else disabled.id)
        updateInteraction(active)
        options.setOnCheckedChangeListener { _, checkedId ->
            val interactive = checkedId == enabled.id
            prefs.edit().putBoolean("interactive", interactive).apply()
            updateInteraction(interactive)
        }
        note("Applies immediately to the home-screen wallpaper. Android and your launcher must allow wallpaper touch events and app launches.")
        choice("App icon style", "icon_style", arrayOf("Dotted", "Solid"), "Dotted")

        heading("01 / LAYOUT")
        toggle("Secondary dashboard", "dashboard", false)
        slider("Dashboard scale", "rail_scale", 55, 100, 90, 5, "%")
        slider("Dashboard horizontal offset", "rail_x", -10, 260, 0, 5)
        slider("Dashboard vertical offset", "rail_y", -20, 100, 0, 5)
        slider("Clock size", "clock_size", 60, 110, 100, 5, "%")
        slider("Text size", "font_size", 75, 125, 100, 5, "%")
        toggle("Dot-matrix lettering", "pixel_font")
        toggle("Hollow inactive clock pixels", "clock_outlines")
        toggle("Round clock pixels", "round_clock", false)
        toggle("Round progress dots", "round_dots")

        heading("02 / COLORS")
        color("Primary text and icons", "text_color", Color.rgb(235, 235, 235))
        color("Notification / red accent", "accent_color", Color.rgb(190, 62, 67))
        color("Secondary / cyan accent", "secondary_color", Color.rgb(90, 174, 194))

        heading("03 / DASHBOARD MODULES")
        listOf("clock" to "Clock", "alarm" to "Next alarm", "battery" to "Battery",
            "system" to "Sound and screen metrics", "connection" to "Connection",
            "weather" to "Weather and sunset", "steps" to "Steps",
            "date" to "Calendar date", "music" to "Music metadata",
            "footer" to "Uptime and device model").forEach { (key, title) ->
            toggle(title, "show_$key")
        }
        val city = EditText(this).apply {
            hint = "Weather city"
            setSingleLine(true)
            setText(prefs.getString("city", ""))
        }
        layout.addView(city)
        button("Save weather location") {
            prefs.edit().putString("city", city.text.toString().trim()).apply()
            Toast.makeText(this, "Location saved", Toast.LENGTH_SHORT).show()
        }
        slider("Daily step goal", "step_goal", 1000, 30000, 10000, 500)
        button("Enable step counter") {
            if (Build.VERSION.SDK_INT >= 29) requestPermissions(arrayOf(Manifest.permission.ACTIVITY_RECOGNITION), 42)
            else Toast.makeText(this, "Step sensor enabled if supported", Toast.LENGTH_SHORT).show()
        }

        heading("04 / APP SHOWCASE")
        toggle("Show app symbols", "show_apps")
        button("Choose showcased apps (up to five)") { chooseApps() }
        button("Reorder showcased apps") { reorderApps() }
        slider("Row vertical position", "showcase_y", 550, 780, 762, 2)
        slider("Row width", "showcase_width", 180, 400, 390, 10)
        slider("Icon size", "icon_size", 18, 42, 31)
        toggle("Notification dots", "show_dots")
        toggle("Notification counts", "show_counts")
        toggle("Colored count bars", "count_bar")
        toggle("Use app names instead of UNREAD / MISSED", "app_names", false)
        note("Counts are active Android notification entries, not verified unread messages or missed calls. No message content is shown.")
        button("Enable music and notification access") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        heading("05 / ANIMATIONS")
        toggle("Unlock and layout initialization", "boot_animation")
        slider("Initialization duration", "boot_ms", 400, 6000, 2400, 200, " ms")
        toggle("Notification animations", "notification_animation")
        choice("Notification effect", "notification_style", arrayOf("Sweep", "Pulse", "Bar"), "Sweep")
        slider("Notification duration", "notification_ms", 400, 6000, 2400, 200, " ms")
        button("Test notification animation") {
            preview.testNotification()
        }
        button("Replay unlock animation") { preview.replayInitialization() }
        button("Reset appearance defaults") {
            AlertDialog.Builder(this).setTitle("Reset appearance?")
                .setMessage("Keeps the city and selected apps.")
                .setPositiveButton("Reset") { _, _ ->
                    val editor = prefs.edit()
                    prefs.all.keys.filter {
                        it.startsWith("show_") || it in setOf("dashboard", "rail_scale", "rail_x", "rail_y",
                            "clock_size", "font_size", "pixel_font", "clock_outlines", "round_clock", "round_dots",
                            "text_color", "accent_color", "secondary_color", "step_goal", "showcase_y",
                            "showcase_width", "icon_size", "count_bar", "app_names", "boot_animation",
                            "boot_ms", "notification_animation", "notification_style", "notification_ms",
                            "icon_style", "interactive", "tap_clock", "tap_apps")
                    }.forEach { editor.remove(it) }
                    editor.apply()
                    renderSettings()
                }.setNegativeButton("Cancel", null).show()
        }
        settingsScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(layout)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(17, 17, 17))
        }
        val title = TextView(this).apply {
            val version = packageManager.getPackageInfo(packageName, 0).versionName
            text = "DOT / LIVE EDITOR    v$version"
            textSize = 16f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }
        root.addView(title)
        preview = WallpaperPreviewView(this)
        val height = (resources.displayMetrics.heightPixels * .34f).toInt()
            .coerceIn(dp(150), dp(310))
        root.addView(preview, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, height
        ))
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        fun quickAction(label: String, action: () -> Unit) {
            actions.addView(Button(this).apply {
                text = label
                textSize = 11f
                isAllCaps = false
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        quickAction("Expand") { openFullPreview() }
        quickAction("Replay unlock") { preview.replayInitialization() }
        quickAction("Test alert") { preview.testNotification() }
        root.addView(actions)
        val navigation = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        sectionViews.forEach { (name, header) ->
            navigation.addView(Button(this).apply {
                text = name.substringAfter(" / ").lowercase().replaceFirstChar { it.uppercase() }
                textSize = 11f
                isAllCaps = false
                setOnClickListener { settingsScroll.smoothScrollTo(0, header.top) }
            })
        }
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(navigation)
        })
        root.addView(settingsScroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
        settingsScroll.post { settingsScroll.scrollTo(0, oldScroll) }
    }

    private fun openFullPreview() {
        val full = WallpaperPreviewView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(full, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ))
            val buttons = LinearLayout(this@MainActivity)
            listOf("Replay unlock" to { full.replayInitialization() },
                "Test alert" to { full.testNotification() }).forEach { (label, action) ->
                buttons.addView(Button(this@MainActivity).apply {
                    text = label
                    setOnClickListener { action() }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            addView(buttons)
        }
        val dialog = AlertDialog.Builder(this).setTitle("Wallpaper preview")
            .setView(content).setPositiveButton("Close", null).create()
        dialog.show()
        dialog.window?.setLayout(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            (resources.displayMetrics.heightPixels * .92f).toInt()
        )
    }

    private fun selection() = prefs.getString("showcase", "").orEmpty().split(",")
        .filter { it.isNotBlank() }.toMutableList()

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }

    private fun chooseApps() {
        val apps = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        val selected = selection().filter { pkg -> apps.any { it.activityInfo.packageName == pkg } }.toMutableList()
        val labels = apps.map { it.loadLabel(packageManager).toString() }.toTypedArray()
        val checked = BooleanArray(apps.size) { apps[it].activityInfo.packageName in selected }
        AlertDialog.Builder(this).setTitle("Showcase up to five apps")
            .setMultiChoiceItems(labels, checked) { dialog, index, enabled ->
                val pkg = apps[index].activityInfo.packageName
                if (enabled && pkg !in selected) {
                    if (selected.size >= 5) {
                        (dialog as AlertDialog).listView.setItemChecked(index, false)
                        Toast.makeText(this, "Choose up to five apps", Toast.LENGTH_SHORT).show()
                    } else selected.add(pkg)
                } else if (!enabled) selected.remove(pkg)
            }.setPositiveButton("Save") { _, _ ->
                prefs.edit().putString("showcase", selected.joinToString(",")).apply()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun reorderApps() {
        val selected = selection()
        if (selected.isEmpty()) {
            Toast.makeText(this, "Choose apps first", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this).setTitle("Tap an app to move it to the front")
            .setItems(selected.map { appLabel(it) }.toTypedArray()) { _, index ->
                selected.add(0, selected.removeAt(index))
                prefs.edit().putString("showcase", selected.joinToString(",")).apply()
                reorderApps()
            }.setPositiveButton("Done", null).show()
    }
}
