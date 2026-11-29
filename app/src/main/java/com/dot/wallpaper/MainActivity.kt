package com.dot.wallpaper
import android.app.*
import android.content.*
import android.os.Bundle
import android.widget.*
class MainActivity: Activity() {
 override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState)
 val layout=LinearLayout(this).apply { orientation=1; setPadding(40,80,40,40) }
 layout.addView(TextView(this).apply { text="DOT\nDual dashboard\n\nTap the clock to change layouts. Hide launcher icons for the cleanest look."; textSize=24f })
 layout.addView(Button(this).apply { text="Set live wallpaper"; setOnClickListener { startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this@MainActivity,DotWallpaper::class.java))) } })
 layout.addView(Button(this).apply { text="Enable music display"; setOnClickListener { startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } })
 layout.addView(TextView(this).apply { text="Enable DOT music access in Notification access, then play a song. DOT reads media session information locally." })
 setContentView(layout)
 }
}