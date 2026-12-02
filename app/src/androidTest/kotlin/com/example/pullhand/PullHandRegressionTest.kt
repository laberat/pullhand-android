package com.example.pullhand

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.widget.ImageView
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.pullhand.demo.ComposeDemoActivity
import com.example.pullhand.demo.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class PullHandRegressionTest {
    @Test
    fun failedSoftwareCaptureKeepsTheLivePageVisible() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val scene = PullHandScene(resources, 1f)
        scene.drag(140f, 100f)
        scene.beginRelease()
        scene.capture(180, 180, 90f, 5f, 12f, 100f) {
            it.drawColor(Color.RED)
            throw IllegalStateException("Child needs a hardware canvas")
        }
        scene.release(475f, 100f)
        val output = Bitmap.createBitmap(180, 220, Bitmap.Config.ARGB_8888)
        scene.draw(Canvas(output), 180, 220, 0f, 12f, 5f) {
            it.drawColor(Color.BLUE)
        }
        assertEquals(Color.BLUE, output.getPixel(3, 90))
    }

    @Test
    fun viewCompletesRefreshWhenContentContainsAHardwareBitmap() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val laidOut = CountDownLatch(1)
            val settled = CountDownLatch(1)
            lateinit var view: PullHandLayout
            scenario.onActivity { activity ->
                val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
                    .copy(Bitmap.Config.HARDWARE, false)
                view = PullHandLayout(activity)
                view.addView(ImageView(activity).apply { setImageBitmap(bitmap) })
                view.setOnRefreshListener { it.complete() }
                view.setOnStateChangedListener { if (it == PullHandLayout.State.IDLE) settled.countDown() }
                view.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
                    if (right > left) laidOut.countDown()
                }
                activity.setContentView(view)
            }
            assertTrue("View must finish layout", laidOut.await(6, TimeUnit.SECONDS))
            scenario.onActivity {
                assertTrue(view.getChildAt(0).width > 0)
                assertTrue(view.refresh())
            }
            assertTrue("Refresh must return to IDLE", settled.await(6, TimeUnit.SECONDS))
        }
    }

    @Test
    fun wheelAtTopLeavesComposeAvailableForAnotherRefresh() {
        ActivityScenario.launch(ComposeDemoActivity::class.java).use { scenario ->
            lateinit var state: PullHandState
            val laidOut = CountDownLatch(1)
            val dispatch = NestedScrollDispatcher()
            val child = object : NestedScrollConnection {}
            scenario.onActivity { activity ->
                activity.setContent {
                    state = rememberPullHandState()
                    PullHandRefresh(onRefresh = {}, state = state, modifier = Modifier.fillMaxSize()) {
                        LazyColumn(Modifier.fillMaxSize().nestedScroll(child, dispatch)
                            .onGloballyPositioned { if (it.size.width > 0) laidOut.countDown() }, overscrollEffect = null) {
                            items(40) { Box(Modifier.height(80.dp)) }
                        }
                    }
                }
            }
            assertTrue("Scroll hierarchy must be attached", laidOut.await(10, TimeUnit.SECONDS))
            scenario.onActivity { activity ->
                val consumed = dispatch.dispatchPostScroll(Offset.Zero, Offset(0f, 160f), NestedScrollSource.UserInput)
                assertEquals("A non-touch scroll must pass through", Offset.Zero, consumed)
                assertEquals(PullHandPhase.Idle, state.phase)

                val window = activity.window.decorView
                val pointer = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE }
                val position = MotionEvent.PointerCoords().apply {
                    x = window.width / 2f
                    y = window.height / 2f
                    setAxisValue(MotionEvent.AXIS_VSCROLL, 5f)
                }
                val now = SystemClock.uptimeMillis()
                val scroll = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1,
                    arrayOf(pointer), arrayOf(position), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
                try {
                    activity.dispatchGenericMotionEvent(scroll)
                } finally {
                    scroll.recycle()
                }
            }
            // Compose processes wheel deltas asynchronously.
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                assertEquals(PullHandPhase.Idle, state.phase)
                assertTrue(state.refresh())
            }
        }
    }
}
