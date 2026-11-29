package com.dot.wallpaper
import android.service.wallpaper.WallpaperService
import android.graphics.*
import android.os.*
import android.content.*
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.*
import android.text.TextUtils
import android.net.*
import android.provider.Settings
import android.view.*
import java.text.SimpleDateFormat
import java.util.*
class DotWallpaper: WallpaperService() {
 override fun onCreateEngine(): Engine = DotEngine()
 inner class DotEngine: Engine() {
 private val handler=Handler(Looper.getMainLooper()); private val p=Paint(Paint.ANTI_ALIAS_FLAG)
 private val red=Color.rgb(190,62,67); private val cyan=Color.rgb(90,174,194); private val white=Color.rgb(220,220,220); private val dim=Color.rgb(53,53,53)
 private var visible=false; private var dashboard=false; private var w=1; private var h=1
 private val tick=Runnable { draw() }
 override fun onCreate(holder: SurfaceHolder) { super.onCreate(holder); setTouchEventsEnabled(true); dashboard=getSharedPreferences("dot",0).getBoolean("dashboard",false) }
 override fun onVisibilityChanged(v:Boolean) { visible=v; handler.removeCallbacks(tick); if(v) draw() }
 override fun onSurfaceChanged(holder:SurfaceHolder,format:Int,width:Int,height:Int) { w=width; h=height; draw() }
 override fun onSurfaceDestroyed(holder:SurfaceHolder) { visible=false; handler.removeCallbacks(tick); super.onSurfaceDestroyed(holder) }
 override fun onDestroy() { handler.removeCallbacks(tick); super.onDestroy() }
 private fun text(c:Canvas,s:String,x:Float,y:Float,size:Float=15f,color:Int=white,right:Boolean=true) { p.color=color;p.style=Paint.Style.FILL;p.typeface=Typeface.MONOSPACE;p.textSize=size;p.textAlign=if(right) Paint.Align.RIGHT else Paint.Align.LEFT;c.drawText(s,x,y,p) }
 private fun dots(c:Canvas,y:Float,value:Int,color:Int,rows:Int=1) { for(i in 0 until 12*rows) { p.color=if(i<value.coerceIn(0,100)*12*rows/100) color else dim;c.drawCircle(300f+(i%12)*8f,y+(i/12)*8f,1.8f,p) } }
 private fun metric(c:Canvas,label:String,value:String,y:Float,percent:Int,color:Int=cyan,rows:Int=1) { text(c,label,390f,y);text(c,value,390f,y+22,14f,Color.GRAY);dots(c,y+33,percent,color,rows) }
 private val glyphs=arrayOf("111101101101111","010110010010111","111001111100111","111001111001111","101101111001001","111100111001111","111100111101111","111001001001001","111101111101111","111101111001111")
 private fun digits(c:Canvas,s:String,y:Float,color:Int) { s.forEachIndexed { n,ch -> val g=glyphs[ch.digitToInt()]; for(i in g.indices) { p.color=if(g[i]=='1') color else dim; val x=280f+n*58+(i%3)*16; val yy=y+(i/3)*16; c.drawRoundRect(x,yy,x+12,yy+12,1f,1f,p) } } }
 private fun fmt(s:String)=SimpleDateFormat(s,Locale.getDefault()).format(Date())
 private fun draw() { handler.removeCallbacks(tick); var c:Canvas?=null; try { c=surfaceHolder.lockCanvas(); if(c!=null) { c.drawColor(Color.BLACK);c.save();c.scale(w/420f,h/900f); render(c);c.restore() } } catch(_:Exception) {} finally { if(c!=null) try { surfaceHolder.unlockCanvasAndPost(c) } catch(_:Exception) {} }; if(visible) handler.postDelayed(tick,1000) }
 private fun media(): MediaController? = try {
 val sessions=(getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager).getActiveSessions(ComponentName(this@DotWallpaper,DotNotificationListener::class.java))
 sessions.firstOrNull { it.playbackState?.state==PlaybackState.STATE_PLAYING } ?: sessions.firstOrNull { it.metadata!=null }
 } catch(_:SecurityException) { null }
 private fun musicLine(c:Canvas,s:String,y:Float,size:Float,color:Int) {
 p.typeface=Typeface.MONOSPACE;p.textSize=size
 text(c,TextUtils.ellipsize(s,android.text.TextPaint(p),220f,TextUtils.TruncateAt.END).toString(),28f,y,size,color,false)
 }
 private fun render(c:Canvas) {
 val battery=(getSystemService(BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0,100)
 val audio=getSystemService(AUDIO_SERVICE) as AudioManager; val volume=100*audio.getStreamVolume(AudioManager.STREAM_MUSIC)/audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
 val brightness=Settings.System.getInt(contentResolver,Settings.System.SCREEN_BRIGHTNESS,0)*100/255
 val cm=getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager; val net=cm.getNetworkCapabilities(cm.activeNetwork)
 text(c,"DOT / LIVE DASHBOARD",28f,52f,13f,red,false);text(c,"TAP CLOCK TO SWITCH",28f,72f,10f,Color.GRAY,false)
 val icons=listOf("▧","◎","✉","▣");icons.forEachIndexed { i,s -> text(c,s,55f,145f+i*52,32f,white,false) }
 if(!dashboard) { digits(c,fmt("HH"),50f,white);digits(c,fmt("mm"),140f,red);digits(c,fmt("ss"),230f,white) } else { text(c,"HOUR",390f,55f);text(c,fmt("HH:mm:ss"),390f,78f,20f);metric(c,"BRIGHTNESS","$brightness%",112f,brightness,red);metric(c,"VOLUME","$volume%",165f,volume,red);metric(c,"WIFI",if(net?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true) "CONNECTED" else "OFFLINE",218f,if(net?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true) 100 else 0,red);metric(c,"CELLULAR",if(net?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)==true) "ACTIVE" else "INACTIVE",271f,if(net?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)==true) 100 else 0,red) }
 metric(c,"BATTERY","$battery%",375f,battery,cyan,3)
 text(c,"WEATHER",390f,470f);text(c,"NOT CONNECTED",390f,492f,12f,Color.GRAY)
 text(c,"STEPS",390f,550f);text(c,"NOT CONNECTED",390f,572f,12f,Color.GRAY)
 text(c,"CALENDAR",390f,630f);text(c,fmt("dd/MM/yyyy"),390f,655f,18f,red);text(c,fmt("EEEE").uppercase(),390f,675f,12f,Color.GRAY)
 val m=media();val md=m?.metadata;val playing=m?.playbackState?.state==PlaybackState.STATE_PLAYING
 text(c,if(playing) "MUSIC / PLAYING" else "MUSIC / PAUSED",28f,805f,12f,red,false)
 musicLine(c,md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.description?.title?.toString() ?: "NO ACTIVE TRACK",828f,13f,white)
 musicLine(c,md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.description?.subtitle?.toString() ?: "ENABLE MUSIC ACCESS",847f,11f,Color.GRAY)
 musicLine(c,if(playing) "TAP TO PAUSE" else "TAP TO PLAY",866f,10f,red);text(c,fmt("EEE, dd MMM yyyy").uppercase(),390f,850f,11f,red);text(c,Build.MODEL,390f,870f,10f,Color.GRAY)
 }
 private fun launch(intent:Intent) { try { intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(intent) } catch(_:Exception) {} }
 override fun onTouchEvent(e:MotionEvent) { if(e.action==MotionEvent.ACTION_UP) { val x=e.x*420/w;val y=e.y*900/h; when { x>240 && y<345 -> { dashboard=!dashboard;getSharedPreferences("dot",0).edit().putBoolean("dashboard",dashboard).apply();draw() }; x<110 && y in 110f..310f -> { val i=((y-110)/52).toInt().coerceIn(0,3);launch(when(i){0->Intent(Intent.ACTION_VIEW,Uri.parse("content://media/external/images/media"));1->Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com"));2->Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:"));else->Intent(Intent.ACTION_VIEW,Uri.parse("content://com.android.calendar/time"))}) }; x>240 && y in 350f..440f -> launch(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS));x<250 && y>785 -> { val m=media(); if(m!=null) { if(m.playbackState?.state==PlaybackState.STATE_PLAYING) m.transportControls.pause() else m.transportControls.play() } else { val a=getSystemService(AUDIO_SERVICE) as AudioManager;a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) }; handler.postDelayed({ draw() },300) } } };super.onTouchEvent(e) }
 }
}
