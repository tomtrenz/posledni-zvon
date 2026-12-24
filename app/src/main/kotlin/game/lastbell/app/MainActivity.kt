package game.lastbell.app

import android.os.Bundle
import android.view.Choreographer
import android.view.SurfaceView
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import game.lastbell.ui.GameScreen
import game.lastbell.ui.Screen

class MainActivity : ComponentActivity() {
    private lateinit var session: GameSession

    private val frames = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            Choreographer.getInstance().postFrameCallback(this)
            session.frame(frameTimeNanos)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val surface = SurfaceView(this)
        session = GameSession(
            Wiring.sim(Wiring.firstLevel()), Wiring.renderer(this, surface), Wiring.audio(this), RecordStore(this),
        )
        val overlay = ComposeView(this).apply {
            setContent { GameScreen(session.screen, session.level, { session.world }, session.controls, session.best, session) }
        }
        val root = FrameLayout(this)
        root.addView(surface, MATCH_PARENT, MATCH_PARENT)
        root.addView(overlay, MATCH_PARENT, MATCH_PARENT)
        setContentView(root)

        onBackPressedDispatcher.addCallback(this) {
            if (session.screen == Screen.PLAYING) session.pause() else finish()
        }
    }

    override fun onResume() {
        super.onResume()
        Choreographer.getInstance().postFrameCallback(frames)
    }

    override fun onPause() {
        Choreographer.getInstance().removeFrameCallback(frames)
        session.onBackground()
        super.onPause()
    }

    override fun onDestroy() {
        session.release()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
