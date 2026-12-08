package com.dot.wallpaper

import android.Manifest
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import org.json.JSONArray
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

private val Ink = Color(0xFF080808)
private val Panel = Color(0xFF18191B)
private val Line = Color(0xFF303236)
private val Muted = Color(0xFF9B9EA4)
private val Red = Color(0xFFFF6168)
private val Cyan = Color(0xFF83CAD5)
private val White = Color(0xFFF2F2F2)

private val EditorColors = darkColorScheme(
    primary = Red, onPrimary = Ink, secondary = Cyan,
    background = Ink, onBackground = White,
    surface = Panel, onSurface = White, onSurfaceVariant = Muted,
    outline = Line, surfaceVariant = Color(0xFF232528)
)

private data class AppChoice(val pkg: String, val name: String)
private data class ColorChoice(val title: String, val key: String, val default: Int)
private val palette = listOf(
    ColorChoice("Primary text & icons", "text_color", 0xFFEBEBEB.toInt()),
    ColorChoice("Notification accent", "accent_color", 0xFFBE3E43.toInt()),
    ColorChoice("Secondary accent", "secondary_color", 0xFF5AAEC2.toInt())
)

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("dot", 0) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = EditorColors) {
                Editor()
            }
        }
    }

    private fun applyWallpaper() {
        startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(this, DotWallpaper::class.java)))
    }

    private fun installedApps(): List<AppChoice> =
        packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != packageName }
            .map { AppChoice(it.activityInfo.packageName, it.loadLabel(packageManager).toString()) }
            .sortedBy { it.name.lowercase() }

    private fun appName(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg.substringAfterLast('.') }

    private fun resetAppearance(prefs: SharedPreferences) {
        val keys = setOf("dashboard", "clock_info", "tap_weather", "rail_scale", "rail_x", "rail_y",
            "clock_size", "font_size", "pixel_font", "clock_outlines", "round_clock",
            "round_dots", "text_color", "accent_color", "secondary_color", "step_goal",
            "showcase_y", "showcase_width", "icon_size", "count_bar", "app_names",
            "boot_animation", "boot_ms", "notification_animation", "notification_style",
            "notification_ms", "icon_style", "interactive", "tap_clock", "tap_apps", "pin_app_row", "rail_side", "weather_side", "weather_scale", "weather_x", "weather_y", "weather_icon_animation",
            "photo_enabled", "photo_x", "photo_y", "photo_width", "photo_height", "photo_radius", "photo_interval", "photo_fit", "photo_border", "photo_grayscale", "photo_auto_side")
        val edit = prefs.edit()
        prefs.all.keys.filter { it.startsWith("show_") || it in keys }.forEach { edit.remove(it) }
        edit.apply()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Editor() {
        var lockProfile by rememberSaveable { mutableStateOf(false) }
        val prefs = remember(lockProfile) { ScreenProfile.preferences(this@MainActivity, lockProfile) }
        // A preference snapshot also reflects changes made by the wallpaper service.
        var values by remember(prefs) { mutableStateOf(prefs.all.toMap()) }
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                values = prefs.all.toMap()
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            values = prefs.all.toMap()
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        fun bool(key: String, default: Boolean = true) = values[key] as? Boolean ?: default
        fun int(key: String, default: Int) = values[key] as? Int ?: default
        fun str(key: String, default: String) = values[key] as? String ?: default
        fun put(key: String, value: Any) {
            val edit = prefs.edit()
            when (value) {
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is String -> edit.putString(key, value)
            }
            edit.apply()
            values = prefs.all.toMap()
        }

        var photoTargetLock by rememberSaveable { mutableStateOf(false) }
        var importingPhotos by remember { mutableStateOf(false) }
        val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) {
                val target = ScreenProfile.preferences(this@MainActivity, photoTargetLock)
                importingPhotos = true
                // Keep the read grants while the selected documents are copied.
                uris.take(20).forEach { uri ->
                    try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    catch (_: Exception) {}
                }
                PhotoSlides.importPhotos(this@MainActivity, uris) { files ->
                    uris.take(20).forEach { uri ->
                        try { contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                        catch (_: Exception) {}
                    }
                    if (files.isNotEmpty()) {
                        val old = PhotoSlides.names(target)
                        target.edit().putString("photo_files", JSONArray(files).toString())
                            .putBoolean("photo_enabled", true).apply()
                        PhotoSlides.remove(this@MainActivity, old)
                    }
                    importingPhotos = false
                    Toast.makeText(this@MainActivity,
                        if (files.isEmpty()) "No readable images imported" else "${files.size} photos imported",
                        Toast.LENGTH_SHORT).show()
                }
            }
        }
        val tabs = if (lockProfile) listOf("Layout", "Style", "Modules", "Photos")
            else listOf("Layout", "Style", "Modules", "Apps", "Photos", "Effects", "Interaction")
        var tab by rememberSaveable { mutableStateOf("Layout") }
        var sheet by rememberSaveable { mutableStateOf("") }
        var expanded by rememberSaveable { mutableStateOf(false) }
        val editorPrefs = remember { getSharedPreferences("dot_editor", 0) }
        var showPreview by rememberSaveable { mutableStateOf(editorPrefs.getBoolean("show_preview", true)) }
        var fullEffect by remember { mutableStateOf("") }
        fun togglePreview() {
            showPreview = !showPreview
            editorPrefs.edit().putBoolean("show_preview", showPreview).apply()
        }
        var reset by rememberSaveable { mutableStateOf(false) }
        var applyDialog by rememberSaveable { mutableStateOf(false) }
        val preview = remember { arrayOfNulls<WallpaperPreviewView>(1) }
        fun runEffect(effect: String) {
            if (showPreview && preview[0] != null) {
                if (effect == "replay") preview[0]?.replayInitialization() else preview[0]?.testNotification()
            } else {
                fullEffect = effect
                expanded = true
            }
        }
        val selected = str("showcase", "").split(",").filter { it.isNotBlank() }.take(5)
        val version = remember { packageManager.getPackageInfo(packageName, 0).versionName ?: "" }

        @Composable fun Toggle(title: String, key: String, default: Boolean = true, enabled: Boolean = true) {
            val initial = if (key.startsWith("show_") && lockProfile) ScreenProfile.visibleByDefault(key.removePrefix("show_"), true) else default
            SettingToggle(title, bool(key, initial), enabled) { put(key, it) }
        }
        @Composable fun Range(title: String, key: String, low: Int, high: Int, default: Int,
                              step: Int = 1, suffix: String = "") {
            SettingSlider(title, int(key, default), low, high, step, suffix) { put(key, it) }
        }

        Surface(color = Ink, modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                val previewHeight = (maxHeight * .20f).coerceIn(72.dp, 148.dp)
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("D O T", fontFamily = FontFamily.Monospace,
                                fontSize = 24.sp, fontWeight = FontWeight.Bold, color = White)
                            Text("LIVE WALLPAPER STUDIO", fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp, color = Muted, letterSpacing = 1.sp)
                        }
                        Button(onClick = { applyDialog = true }, shape = RoundedCornerShape(50)) {
                            Text("Apply", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Segments(listOf("Home screen", "Lock screen"), if (lockProfile) "Lock screen" else "Home screen") {
                        lockProfile = it == "Lock screen"
                        tab = "Layout"
                        sheet = ""
                        expanded = false
                        reset = false
                    }
                    Spacer(Modifier.height(8.dp))
                    Card(shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = Panel),
                        border = BorderStroke(1.dp, Line)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).background(Cyan, RoundedCornerShape(50)))
                            Spacer(Modifier.width(7.dp))
                            Text(if (lockProfile) "Lock preview" else "Home preview",
                                color = White, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f))
                            TextButton(onClick = { togglePreview() }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text(if (showPreview) "Hide" else "Show", fontSize = 14.sp)
                            }
                            TextButton(onClick = { fullEffect = ""; expanded = true },
                                contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text("Expand", fontSize = 14.sp)
                            }
                        }
                        if (showPreview) {
                            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                key(lockProfile) {
                                    AndroidView(factory = { ctx ->
                                        WallpaperPreviewView(ctx, lockProfile).also { preview[0] = it }
                                    }, modifier = Modifier.width(112.dp).height(previewHeight))
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(if (bool("dashboard", false)) "02 / WEATHER" else if (bool("clock_info", false)) "01 / INFORMATION" else "01 / PRIMARY",
                                        color = Cyan, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                    Text("Live changes", color = Muted, fontSize = 13.sp)
                                    if (!lockProfile) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        SmallAction("Replay", Modifier.weight(1f)) { runEffect("replay") }
                                        SmallAction("Alert", Modifier.weight(1f)) { runEffect("alert") }
                                    }
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Saved automatically", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.weight(1f))
                        Text("v$version", color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        tabs.forEach { label ->
                            FilterChip(selected = tab == label, onClick = { tab = label },
                                label = { Text(label, fontSize = 15.sp) }, modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(50),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Red, selectedLabelColor = Ink,
                                    labelColor = Muted))
                        }
                    }
                    key(lockProfile, tab) {
                        Column(Modifier.weight(1f).fillMaxWidth()
                            .verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            when (tab) {
                                "Layout" -> {
                                    Group("01 / Composition", "Arrange the dashboard on your screen.") {
                                        Text("Dashboard", color = White, fontSize = 14.sp)
                                        val weatherMode = bool("dashboard", false)
                                        Segments(listOf("Primary", "Weather"),
                                            if (weatherMode) "Weather" else "Primary") {
                                            put("dashboard", it == "Weather")
                                        }
                                        Text(if (weatherMode) "Detailed weather dashboard" else "Primary dashboard", color = Muted, fontSize = 12.sp)
                                        if (!weatherMode) {
                                            Text("Primary view", color = White, fontSize = 16.sp)
                                            Segments(listOf("Clock", "Information"), if (bool("clock_info", false)) "Information" else "Clock") {
                                                put("clock_info", it == "Information")
                                            }
                                        }
                                        val sideKey = if (weatherMode) "weather_side" else "rail_side"
                                        val xKey = if (weatherMode) "weather_x" else "rail_x"
                                        val yKey = if (weatherMode) "weather_y" else "rail_y"
                                        Range("Dashboard scale", if (weatherMode) "weather_scale" else "rail_scale", 55, if (weatherMode) 120 else 100, 90, 5, "%")
                                        Text("Dashboard side", color = White, fontSize = 14.sp)
                                        Segments(listOf("Left", "Right"), str(sideKey, if (weatherMode) "Right" else "Left")) { side ->
                                            put(sideKey, side)
                                            put(xKey, 0)
                                        }
                                        Range("Horizontal offset", xKey, -260, 260, 0, 5)
                                        Range("Vertical offset", yKey, -20, if (lockProfile) 350 else 220,
                                            ScreenProfile.verticalOffset(lockProfile), 5)
                                        if (weatherMode) Toggle("Subtle weather icon animation", "weather_icon_animation")
                                        if (weatherMode) Text("Tap the weather dashboard to return to your previous Primary view. Set the weather city in Home screen → Modules.", color = Muted, fontSize = 12.sp)
                                        if (lockProfile) Text("App icons, notification counts and touch actions are always hidden here. Adjust the position to avoid the Android clock.", color = Muted, fontSize = 12.sp)
                                    }
                                    Group("02 / Clock & type") {
                                        if (!bool("dashboard", false)) Range("Clock size", "clock_size", 60, 110, 100, 5, "%")
                                        Range("Text size", "font_size", 75, 125, 100, 5, "%")
                                        Toggle("Dot-matrix lettering", "pixel_font")
                                        Toggle("Hollow inactive pixels", "clock_outlines")
                                        Toggle("Round clock pixels", "round_clock", false)
                                        Toggle("Round progress dots", "round_dots")
                                    }
                                    if (lockProfile) Group("03 / Lock screen destination", "Android controls which wallpaper is installed. This setting only controls DOT when Android shares the same live wallpaper between both screens.") {
                                        Toggle("Enable DOT lock-screen content", "shared_lock_enabled", false)
                                        Text("Off: DOT hides its content on the lock screen, even if Android assigns DOT to both destinations.", color = Muted, fontSize = 12.sp)
                                    }
                                    if (lockProfile) Group("04 / Lock screen reset") {
                                        SmallAction("Reset lock screen appearance") { reset = true }
                                    }
                                }
                                "Style" -> {
                                    Group("01 / Palette", "Tap a swatch to customize its color.") {
                                        palette.forEach { item ->
                                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                                .clickable { sheet = item.key }.padding(vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically) {
                                                Box(Modifier.size(36.dp).background(Color(int(item.key, item.default)),
                                                    RoundedCornerShape(10.dp)).border(1.dp, Line, RoundedCornerShape(10.dp)))
                                                Spacer(Modifier.width(12.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(item.title, color = White, fontSize = 14.sp)
                                                    Text(hex(int(item.key, item.default)), color = Muted,
                                                        fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                                }
                                                Text("Edit", color = Cyan, fontSize = 13.sp)
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            SmallAction("Original", Modifier.weight(1f)) {
                                                palette.forEach { put(it.key, it.default) }
                                            }
                                            SmallAction("Monochrome", Modifier.weight(1f)) {
                                                palette.forEach { put(it.key, 0xFFE7E7E7.toInt()) }
                                            }
                                        }
                                    }
                                    if (!lockProfile) Group("02 / Icon treatment") {
                                        Segments(listOf("Dotted", "Solid"), str("icon_style", "Dotted")) {
                                            put("icon_style", it)
                                        }
                                    }
                                }
                                "Modules" -> {
                                    Group("01 / Dashboard modules", if (lockProfile) "Independent lock-screen modules. Hidden sections collapse automatically." else "Hidden dashboard modules collapse automatically. The app row stays at the bottom by default.") {
                                        listOf("clock" to "Clock", "alarm" to "Next alarm",
                                            "battery" to "Battery", "system" to "Sound & screen",
                                            "connection" to "Connection", "weather" to "Weather & sunset",
                                            "steps" to "Steps", "date" to "Calendar date",
                                            "music" to "Music metadata", "footer" to "Uptime & device"
                                        ).forEach { (key, title) -> Toggle(title, "show_$key") }
                                    }
                                    if (lockProfile) Group("02 / Data sources") {
                                        Text("Weather city and step goal are shared with your home profile. Change them in Home screen → Modules.", color = Muted, fontSize = 12.sp)
                                    }
                                    if (!lockProfile) Group("02 / Data sources") {
                                        var city by remember { mutableStateOf(str("city", "")) }
                                        OutlinedTextField(city, { city = it }, label = { Text("Weather city") },
                                            singleLine = true, modifier = Modifier.fillMaxWidth())
                                        SmallAction("Save weather location") {
                                            put("city", city.trim())
                                            Toast.makeText(this@MainActivity, "Location saved", Toast.LENGTH_SHORT).show()
                                        }
                                        Range("Daily step goal", "step_goal", 1000, 30000, 10000, 500)
                                        SmallAction("Enable step counter") {
                                            if (Build.VERSION.SDK_INT >= 29)
                                                requestPermissions(arrayOf(Manifest.permission.ACTIVITY_RECOGNITION), 42)
                                            else Toast.makeText(this@MainActivity, "Sensor required", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                                "Apps" -> {
                                    Group("01 / App showcase", "Up to five apps, in your preferred order.") {
                                        Toggle("Show app symbols", "show_apps")
                                        selected.forEachIndexed { index, pkg ->
                                            Row(verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.fillMaxWidth()) {
                                                Text((index + 1).toString().padStart(2, '0'),
                                                    fontFamily = FontFamily.Monospace, color = Cyan)
                                                Spacer(Modifier.width(10.dp))
                                                Text(appName(pkg), Modifier.weight(1f), maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis)
                                                TextButton(enabled = index > 0, onClick = {
                                                    val next = selected.toMutableList()
                                                    next.add(index - 1, next.removeAt(index))
                                                    put("showcase", next.joinToString(","))
                                                }) { Text("↑") }
                                                TextButton(enabled = index < selected.lastIndex, onClick = {
                                                    val next = selected.toMutableList()
                                                    next.add(index + 1, next.removeAt(index))
                                                    put("showcase", next.joinToString(","))
                                                }) { Text("↓") }
                                            }
                                        }
                                        SmallAction("Choose apps  •  ${selected.size}/5") { sheet = "apps" }
                                        Segments(listOf("Dotted", "Solid"), str("icon_style", "Dotted")) {
                                            put("icon_style", it)
                                        }
                                        Range("Icon size", "icon_size", 18, 42, 31)
                                        Toggle("Keep app row fixed at bottom", "pin_app_row", true)
                                        Range("Row base position", "showcase_y", 550, 780, 762, 2)
                                        Range("Row width", "showcase_width", 180, 400, 390, 10)
                                    }
                                    Group("02 / Notification display") {
                                        Toggle("Notification dots", "show_dots")
                                        Toggle("Notification counts", "show_counts")
                                        Toggle("Colored count bars", "count_bar")
                                        Toggle("Use app names as captions", "app_names", false)
                                        Text("Counts represent active Android notifications, not verified unread messages.",
                                            color = Muted, fontSize = 12.sp)
                                        SmallAction("Enable music & notification access") {
                                            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                        }
                                    }
                                }
                                "Photos" -> {
                                    Group("01 / Photo slideshow", "Select up to 20 images. They stay on this device.") {
                                        val count = PhotoSlides.names(prefs).size
                                        Toggle("Show photo slideshow", "photo_enabled", false)
                                        Text("$count photos selected", color = Cyan, fontSize = 12.sp)
                                        if (!importingPhotos) {
                                            SmallAction(if (count == 0) "Choose photos" else "Replace photos") {
                                                photoTargetLock = lockProfile
                                                photoPicker.launch(arrayOf("image/*"))
                                            }
                                            if (count > 0) SmallAction("Remove all photos") {
                                                val old = PhotoSlides.names(prefs)
                                                put("photo_files", "[]")
                                                put("photo_enabled", false)
                                                PhotoSlides.remove(this@MainActivity, old)
                                            }
                                        } else Text("Importing photos…", color = Muted, fontSize = 12.sp)
                                        if (lockProfile) Text("Photos selected for this profile are visible while your phone is locked. Use only photos you want displayed publicly.", color = Muted, fontSize = 12.sp)
                                        Range("Change photo every", "photo_interval", 3, 120, 10, 1, " sec")
                                    }
                                    Group("02 / Size & placement", "Auto placement keeps photos on the opposite side of the active dashboard.") {
                                        Toggle("Automatically switch photo side", "photo_auto_side")
                                        if (!bool("photo_auto_side", true)) Range("Horizontal position", "photo_x", 0, 420 - int("photo_width", 128).coerceIn(48, 320), 272, 1)
                                        else Text("Photo size is reduced if necessary to fit beside the dashboard. Turn off auto placement for manual positioning.", color = Muted, fontSize = 13.sp)
                                        Range("Vertical position", "photo_y", 0, 900 - int("photo_height", 128).coerceIn(48, 350), 585, 1)
                                        Range("Width", "photo_width", 48, 320, 128, 4)
                                        Range("Height", "photo_height", 48, 350, 128, 2)
                                        Range("Corner radius", "photo_radius", 0, 40, 12)
                                        Segments(listOf("Crop", "Fit"), str("photo_fit", "Crop")) { put("photo_fit", it) }
                                        Toggle("Accent border", "photo_border")
                                        Text("Photo color", color = White, fontSize = 16.sp)
                                        Segments(listOf("Color", "Black & white"), if (bool("photo_grayscale", false)) "Black & white" else "Color") {
                                            put("photo_grayscale", it == "Black & white")
                                        }
                                        SmallAction("Reset photo placement") {
                                            put("photo_auto_side", true)
                                            put("photo_x", 272); put("photo_y", 585)
                                            put("photo_width", 128); put("photo_height", 128)
                                        }
                                    }
                                }
                                "Effects" -> {
                                    Group("01 / Initialization") {
                                        Toggle("Unlock & layout animation", "boot_animation")
                                        Range("Duration", "boot_ms", 400, 6000, 2400, 200, " ms")
                                        SmallAction("Replay unlock in preview") { runEffect("replay") }
                                    }
                                    Group("02 / Notification motion") {
                                        Toggle("Notification animation", "notification_animation")
                                        Segments(listOf("Sweep", "Pulse", "Bar"), str("notification_style", "Sweep")) {
                                            put("notification_style", it)
                                        }
                                        Range("Duration", "notification_ms", 400, 6000, 2400, 200, " ms")
                                        SmallAction("Test alert in preview") { runEffect("alert") }
                                    }
                                }
                                "Interaction" -> {
                                    Group("01 / Wallpaper interaction", "Choose how DOT responds to taps.") {
                                        val interactive = bool("interactive", false)
                                        Segments(listOf("Display only", "Interactive"),
                                            if (interactive) "Interactive" else "Display only") {
                                            put("interactive", it == "Interactive")
                                        }
                                        Toggle("Tap clock to switch Clock / Information", "tap_clock", enabled = interactive)
                                        Toggle("Tap weather to open / close weather details", "tap_weather", enabled = interactive)
                                        Toggle("Tap icons to launch apps", "tap_apps", enabled = interactive)
                                        Text("Home-screen taps depend on launcher support. Preview never launches apps. Recent Apps and lock-screen guards remain enabled.",
                                            color = Muted, fontSize = 12.sp)
                                    }
                                    Group("02 / Appearance reset") {
                                        SmallAction("Reset appearance defaults") { reset = true }
                                        Text("Keeps your selected apps and weather city.", color = Muted, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (expanded) {
            val full = remember { arrayOfNulls<WallpaperPreviewView>(1) }
            Dialog(onDismissRequest = { expanded = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Surface(color = Ink, shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth(.94f).fillMaxHeight(.94f)) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("WALLPAPER PREVIEW", Modifier.weight(1f), color = Cyan,
                                fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                            TextButton(onClick = { expanded = false }) { Text("Close") }
                        }
                        AndroidView(factory = { ctx -> WallpaperPreviewView(ctx, lockProfile).also { view ->
                            full[0] = view
                            if (fullEffect.isNotEmpty()) {
                                val effect = fullEffect
                                view.post {
                                    if (effect == "replay") view.replayInitialization() else view.testNotification()
                                    fullEffect = ""
                                }
                            }
                        } },
                            modifier = Modifier.weight(1f).fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!lockProfile) {
                                SmallAction("Replay", Modifier.weight(1f)) { full[0]?.replayInitialization() }
                                SmallAction("Test alert", Modifier.weight(1f)) { full[0]?.testNotification() }
                            }
                        }
                    }
                }
            }
        }
        if (sheet.isNotEmpty()) {
            ModalBottomSheet(onDismissRequest = { sheet = "" }, containerColor = Panel) {
                if (sheet == "apps") {
                    val all = remember { installedApps() }
                    var search by remember { mutableStateOf("") }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
                        Text("Choose apps", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("${selected.size} of 5 selected • changes save instantly", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(search, { search = it }, singleLine = true,
                            label = { Text("Search installed apps") }, modifier = Modifier.fillMaxWidth())
                        Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                            all.filter { it.name.contains(search, ignoreCase = true) }.forEach { app ->
                                val checked = app.pkg in selected
                                Row(Modifier.fillMaxWidth().clickable(enabled = checked || selected.size < 5) {
                                    val next = if (checked) selected - app.pkg else selected + app.pkg
                                    put("showcase", next.joinToString(","))
                                }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(app.name, Modifier.weight(1f))
                                    Checkbox(checked, onCheckedChange = null, enabled = checked || selected.size < 5)
                                }
                            }
                        }
                        Button(onClick = { sheet = "" }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
                    }
                } else {
                    val item = palette.firstOrNull { it.key == sheet }
                    if (item != null) ColorPicker(item, int(item.key, item.default),
                        onColor = { put(item.key, it) }, onClose = { sheet = "" })
                }
            }
        }
        if (applyDialog) {
            AlertDialog(onDismissRequest = { applyDialog = false },
                title = { Text("Choose DOT destination") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Choose how DOT behaves when Android shares a wallpaper between screens. Then select the matching destination in Android's wallpaper picker.")
                        Text("Home only disables DOT lock-screen content. Home + lock enables your separate lock profile. Choose the matching destination in Android's wallpaper picker.", color = Muted, fontSize = 13.sp)
                        SmallAction("Home only") {
                            ScreenProfile.preferences(this@MainActivity, true).edit()
                                .putBoolean("shared_lock_enabled", false).apply()
                            applyDialog = false
                            applyWallpaper()
                        }
                        SmallAction("Home + lock screen") {
                            ScreenProfile.preferences(this@MainActivity, true).edit()
                                .putBoolean("shared_lock_enabled", true).apply()
                            applyDialog = false
                            applyWallpaper()
                        }
                        Text("The shared-lock preference is saved when you choose an option, even if you cancel the system picker. Use the lock-screen Layout settings to change it.", color = Muted, fontSize = 12.sp)
                    }
                },
                confirmButton = { TextButton(onClick = { applyDialog = false }) { Text("Cancel") } })
        }

        if (reset) {
            AlertDialog(onDismissRequest = { reset = false }, title = { Text("Reset appearance?") },
                text = { Text(if (lockProfile) "Only lock-screen appearance will be reset." else "Your selected apps and weather city will be kept.") },
                confirmButton = { TextButton(onClick = {
                    resetAppearance(prefs)
                    values = prefs.all.toMap()
                    reset = false
                }) { Text("Reset") } },
                dismissButton = { TextButton(onClick = { reset = false }) { Text("Cancel") } })
        }
    }
}

private fun hex(value: Int) = String.format("#%06X", value and 0xFFFFFF)

@Composable
private fun Group(title: String, description: String = "", content: @Composable ColumnScope.() -> Unit) {
    Card(shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Line),
        colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title.uppercase(), color = Cyan, fontFamily = FontFamily.Monospace,
                fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (description.isNotEmpty()) Text(description, color = Muted, fontSize = 14.sp, lineHeight = 19.sp)
            content()
        }
    }
}

@Composable
private fun SmallAction(title: String, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFF292B2F), contentColor = White),
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 8.dp)) {
        Text(title, fontSize = 14.sp, maxLines = 2)
    }
}

@Composable
private fun Segments(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Ink, RoundedCornerShape(14.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { option ->
            val active = selected == option
            Surface(onClick = { onSelect(option) }, modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp), color = if (active) Red else Ink,
                contentColor = if (active) Ink else Muted) {
                Box(Modifier.heightIn(min = 44.dp).padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center) {
                    Text(option, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun SettingToggle(title: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = if (enabled) White else Muted, fontSize = 16.sp)
        Switch(checked, onChange, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = Red, checkedThumbColor = Ink))
    }
}

@Composable
private fun SettingSlider(title: String, value: Int, low: Int, high: Int,
                          step: Int = 1, suffix: String = "", onChange: (Int) -> Unit) {
    val actual = value.coerceIn(low, high)
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 16.sp)
            Text("$actual$suffix", color = Cyan, fontFamily = FontFamily.Monospace,
                fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onChange((actual - step).coerceAtLeast(low)) },
                enabled = actual > low, modifier = Modifier.size(48.dp),
                contentPadding = PaddingValues(0.dp), shape = RoundedCornerShape(12.dp)) {
                Text("−", fontSize = 21.sp)
            }
            Slider(value = actual.toFloat(), modifier = Modifier.weight(1f),
                onValueChange = { onChange((low + ((it - low) / step).roundToInt() * step).coerceIn(low, high)) },
                valueRange = low.toFloat()..high.toFloat())
            OutlinedButton(onClick = { onChange((actual + step).coerceAtMost(high)) },
                enabled = actual < high, modifier = Modifier.size(48.dp),
                contentPadding = PaddingValues(0.dp), shape = RoundedCornerShape(12.dp)) {
                Text("+", fontSize = 21.sp)
            }
        }
    }
}

@Composable
private fun ColorPicker(item: ColorChoice, value: Int, onColor: (Int) -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(item.title, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Box(Modifier.fillMaxWidth().height(56.dp).background(Color(value), RoundedCornerShape(14.dp)))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            listOf(0xFFEBEBEB, 0xFFBE3E43, 0xFF5AAEC2, 0xFF8DAA78, 0xFFD4A96A, 0xFFB6A4D9).forEach { swatch ->
                Box(Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(10.dp))
                    .background(Color(swatch.toInt())).clickable { onColor(swatch.toInt()) })
            }
        }
        val r = android.graphics.Color.red(value)
        val g = android.graphics.Color.green(value)
        val b = android.graphics.Color.blue(value)
        SettingSlider("Red", r, 0, 255) { onColor(android.graphics.Color.rgb(it, g, b)) }
        SettingSlider("Green", g, 0, 255) { onColor(android.graphics.Color.rgb(r, it, b)) }
        SettingSlider("Blue", b, 0, 255) { onColor(android.graphics.Color.rgb(r, g, it)) }
        var input by remember(value) { mutableStateOf(hex(value)) }
        OutlinedTextField(input, { input = it }, label = { Text("Hex color") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = { TextButton(onClick = {
                if (input.matches(Regex("#[0-9a-fA-F]{6}"))) onColor(android.graphics.Color.parseColor(input))
            }) { Text("Set") } })
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Done") }
    }
}
