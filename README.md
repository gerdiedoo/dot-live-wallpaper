# DOT

An AMOLED-friendly Android live wallpaper with a pixel-matrix clock, terminal-style dashboard and animated initialization.

## Requirements

- Android 8.0 (API 26) or newer.
- A launcher that supports live wallpapers.
- Internet access for weather and a compatible step-counter sensor for steps.

## Install

1. Open [GitHub Actions](https://github.com/gerdiedoo/dot-live-wallpaper/actions).
2. Select the latest successful **Build DOT APK** run.
3. Download its DOT-APK artifact (sign in to GitHub with repository access).
4. Extract the ZIP and open DOT.apk on your phone.
5. If prompted, authorize installation from the app opening the APK. Only install trusted builds.
6. Open DOT, select **Set live wallpaper**, and choose **Home screen and lock screen** to use both profiles, or **Home screen only** for just the home profile.

## Configure

- **Dashboard:** Change the Primary / Secondary layout using the Secondary dashboard switch in DOT. Optional clock touch interaction can also switch layouts.
- **App showcase:** Choose and reorder up to five apps; switch between Dotted and Solid icons, configure sizes, placement and notification effects. Counts are active Android notification entries. Enable wallpaper interaction and app taps to launch selected apps on supported launchers.
- **Weather:** Enter a city in DOT and tap Save weather location. Open-Meteo supplies temperature and sunset; no GPS permission or API key is required. City names are sent to the geocoding service.
- **Steps:** Tap Enable step counter and grant Physical activity permission. The daily goal is 10,000 steps. Counts can be incomplete when the service is stopped or the sensor is unavailable.
- **Music:** Tap Enable music and notification display and grant DOT notification access if you trust the app. This sensitive permission allows media-session metadata access. DOT displays track and artist information without playback controls.
- Other dashboard elements are display-only.

## Live wallpaper studio

DOT uses a Jetpack Compose / Material 3 editor with a persistent shared-renderer preview, AMOLED theme, and six section tabs: Layout, Style, Modules, Apps, Effects, and Interaction.

- **Layout:** Choose the dashboard, left/right alignment, position, scale, clock and text.
- **Style:** Edit palette swatches with RGB sliders or hex values, and choose dotted or solid icons.
- **Modules:** Toggle dashboard elements and configure weather and step tracking.
- **Apps:** Search and choose up to five installed apps, reorder them and configure notification display.
- **Effects:** Customize animation duration and style; replay unlock and test alerts directly in the preview.
- **Interaction:** Switch between display-only and interactive modes, with individual clock and app controls. Reset appearance here without removing selected apps or the weather city.

Changes save automatically. Expand opens a larger preview. Apply opens the Android wallpaper selector. The preview is display-only and does not include real launcher widgets or shortcuts. The existing Recent Apps guard remains in place.

## Appearance and animation

In DOT settings, adjust the dashboard scale and position, clock and text size, pixel typography, progress dot shape, three custom colors, and individual module visibility. Set your step goal, select notification animation style (Sweep, Pulse or Bar), and adjust initialization and notification duration. Use Test alert in the live editor to preview notification animations. Wallpaper interaction is disabled by default; enable ON — Interactive wallpaper in the Wallpaper Interaction section at the top of DOT settings. The clock and app-launch switches can then be controlled individually. The installed app version appears at the top of the screen. Reset appearance defaults preserves the city and selected apps.

## Update

Install a newer APK over the existing app. Do not uninstall unless transitioning from an incompatible signing certificate. Updates require the same application ID, signing certificate and a suitable version code. Uninstalling removes local settings.

## Build from source

Install JDK 17, Gradle 9.9.3, Android SDK platform 35 and build-tools 36.0.0. Clone this repository and run:

```bash
gradle assembleDebug
```

The debug APK is under app/build/outputs/apk/debug/. Debug signing differs from release signing. The CI workflow bundles JetBrains Mono; local builds without the font asset use Android monospace.

For a signed release, run the Build DOT APK workflow manually from Actions. Configure repository secrets DOT_KEYSTORE (base64 keystore), DOT_KEYSTORE_PASSWORD, DOT_KEY_ALIAS and DOT_KEY_PASSWORD. Keep the original signing key backed up securely; never commit credentials. The workflow rejects missing permanent signing keys.

## Project structure

| File | Responsibility |
| --- | --- |
| DotWallpaper.kt | Wallpaper lifecycle, drawing, animations and clock interaction |
| DashboardData.kt | Weather requests, cache and step sensor |
| MainActivity.kt | Setup and permission requests |
| DotNotificationListener.kt | Notification listener component |
| AndroidManifest.xml | App components and permissions |
| .github/workflows/build.yml | Build, signing and APK artifact |

## Troubleshooting

- **App not installed:** Check signing compatibility and version code.
- **Weather unavailable:** Check city spelling and internet connectivity.
- **Steps unavailable:** Check physical activity permission and sensor support.
- **Music unavailable:** Check notification access and active media playback. Android may restrict notification access for sideloaded apps; use a trusted distribution channel if access is blocked.
- **Animation missing:** Ensure DOT is applied to the home screen. Launcher and Android power-management behavior may affect unlock detection.

## Credits

Weather: [Open-Meteo](https://open-meteo.com/). Font: [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono), SIL Open Font License.

### Wallpaper interaction and Recent Apps

DOT accepts launcher-generated wallpaper tap commands only, rather than raw touch events. Touch actions are also suppressed during wallpaper zoom transitions and while locked or in preview. Some launchers do not send compatible wallpaper tap commands; in that case DOT remains display-only. The in-app interaction settings are unchanged.

### Automatic module reflow

Hidden dashboard modules no longer reserve vertical space. Remaining dashboard modules move upward in both layouts, while the app row and device footer stay anchored at their configured bottom position by default. In Apps, disable **Keep app row fixed at bottom** only if you prefer the app row to move upward as well. The editor uses the same layout and tap bounds as the wallpaper.

### Separate home and lock screens

Select **Home screen** or **Lock screen** above the live preview. Each profile has independent layout, alignment, colors, and module visibility. In Layout, choose Left or Right and adjust offsets. The lock screen defaults to battery, weather and steps, with a lower starting position to make room for Android's clock. App icons, notification counts, notification effects and touch actions are always disabled for the lock profile. Music and the DOT clock are off by default but can be enabled in Modules. Weather city and step goal are shared. Home app icons remain bottom-anchored by default.

Tap Apply and choose Home only or Home + lock screen, then select the matching destination in Android's wallpaper picker, where supported. Android 14+ engines honor their destination flags; a lock-only engine always renders its lock profile. A home-only engine never renders lock modules. Shared engines and older Android use guarded keyguard state; displaying the separate lock profile on a shared engine is opt-in (off by default). If Android still shares DOT on the lock screen with this setting off, DOT renders black rather than exposing home content. DOT does not replace Android's actual lock-screen clock, notifications or shortcuts, so adjust offsets to avoid overlap. The in-app preview shows the DOT layer only. Availability of live wallpapers on the lock screen depends on the device's wallpaper picker.

### Detailed weather and photo slides

Choose **Layout → Weather** to display the secondary weather dashboard. It shows current and apparent temperatures, daily high/low, condition, three-day forecast, daily maximum precipitation probability, cloud cover, humidity, surface pressure, wind speed/direction, sunrise and sunset using Open-Meteo. Set the city in Home screen → Modules. Weather alignment, scale, and offsets are separate from Primary in each screen profile. When home interaction is enabled, tap the clock to switch between the original clock and information views within Primary. Tap the weather module to enter the separate Weather dashboard, and tap that dashboard to return to the previous Primary view (launcher support required).

In **Photos**, select up to 20 images via Android's document picker. DOT copies resized JPEGs to private app storage and does not upload them. The slideshow starts in the lower right, above the app row, with adjustable X/Y, width, height, rounded corners, border, crop/fit and interval. The home and lock profiles have separate photo selections; the lock slideshow is off by default. Removing all photos deletes the stored copies. App icons remain bottom-anchored by default. Both features use the shared wallpaper renderer and editor preview.

### Compact editor and grayscale photos

The editor defaults to a smaller live preview beside its controls, leaving more room for personalization. Hide collapses it to a compact header, Show restores it, and Expand opens a near-full-screen preview. The Hide/Show preference is saved separately from wallpaper appearance. Settings have larger text and buttons, with minus/plus controls for fine slider adjustments. In Photos, choose Color or Black & white to apply a reversible grayscale filter; each screen profile stores its own photo color setting. Original imported images are not changed.

Clock / Information and Weather navigation have independent switches under Interaction. Layout lets you preview either page and choose the Primary clock or information view. The home app row stays pinned by default; lock-screen interactions remain disabled.

### True left/right alignment

Selecting Right aligns the text, clock and dot grids to a common right edge, rather than simply translating a left-aligned panel. Progress grids fill from the right in this mode. Text remains readable in its normal order, and the primary and weather sides remain independent in each profile. App icons and photos retain their own positions.

### Inline sunrise/sunset indicator and automatic photo placement

The secondary weather dashboard replaces its original sunrise/sunset text rows with an inline dotted 24-hour schematic daylight curve beneath the wind readings. Actual local sunrise and sunset times flank the curve, and a red marker tracks current time in the configured city's time zone. The curve has no separate tile background and follows the dashboard's left/right alignment and scale. It approximates daylight position, not measured solar elevation. All original detailed readings remain; the extra wind, temperature, rain, day/night and air-quality tiles are removed. Forecast data comes from Open-Meteo; unavailable readings display dashes.

Photos → Automatically switch photo side is enabled by default. The slideshow moves opposite the active dashboard, including when switching between Primary and Weather, and independently for Home and Lock. It fits available horizontal space and stays above the app row. In extreme offset configurations with no space, the photo is hidden rather than overlapping. Disable auto placement to restore manual X positioning. Saved size, crop, interval and grayscale settings remain unchanged.

### Compact secondary weather readings

The narrow weather rail includes the configured city, local date/time, last successful refresh in the city's time zone, current condition and inline dot-matrix icon, labeled daily high/low, and compass wind-from direction with degrees. The wind grid represents 0–100 km/h (values above the scale saturate the grid while the numeric reading remains unchanged). The forecast and today's daily readings use the configured city's local calendar date. The sunrise/sunset curve, progress meters, text and photo-avoidance bounds use the same narrow rail width.

### Weather icon alignment and motion

The weather condition icon is optically centered alongside the condition label and description, on the opposite edge of the selected rail. Text is fitted into a reserved column so it cannot collide with the icon. Selected icon dots gently pulse over four seconds, with fixed positions and no flashing or rotation. The visible weather view uses a low-frequency idle redraw rather than the full animation loop. Disable the motion in Layout → Weather → Subtle weather icon animation. The preference is independent for Home and Lock.

### Guarded unlock transitions

The shared lock preference is independent of saved lock-screen appearance and can be changed in Lock screen → Layout → Enable DOT lock-screen content. Android's wallpaper picker controls the actual installed destination; DOT does not silently replace an existing separate lock wallpaper. Screen-off and wake events latch the locked state; home rendering resumes when the device is interactive, both keyguard checks are clear, and USER_PRESENT has been received or the clear state remains stable for 120 ms. During a pending unlock confirmation, DOT checks at 32 ms intervals, then starts initialization on the first visible home frame. Home initialization and interactions are restricted to the confirmed home frame. This reduces premature home-dashboard flashes, but Android/OEM transition snapshots remain under system control. Lock-only engines never switch to Home.
