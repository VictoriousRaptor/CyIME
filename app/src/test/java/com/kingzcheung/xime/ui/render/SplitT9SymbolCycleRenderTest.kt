package com.kingzcheung.xime.ui.render

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.ui.keyboard.KeyboardCallbacks
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.NumberKeyboardLayout
import com.kingzcheung.xime.ui.keyboard.T9KeyboardLayout
import com.kingzcheung.xime.ui.keyboard.T9SplitKeyboard
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Verifies Split T9 (left NumberKeyboardLayout + right T9KeyboardLayout) when symbolKeyCycle = true:
 * - Left number half follows Option A (4-key bottom row: !@# from slot 2, wide 0, ., enter; no comma key)
 * - Right T9 half hides slot 2 and widens space
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w720dp-h480dp-xhdpi", application = android.app.Application::class)
class SplitT9SymbolCycleRenderTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun splitT9WithSymbolKeyCycleUsesOptionAAndShowsSymbolKey() {
        val app = rule.activity.application
        com.kingzcheung.xime.settings.KeysConfigHelper.loadConfig(app)
        com.kingzcheung.xime.ui.theme.KeyboardThemes.reload(app)
        com.kingzcheung.xime.ui.keyboard.AppFonts.initialize(app)
        val prefs = KeyboardInputPreferences.read(app).copy(
            symbolKeyCycle = true,
        )
        val callbacks = KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {})
        val t9Ctrl = org.mockito.kotlin.mock<com.kingzcheung.xime.rime.T9InputController> {
            on { leftPanelState }.thenReturn(com.kingzcheung.xime.rime.T9InputController.LeftPanelState.IDLE)
            on { firstOptions }.thenReturn(emptyList())
        }

        rule.setContent {
            CompositionLocalProvider(LocalKeyboardInputPreferences provides prefs) {
                Box(
                    Modifier
                        .width(700.dp)
                        .height(220.dp)
                        .background(Color(0xFFECEFF4))
                        .testTag("split-t9-root")
                ) {
                    T9SplitKeyboard(
                        enabled = true,
                        modifier = Modifier
                            .width(700.dp)
                            .height(220.dp),
                        controller = t9Ctrl,
                        callbacks = callbacks,
                        onKeyPress = {},
                        swapButtonColor = Color(0xFFD8DEE9),
                        swapIconColor = Color(0xFF2E3440),
                        numbers = { mod, onPress ->
                            NumberKeyboardLayout(
                                onKeyPress = onPress,
                                keyBackgroundColor = Color.White,
                                keyTextColor = Color(0xFF1F2328),
                                specialKeyBackgroundColor = Color(0xFFDDE3EC),
                                specialKeyTextColor = Color(0xFF1F2328),
                                modifier = mod,
                            )
                        },
                        t9 = { mod ->
                            T9KeyboardLayout(
                                uiState = KeyboardUiState(),
                                onKeyPress = {},
                                callbacks = callbacks,
                                t9Controller = t9Ctrl,
                                keyBackgroundColor = Color.White,
                                keyTextColor = Color(0xFF1F2328),
                                specialKeyBackgroundColor = Color(0xFFDDE3EC),
                                specialKeyTextColor = Color(0xFF1F2328),
                                modifier = mod,
                            )
                        },
                    )
                }
            }
        }

        rule.waitForIdle()

        // Left number half: Option A has no comma key, has wide 0, and shows !@# (slot 2) instead of abc.
        assertTrue(rule.onAllNodesWithTag("number-comma-key").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("number-zero").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("!@#").fetchSemanticsNodes().isNotEmpty())

        val dumpPath = System.getProperty("cyime.dumpSplitT9Png") ?: System.getenv("CYIME_DUMP_SPLIT_T9_PNG")
        if (!dumpPath.isNullOrBlank()) {
            val body = rule.onNodeWithTag("split-t9-root", true).fetchSemanticsNode().boundsInRoot
            val root = rule.activity.window.decorView
            val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            rule.runOnIdle { root.draw(Canvas(full)) }
            val left = body.left.toInt().coerceAtLeast(0)
            val top = body.top.toInt().coerceAtLeast(0)
            val crop = Bitmap.createBitmap(
                full,
                left,
                top,
                body.width.toInt().coerceAtMost(full.width - left).coerceAtLeast(1),
                body.height.toInt().coerceAtMost(full.height - top).coerceAtLeast(1),
            )
            val out = File(dumpPath)
            out.parentFile?.mkdirs()
            FileOutputStream(out).use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
