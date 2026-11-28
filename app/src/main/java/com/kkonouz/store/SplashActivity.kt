package com.kkonouz.store

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kkonouz.store.databinding.ActivitySplashBinding
import kotlin.math.max

/**
 * شاشة ترحيب بالفيديو.
 * - وضع عمودي  -> res/raw/splash_phone.mp4
 * - وضع أفقي   -> res/raw/splash_tablet.mp4
 * يُعرض الفيديو بأسلوب CenterCrop (يملأ الشاشة دون أي تمطيط، ويُقصّ الفائض من الأطراف).
 */
class SplashActivity : AppCompatActivity(), TextureView.SurfaceTextureListener {

    private lateinit var b: ActivitySplashBinding
    private var player: MediaPlayer? = null
    private var videoW = 0
    private var videoH = 0
    private var prepared = false
    private var finished = false
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        b = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(b.root)
        goFullscreen()

        b.video.surfaceTextureListener = this
        // لمسة واحدة لتخطّي الشاشة
        b.root.setOnClickListener { goToMain() }
        // شبكة أمان: لا نعلق هنا أبدًا مهما حدث للفيديو
        handler.postDelayed({ goToMain() }, MAX_SPLASH_MS)
    }

    private fun goFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        WindowInsetsControllerCompat(window, b.root).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    // ---------- SurfaceTextureListener ----------

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        startPlayer(st)
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
        applyCenterCrop()
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        releasePlayer()
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    // ---------- المشغّل ----------

    private var surface: Surface? = null

    private fun startPlayer(st: SurfaceTexture) {
        val metrics = resources.displayMetrics
        val landscape = metrics.widthPixels > metrics.heightPixels
        val res = if (landscape) R.raw.splash_tablet else R.raw.splash_phone

        try {
            val mp = MediaPlayer()
            player = mp
            resources.openRawResourceFd(res).use { mp.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val target = Surface(st)
            surface = target
            mp.setSurface(target)
            mp.setVolume(0f, 0f)
            mp.isLooping = false
            mp.setOnVideoSizeChangedListener { _, w, h ->
                videoW = w
                videoH = h
                applyCenterCrop()
            }
            mp.setOnPreparedListener {
                prepared = true
                applyCenterCrop()
                if (!finished) it.start()
            }
            mp.setOnCompletionListener { goToMain() }
            mp.setOnErrorListener { _, _, _ -> goToMain(); true }
            mp.prepareAsync()
        } catch (_: Exception) {
            goToMain()
        }
    }

    /**
     * CenterCrop: TextureView يمطّ الفيديو ليملأ المساحة افتراضيًا،
     * لذلك نعيد النسبة الأصلية ثم نكبّر بما يكفي ليغطي الشاشة كلها.
     */
    private fun applyCenterCrop() {
        val vw = b.video.width.toFloat()
        val vh = b.video.height.toFloat()
        if (vw == 0f || vh == 0f || videoW == 0 || videoH == 0) return

        val scale = max(vw / videoW, vh / videoH)
        val sx = scale * videoW / vw
        val sy = scale * videoH / vh

        val m = Matrix()
        m.setScale(sx, sy, vw / 2f, vh / 2f)
        b.video.setTransform(m)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        b.video.post { applyCenterCrop() }
    }

    // ---------- دورة الحياة ----------

    override fun onPause() {
        super.onPause()
        try { if (prepared && player?.isPlaying == true) player?.pause() } catch (_: Exception) {}
    }

    override fun onResume() {
        super.onResume()
        try { if (prepared && !finished) player?.start() } catch (_: Exception) {}
    }

    private fun goToMain() {
        if (finished) return
        finished = true
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        val next = Intent(this, MainActivity::class.java)
        // نقرة على إشعار FCM والتطبيق مغلق تصل إلى هذه الشاشة؛ نمرّر رابط الصفحة (يتحقق منه MainActivity)
        intent?.getStringExtra("url")?.let { next.putExtra("url", it) }
        startActivity(next)
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    private fun releasePlayer() {
        try { player?.release() } catch (_: Exception) {}
        player = null
        try { surface?.release() } catch (_: Exception) {}
        surface = null
        prepared = false
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        super.onDestroy()
    }

    private companion object {
        const val MAX_SPLASH_MS = 8000L
    }
}
