package com.dot.wallpaper

import android.app.*
import android.content.*
import android.os.Bundle
import android.widget.*

class MainActivity: Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = 1
            setPadding(40, 80, 40, 40)
        }
        layout.addView(TextView(this).apply {
            text ="DOT\nDual dashboard\n\nTap the clock to change layouts. Hide launcher icons for the cleanest look."
            textSize = 24f
        })
        layout.addView(Button(this).apply {
            text ="Set live wallpaper"
            setOnClickListener {
                startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this@MainActivity, DotWallpaper::class.java)))
            }
        })
        layout.addView(Button(this).apply {
            text ="Enable music display"
            setOnClickListener {
                startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        })
        layout.addView(TextView(this).apply {
            text ="Enable DOT music access in Notification access, then play a song. DOT reads media session information locally."
        })
        val prefs = getSharedPreferences("dot", 0)
        val city = EditText(this).apply {
            hint ="Weather city (e.g. Naga)"
            setSingleLine(true)
            setText(prefs.getString("city",""))
        }
        layout.addView(city)
        layout.addView(Button(this).apply {
            text ="Save weather location"
            setOnClickListener {
                prefs.edit().putString("city", city.text.toString().trim()).apply()
                Toast.makeText(this@MainActivity,"Weather location saved", Toast.LENGTH_SHORT).show()
            }
        })
        layout.addView(Button(this).apply {
            text ="Enable step counter"
            setOnClickListener {
                if (android.os.Build.VERSION.SDK_INT>=29) requestPermissions(arrayOf(android.Manifest.permission.ACTIVITY_RECOGNITION), 42) else Toast.makeText(this@MainActivity,"Step sensor enabled if available", Toast.LENGTH_SHORT).show()
            }
        })
        setContentView(ScrollView(this).apply {
            addView(layout)
        })
    }
}
