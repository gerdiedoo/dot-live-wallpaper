package com.dot.wallpaper
import android.service.wallpaper.WallpaperService
import android.app.KeyguardManager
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
 private val data by lazy { DashboardData(this@DotWallpaper) }
 private val codeFont by lazy { try { Typeface.createFromAsset(assets,"fonts/JetBrainsMono-Regular.ttf") } catch(_:Exception) { Typeface.MONOSPACE } }
 private var bootStart=0L
 private var pendingUnlock=false
 private var registered=false
 private val unlockReceiver=object:BroadcastReceiver() {
 override fun onReceive(context:Context?,intent:Intent?) {
 when(intent?.action) {
 Intent.ACTION_SCREEN_OFF -> { pendingUnlock=true; bootStart=0L }
 Intent.ACTION_USER_PRESENT -> { pendingUnlock=true; if(visible) { beginBoot(); draw() } }
 }
 }
 }
 private fun beginBoot() { pendingUnlock=false; bootStart=SystemClock.uptimeMillis() }
 private fun bootElapsed()=if(bootStart==0L) 1500L else (SystemClock.uptimeMillis()-bootStart).coerceAtLeast(0L)
 private fun unlocked()=!(getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
 private val tick=Runnable { draw() }
 override fun onCreate(holder: SurfaceHolder) { super.onCreate(holder); setTouchEventsEnabled(true); dashboard=getSharedPreferences("dot",0).getBoolean("dashboard",false); val filter=IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF);addAction(Intent.ACTION_USER_PRESENT) }; if(Build.VERSION.SDK_INT>=33) registerReceiver(unlockReceiver,filter,Context.RECEIVER_NOT_EXPORTED) else registerReceiver(unlockReceiver,filter);registered=true;pendingUnlock=true }
 override fun onVisibilityChanged(v:Boolean) { visible=v; handler.removeCallbacks(tick); if(v) { data.startSteps();data.refresh(); if(pendingUnlock && unlocked()) beginBoot(); draw() } }
 override fun onSurfaceChanged(holder:SurfaceHolder,format:Int,width:Int,height:Int) { w=width; h=height; draw() }
 override fun onSurfaceDestroyed(holder:SurfaceHolder) { visible=false; handler.removeCallbacks(tick); super.onSurfaceDestroyed(holder) }
 override fun onDestroy() { data.close();handler.removeCallbacks(tick); if(registered) { unregisterReceiver(unlockReceiver);registered=false };super.onDestroy() }
 private fun text(c:Canvas,s:String,x:Float,y:Float,size:Float=15f,color:Int=white,right:Boolean=true) { p.color=color;p.style=Paint.Style.FILL;p.typeface=codeFont;p.textSize=size;p.textAlign=if(right) Paint.Align.RIGHT else Paint.Align.LEFT;c.drawText(s,x,y,p) }
 private fun dots(c:Canvas,y:Float,value:Int,color:Int,rows:Int=1) { for(i in 0 until 12*rows) { p.color=if(i<value.coerceIn(0,100)*12*rows/100) color else dim;c.drawCircle(300f+(i%12)*8f,y+(i/12)*8f,1.8f,p) } }
 private fun metric(c:Canvas,label:String,value:String,y:Float,percent:Int,color:Int=cyan,rows:Int=1) { text(c,label,390f,y);text(c,value,390f,y+22,14f,Color.GRAY);dots(c,y+33,percent,color,rows) }
 private val glyphs=arrayOf("111101101101111","010110010010111","111001111100111","111001111001111","101101111001001","111100111001111","111100111101111","111001001001001","111101111101111","111101111001111")
 private fun digits(c:Canvas,s:String,y:Float,color:Int) { s.forEachIndexed { n,ch -> val g=glyphs[ch.digitToInt()]; for(i in g.indices) { p.color=if(g[i]=='1') color else dim; val x=280f+n*58+(i%3)*16; val yy=y+(i/3)*16; c.drawRoundRect(x,yy,x+12,yy+12,1f,1f,p) } } }
 private fun fmt(s:String)=SimpleDateFormat(s,Locale.getDefault()).format(Date())
 private fun draw() { handler.removeCallbacks(tick); var c:Canvas?=null; try { c=surfaceHolder.lockCanvas(); if(c!=null) { c.drawColor(Color.BLACK);c.save();c.scale(w/420f,h/900f); render(c);bootOverlay(c);c.restore() } } catch(_:Exception) {} finally { if(c!=null) try { surfaceHolder.unlockCanvasAndPost(c) } catch(_:Exception) {} }; if(visible) handler.postDelayed(tick,if(bootElapsed()<1500L) 33L else 1000L) }
 private fun bootOverlay(c:Canvas) {
 val t=bootElapsed().toFloat()
 if(t>=1500f) return
 val q=Paint().apply { color=Color.BLACK }
 fun mask(l:Float,top:Float,r:Float,b:Float,start:Float,end:Float) {
 q.color=Color.BLACK;q.alpha=(255*(1-((t-start)/(end-start)).coerceIn(0f,1f))).toInt()
 c.drawRect(l,top,r,b,q)
 }
 mask(0f,0f,250f,785f,1050f,1450f)
 mask(250f,345f,420f,785f,700f,1100f)
 mask(0f,785f,420f,900f,1100f,1500f)
 q.color=Color.BLACK;q.alpha=255
 val reveal=((t-300f)/400f).coerceIn(0f,1f)
 c.drawRect(250f,345f*reveal,420f,345f,q)
 if(t<300f) { c.drawColor(Color.BLACK);q.color=red;c.drawRect(0f,900f*t/300f,420f,900f*t/300f+2f,q) }
 }
 private fun media(): MediaController? = try {
 val sessions=(getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager).getActiveSessions(ComponentName(this@DotWallpaper,DotNotificationListener::class.java))
 sessions.firstOrNull { it.playbackState?.state==PlaybackState.STATE_PLAYING } ?: sessions.firstOrNull { it.metadata!=null }
 } catch(_:SecurityException) { null }
 private fun musicLine(c:Canvas,s:String,y:Float,size:Float,color:Int) {
 p.typeface=codeFont;p.textSize=size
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
 data.refresh();text(c,"// WEATHER",390f,470f);text(c,data.weather(),390f,492f,18f,red);text(c,"SUNSET "+data.sunset(),390f,514f,12f,Color.GRAY)
 data.startSteps();val steps=data.steps();text(c,"// STEPS",390f,550f);text(c,steps?.let { "$it / 10000" } ?: "SENSOR / ACCESS OFF",390f,572f,12f,Color.GRAY);dots(c,585f,((steps ?: 0L)/100).coerceIn(0,100).toInt(),cyan,2)
 text(c,"CALENDAR",390f,630f);text(c,fmt("dd/MM/yyyy"),390f,655f,18f,red);text(c,fmt("EEEE").uppercase(),390f,675f,12f,Color.GRAY)
 val m=media();val md=m?.metadata;val playing=m?.playbackState?.state==PlaybackState.STATE_PLAYING
 text(c,if(playing) "MUSIC / PLAYING" else "MUSIC / PAUSED",28f,805f,12f,red,false)
 musicLine(c,md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.description?.title?.toString() ?: "NO ACTIVE TRACK",828f,13f,white)
 musicLine(c,md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.description?.subtitle?.toString() ?: "ENABLE MUSIC ACCESS",847f,11f,Color.GRAY)
 text(c,fmt("EEE, dd MMM yyyy").uppercase(),390f,850f,11f,red);text(c,Build.MODEL,390f,870f,10f,Color.GRAY)
 }
 private fun launch(intent:Intent) { try { intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(intent) } catch(_:Exception) {} }
 override fun onTouchEvent(e:MotionEvent) { if(e.action==MotionEvent.ACTION_UP && unlocked() && bootElapsed()>=1500L) { val x=e.x*420/w;val y=e.y*900/h; when { x>240 && y<345 -> { dashboard=!dashboard;getSharedPreferences("dot",0).edit().putBoolean("dashboard",dashboard).apply();draw() }; x<110 && y in 110f..310f -> { val i=((y-110)/52).toInt().coerceIn(0,3);launch(when(i){0->Intent(Intent.ACTION_VIEW,Uri.parse("content://media/external/images/media"));1->Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com"));2->Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:"));else->Intent(Intent.ACTION_VIEW,Uri.parse("content://com.android.calendar/time"))}) }; x>240 && y in 350f..440f -> launch(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) } };super.onTouchEvent(e) }
 }
}
