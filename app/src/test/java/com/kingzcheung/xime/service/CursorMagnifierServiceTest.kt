package com.kingzcheung.xime.service

import android.graphics.Matrix
import android.text.SegmentFinder
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.TextBoundsInfo
import android.view.inputmethod.TextBoundsInfoResult
import androidx.compose.runtime.mutableStateOf
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.ui.keyboard.CursorMagnifierText
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.annotation.Config
import java.util.concurrent.Executor
import java.util.function.Consumer

/** Exercises [CursorMagnifierController] directly without starting the service's native input engine. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class)
class CursorMagnifierServiceTest {
    private val state = mutableStateOf(InputUIState(inputSessionId = 7L))
    private val connection = mock<InputConnection> {
        on { requestCursorUpdates(any(), any()) } doReturn true
    }
    private var hardwareUpdatesRequested = 0
    private val controller = CursorMagnifierController(
        currentSessionId = { state.value.inputSessionId },
        currentInputTarget = { state.value.inputTarget },
        currentInputConnection = { connection },
        requestHardwareCursorUpdates = { hardwareUpdatesRequested++; connection.requestCursorUpdates(0) },
        internalActiveEnd = { null },
    )
    private val monitoring = InputConnection.CURSOR_UPDATE_IMMEDIATE or InputConnection.CURSOR_UPDATE_MONITOR

    @Test fun hidingStopsProductionMonitoringAndDropsGeometryUntilANewGesture() {
        controller.updateVisibility(true)
        verifyNoInteractions(connection)
        controller.track(7L, true)
        verify(connection).requestCursorUpdates(eq(monitoring), any())
        val info = CursorAnchorInfo.Builder().setMatrix(Matrix()).setSelectionRange(16, 16).build()
        controller.onCursorAnchorInfo(info, 16)
        controller.updateVisibility(false)
        assertFalse(controller.visible)
        assertEquals(1L, controller.visibilityEpoch)
        assertFalse(controller.active)
        assertFalse(controller.monitoring)
        assertNull(controller.anchor)
        assertNull(controller.anchorInfo)
        assertNull(controller.line)
        assertEquals(-1, controller.lineCaret)
        inOrder(connection) {
            verify(connection).requestCursorUpdates(eq(monitoring), any())
            verify(connection).requestCursorUpdates(0)
        }
        clearInvocations(connection)

        // A delayed composition callback must not turn tracking back on while hidden.
        controller.track(7L, true)
        controller.updateVisibility(false)
        controller.updateVisibility(true)
        verifyNoInteractions(connection)
        assertEquals(1L, controller.visibilityEpoch)
        assertFalse(controller.active)
        controller.track(7L, true)
        controller.track(7L, true)
        verify(connection, times(1)).requestCursorUpdates(eq(monitoring), any())
        controller.track(7L, false)
        verify(connection).requestCursorUpdates(0)
    }

    @Test fun staleSessionCallbacksCannotStartOrStopTheCurrentGesture() {
        controller.updateVisibility(true)
        controller.track(6L, true)
        verifyNoInteractions(connection)
        controller.track(7L, true)
        clearInvocations(connection)
        controller.track(6L, false)
        controller.track(6L, true)
        assertTrue(controller.active)
        verifyNoInteractions(connection)
        controller.track(7L, false)
        verify(connection).requestCursorUpdates(0)
    }

    @Test fun identicalCursorAnchorInfoPreservesCachedLineAndTextPreview() = runTest {
        val lines = SegmentFinder.PrescribedSegmentFinder(intArrayOf(0, 4))
        val chars = SegmentFinder.PrescribedSegmentFinder(IntArray(8) { (it + 1) / 2 })
        val bounds = FloatArray(16) { index ->
            val charIndex = index / 4
            when (index % 4) {
                0 -> charIndex * 10f
                1 -> 0f
                2 -> (charIndex + 1) * 10f
                else -> 20f
            }
        }
        val textBounds = TextBoundsInfo.Builder(0, 4)
            .setMatrix(Matrix())
            .setCharacterBounds(bounds).setCharacterFlags(IntArray(4)).setCharacterBidiLevel(IntArray(4))
            .setLineSegmentFinder(lines).setGraphemeSegmentFinder(chars).setWordSegmentFinder(lines).build()
        whenever(connection.requestTextBoundsInfo(any(), any(), any())).doAnswer { call ->
            call.getArgument<Executor>(1).execute {
                call.getArgument<Consumer<TextBoundsInfoResult>>(2)
                    .accept(TextBoundsInfoResult(TextBoundsInfoResult.CODE_SUCCESS, textBounds))
            }
        }
        val info = CursorAnchorInfo.Builder().setMatrix(Matrix())
            .setSelectionRange(2, 2)
            .setInsertionMarkerLocation(20f, 0f, 10f, 20f, CursorAnchorInfo.FLAG_HAS_VISIBLE_REGION)
            .build()
        controller.updateVisibility(true)
        controller.track(7L, true)
        controller.onCursorAnchorInfo(info, 2)
        val line1 = controller.readVisualLine(connection, 2)
        assertEquals(0 until 4, line1)
        val preview = CursorMagnifierText("abcd", 2)
        controller.cacheText(connection, 2..2, 2, line1!!, preview)

        // Identical CursorAnchorInfo (new instance, equal content) must not invalidate line or text cache.
        val identicalInfo = CursorAnchorInfo.Builder().setMatrix(Matrix())
            .setSelectionRange(2, 2)
            .setInsertionMarkerLocation(20f, 0f, 10f, 20f, CursorAnchorInfo.FLAG_HAS_VISIBLE_REGION)
            .build()
        controller.onCursorAnchorInfo(identicalInfo, 2)
        assertEquals(0 until 4, controller.readVisualLine(connection, 2))
        verify(connection, times(1)).requestTextBoundsInfo(any(), any(), any())
        assertEquals(preview, controller.cachedText(connection, 2..2, 2, line1))

        // Selection change invalidates text cache.
        controller.onSelectionChanged()
        assertNull(controller.cachedText(connection, 2..2, 2, line1))
    }
}
