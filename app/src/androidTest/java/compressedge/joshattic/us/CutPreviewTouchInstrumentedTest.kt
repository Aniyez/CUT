package compressedge.joshattic.us

import android.net.Uri
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CutPreviewTouchInstrumentedTest {
    @Test fun dockedVideoMovesBeforeFingerUpOnBothPages() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(CutActivity::class.java).use { scenario ->
            scenario.onActivity { a ->
                    val clip = CutInput(Uri.parse("content://test.cut/clip"), "gesture-test", "test.mp4",
                        8_000_000, 8_000, 1920, 1080, 24.0, emptyList(),
                        null, "video/mp4", null, null, null, 8_000_000, 0)
                    a.model.edit { it.copy(clips = listOf(clip), focus = 0, importGuide = false,
                        screen = CutScreen.DECK, mounted = false) }
            }
            SystemClock.sleep(500)
            instrument.waitForIdleSync()
            for ((route, sign) in listOf(CutScreen.DETAILS to -1, CutScreen.FILM to 1)) {
                // Exercise the same already composed Workbench across routes.
                scenario.onActivity { it.go(route) }
                // Allow an incoming page to finish its dock transition.
                SystemClock.sleep(500)
                instrument.waitForIdleSync()
                var x = 0f
                var before = Float.NaN
                var delta = 0f
                val down = SystemClock.uptimeMillis()
                fun center(a:CutActivity):Float{
                    val hits = (0 until a.window.decorView.height).filter{
                        a.previewTouchBridge?.at?.invoke(x,it.toFloat()) == route
                    }
                    check(hits.isNotEmpty()) { "No tappable video on $route" }
                    return (hits.first()+hits.last()) / 2f
                }
                fun send(a:CutActivity,action:Int,y:Float){
                    val ev=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0)
                    try{a.dispatchTouchEvent(ev)}finally{ev.recycle()}
                }
                scenario.onActivity { a ->
                    x = a.window.decorView.width/2f
                    before = center(a)
                    delta = sign * 44f * a.resources.displayMetrics.density
                    send(a,MotionEvent.ACTION_DOWN,before)
                    send(a,MotionEvent.ACTION_MOVE,before+delta)
                }
                instrument.waitForIdleSync()
                scenario.onActivity { a ->
                    try{
                        assertEquals("Do not change route before release",route,a.model.now.screen)
                        assertTrue("Video stayed docked on $route",sign*(center(a)-before)>5f)
                    }finally{
                        send(a,MotionEvent.ACTION_CANCEL,before+delta)
                    }
                }
            }
        }
    }
}
