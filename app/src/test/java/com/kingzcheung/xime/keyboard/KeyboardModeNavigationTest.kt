package com.kingzcheung.xime.keyboard

import org.junit.Assert.*
import org.junit.Test

class KeyboardModeNavigationTest {
    @Test fun mergeUsesOneTextKeyAndPreservesBothSecondaryTargets() {
        assertEquals(listOf(1), modeSlotOrder(swapped = false, cycleEnabled = true))
        assertEquals(listOf(1), modeSlotOrder(swapped = true, cycleEnabled = true))
        for (label in listOf("中文", "ABC", "あいう", "한국어")) {
            assertEquals(KeyboardModeTarget("?123", "symbol"), modeSlotTarget(KeyboardInputPage.TEXT, 1, label, true))
            for (page in listOf(KeyboardInputPage.SYMBOLS, KeyboardInputPage.NUMBERS)) for (slot in 1..2) {
                assertEquals(modeSlotTarget(page, slot, label), modeSlotTarget(page, slot, label, true))
            }
        }
    }

    @Test fun turningMergeOffRestoresBothIndependentTargetsOnEveryPage() {
        assertEquals(listOf(1, 2), modeSlotOrder(swapped = false))
        for (page in KeyboardInputPage.entries) for (slot in 1..2) {
            assertEquals(modeSlotTarget(page, slot, "中文"), modeSlotTarget(page, slot, "中文", false))
        }
    }

    @Test fun allSixTransitionsUseTheTwoFixedSlots() {
        for (label in listOf("中文", "ABC", "あいう")) {
            assertEquals(listOf(KeyboardModeTarget("!@#", "symbol"), KeyboardModeTarget("123", "number")),
                (1..2).map { modeSlotTarget(KeyboardInputPage.TEXT, it, label) })
            assertEquals(listOf(KeyboardModeTarget(label, "abc"), KeyboardModeTarget("123", "number")),
                (1..2).map { modeSlotTarget(KeyboardInputPage.SYMBOLS, it, label) })
            assertEquals(listOf(KeyboardModeTarget(label, "abc"), KeyboardModeTarget("!@#", "symbol")),
                (1..2).map { modeSlotTarget(KeyboardInputPage.NUMBERS, it, label) })
        }
    }

    @Test fun commonPageUsesTheOriginalLanguageAndHasNoDuplicateKeys() {
        for (label in listOf("中文", "ABC", "あいう")) {
            val symbols = commonSymbolsFor(label)
            // 48 个单个符号，另加成对键（12-04）。
            assertEquals(48, symbols.count { com.kingzcheung.xime.service.PairedSymbols.wholePairCaret(it) == null })
            assertTrue(label, "℃" in symbols) // 用户 11-25：常用里要有 ℃
            assertEquals(symbols.size, symbols.distinct().size)
        }
        assertTrue(commonSymbolsFor("ABC").take(8).containsAll(listOf("?", "!", ",", ".")))
        assertTrue(commonSymbolsFor("中文").take(8).containsAll(listOf("？", "！", "，", "。")))
        assertTrue(commonSymbolsFor("あいう").take(8).containsAll(listOf("、", "。", "ー", "・")))
    }

    /** 他 12-04（照三星）：成对键紧跟着单个的开头、结尾，单个的仍在；中文第二排是引号、圆括号各一组。 */
    @Test fun everyWholePairKeyIsFollowedByItsTwoSingleHalves() {
        for (label in listOf("中文", "ABC", "あいう")) {
            val symbols = commonSymbolsFor(label)
            val pairs = symbols.withIndex().filter { com.kingzcheung.xime.service.PairedSymbols.wholePairCaret(it.value) != null }
            assertTrue(label, pairs.isNotEmpty())
            for ((index, pair) in pairs) {
                assertEquals("$label $pair", listOf(pair.take(1), pair.drop(1)), symbols.subList(index + 1, index + 3))
            }
        }
        assertEquals(listOf("“”", "“", "”", "（）", "（", "）"), commonSymbolsFor("中文").subList(6, 12))
        // 手机一排 6 个：第三排 ；… 书名号 ～，第四排方括号、单引号。
        assertEquals(listOf("；", "…", "《》", "《", "》", "～"), commonSymbolsFor("中文").subList(12, 18))
        assertEquals(listOf("【】", "【", "】", "‘’", "‘", "’"), commonSymbolsFor("中文").subList(18, 24))
    }

    @Test fun nestedSecondaryPagesNeverBecomeTheReturnDestination() {
        for (main in MainType.entries) {
            val text = KeyboardPage.Main(main)
            val number = KeyboardPage.Panel(PanelType.NUMBER, main)
            val symbol = KeyboardPage.Overlay(OverlayRoute.Symbol, emptyList(), number)
            val tool = KeyboardPage.Overlay(OverlayRoute.Menu, listOf(OverlayRoute.Symbol), symbol)
            for (page in listOf(text, number, symbol, tool)) assertEquals(main, page.textMainType())
        }
    }

    @Test fun toolsKeepTheExactUnderlyingInputSurfaceIncludingNumberAndHandwriting() {
        val surfaces = MainType.entries.map { KeyboardPage.Main(it) } +
            PanelType.entries.map { KeyboardPage.Panel(it, MainType.HANDWRITING) }
        val routes = listOf(OverlayRoute.Menu, OverlayRoute.SchemaList, OverlayRoute.Clipboard(),
            OverlayRoute.Emoji, OverlayRoute.Symbol, OverlayRoute.Edit, OverlayRoute.SplitWords("文字"),
            OverlayRoute.ClipboardTranslate("文字"), OverlayRoute.ToolbarCustomize, OverlayRoute.ToolPanel)
        for (surface in surfaces) {
            assertSame(surface, surface.underlyingPage())
            for (route in routes) {
                val overlay = KeyboardPage.Overlay(route, emptyList(), surface)
                val nested = KeyboardPage.Overlay(OverlayRoute.Menu, listOf(route), overlay)
                assertSame(surface, overlay.underlyingPage())
                assertSame(surface, nested.underlyingPage())
            }
        }
    }

    @Test fun swappedModeKeysPutNumbersOnTheLeftOfTheTextKeyboard() {
        org.junit.Assert.assertEquals(listOf(1, 2), modeSlotOrder(false))
        org.junit.Assert.assertFalse(com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences().swapModeKeys)
        val order = modeSlotOrder(true)
        org.junit.Assert.assertEquals(listOf("123", "!@#"), order.map { modeSlotTarget(KeyboardInputPage.TEXT, it, "中").label })
    }
}
