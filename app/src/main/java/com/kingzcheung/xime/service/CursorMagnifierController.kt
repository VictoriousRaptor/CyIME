package com.kingzcheung.xime.service

import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kingzcheung.xime.ui.keyboard.CursorMagnifierText

/**
 * Coordinates cursor-magnifier visibility, host anchor monitoring, visual-line lookup, and
 * stationary text-preview caching for [XimeInputMethodService].
 */
internal class CursorMagnifierController(
    private val currentSessionId: () -> Long,
    private val currentInputTarget: () -> InputTarget,
    private val currentInputConnection: () -> InputConnection?,
    private val requestHardwareCursorUpdates: () -> Unit,
    private val internalActiveEnd: (android.widget.EditText) -> Int?,
    private val uptimeMillis: () -> Long = android.os.SystemClock::uptimeMillis,
) {
    var visible by mutableStateOf(false)
        private set
    var visibilityEpoch by mutableLongStateOf(0L)
        private set
    var active: Boolean = false
        private set
    internal var monitoring: Boolean = false
        private set
    internal var anchor: HardwareCursorAnchor? = null
        private set
    private var requestedAt = 0L
    internal var anchorInfo: CursorAnchorInfo? = null
        private set
    internal var line: IntRange? = null
        private set
    internal var lineCaret: Int = -1
        private set

    private var cachedConnection: InputConnection? = null
    private var cachedSelection: IntRange? = null
    private var cachedActiveEnd: Int = -1
    private var cachedLine: IntRange? = null
    private var cachedAnchorInfo: CursorAnchorInfo? = null
    private var cachedText: CursorMagnifierText? = null

    private fun clearTextCache() {
        cachedConnection = null
        cachedSelection = null
        cachedActiveEnd = -1
        cachedLine = null
        cachedAnchorInfo = null
        cachedText = null
    }

    fun clearGeometry() {
        anchor = null
        anchorInfo = null
        line = null
        lineCaret = -1
        clearTextCache()
    }

    fun reset() {
        active = false
        monitoring = false
        requestedAt = 0L
        clearGeometry()
    }

    fun updateVisibility(visible: Boolean) {
        if (!visible && this.visible) visibilityEpoch++
        this.visible = visible
        if (!visible) track(currentSessionId(), false)
    }

    fun track(session: Long, active: Boolean) {
        if (currentSessionId() != session) return
        if (active && !visible) return
        if (this.active == active) return
        reset()
        this.active = active
        if (active && !currentInputTarget().isInternal) {
            currentInputConnection()?.let { monitoring = requestCursorMagnifierUpdates(it) }
        } else if (!active) requestHardwareCursorUpdates()
    }

    fun onStartInput() {
        reset()
    }

    fun onStartInputView(connection: InputConnection) {
        if (active && !currentInputTarget().isInternal) {
            monitoring = requestCursorMagnifierUpdates(connection)
        }
    }

    fun onSelectionChanged() {
        clearTextCache()
    }

    fun onCursorAnchorInfo(info: CursorAnchorInfo, activeEnd: Int?) {
        if (!active || currentInputTarget().isInternal) return
        val nextAnchor = runCatching { resolveHardwareCursorAnchor(info, activeEnd) }.getOrNull()
        val sameInfo = anchorInfo === info || runCatching { anchorInfo == info }.getOrDefault(false)
        if (sameInfo && nextAnchor == anchor) return
        anchor = nextAnchor
        anchorInfo = info
        line = null
        lineCaret = -1
        clearTextCache()
    }

    suspend fun readVisualLine(connection: InputConnection, caret: Int): IntRange? {
        if (!visible || !active) return null
        val session = currentSessionId()
        val epoch = visibilityEpoch
        val info = anchorInfo ?: return null
        if (caret != info.selectionStart && caret != info.selectionEnd) return null
        if (lineCaret == caret) return line
        val resolvedAnchor = runCatching { resolveHardwareCursorAnchor(info, caret) }.getOrNull() ?: return null
        val resolvedLine = readCursorMagnifierLine(connection, caret, resolvedAnchor, info)
        if (!visible || !active || currentSessionId() != session ||
            visibilityEpoch != epoch || anchorInfo !== info) return null
        lineCaret = caret
        line = resolvedLine
        return resolvedLine
    }

    fun cachedText(connection: InputConnection, selection: IntRange, activeEnd: Int, line: IntRange): CursorMagnifierText? =
        if (cachedText != null && cachedConnection === connection && cachedSelection == selection &&
            cachedActiveEnd == activeEnd && cachedLine == line && cachedAnchorInfo === anchorInfo) cachedText
        else null

    fun cacheText(connection: InputConnection, selection: IntRange, activeEnd: Int, line: IntRange, text: CursorMagnifierText?) {
        if (text != null && anchorInfo != null) {
            cachedConnection = connection
            cachedSelection = selection
            cachedActiveEnd = activeEnd
            cachedLine = line
            cachedAnchorInfo = anchorInfo
            cachedText = text
        } else {
            clearTextCache()
        }
    }

    fun readAnchor(): HardwareCursorAnchor? {
        if (!active) return null
        val target = currentInputTarget()
        if (target.isInternal) {
            val editor = target.editText() ?: return null
            return internalCursorMagnifierAnchor(editor, internalActiveEnd(editor) ?: editor.selectionEnd)
        }
        // Some hosts accept only one-shot requests. Refresh those without blocking gesture dispatch.
        val now = uptimeMillis()
        if (!monitoring && now - requestedAt >= 80) {
            requestedAt = now
            runCatching { currentInputConnection()?.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE) }
        }
        return anchor
    }
}
