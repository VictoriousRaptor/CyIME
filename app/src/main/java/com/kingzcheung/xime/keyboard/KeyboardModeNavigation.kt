package com.kingzcheung.xime.keyboard

/** Input pages share the same navigation, independently of language and text layout. */
enum class KeyboardInputPage { TEXT, SYMBOLS, NUMBERS }

data class KeyboardModeTarget(val label: String, val action: String)

fun modeSlotTarget(page: KeyboardInputPage, slot: Int, textLabel: String, cycleEnabled: Boolean = false): KeyboardModeTarget {
    if (cycleEnabled && page == KeyboardInputPage.TEXT) {
        require(slot == 1)
        return KeyboardModeTarget("?123", "symbol")
    }
    require(slot in 1..2)
    return when {
        slot == 1 && page != KeyboardInputPage.TEXT -> KeyboardModeTarget(textLabel, "abc")
        slot == 1 || page == KeyboardInputPage.NUMBERS -> KeyboardModeTarget("!@#", "symbol")
        else -> KeyboardModeTarget("123", "number")
    }
}

/**
 * 主键盘模式键的顺序：默认 !@# 在左、123 在右，支持对调或合并。
 * 符号和数字页固定从左侧返回，另一个键切换到对方页面。
 */
fun modeSlotOrder(swapped: Boolean, cycleEnabled: Boolean = false): List<Int> = when {
    cycleEnabled -> listOf(1)
    swapped -> listOf(2, 1)
    else -> listOf(1, 2)
}

/** Secondary pages never become the text destination, including nested tool overlays. */
fun KeyboardPage.textMainType(): MainType = when (this) {
    is KeyboardPage.Main -> type
    is KeyboardPage.Panel -> returnTo
    is KeyboardPage.Overlay -> behind.textMainType()
}

/** Tool overlays cover an input surface without replacing it or ending its input mode. */
fun KeyboardPage.underlyingPage(): KeyboardPage = when (this) {
    is KeyboardPage.Overlay -> behind.underlyingPage()
    else -> this
}

/**
 * First page contains everyday punctuation; specialist categories remain available.
 * 后两排是平时也常要、以前得翻分类找的：温度、度数、乘除、约等、箭头、星号等（用户 11-25：常用里连 ℃ 都没有）。
 *
 * 成对键（他 12-04，照三星）：「（）」「“”」这类一格是一整对，点一下出一对、光标停中间（[PairedSymbols.wholePairCaret]）；
 * 紧跟着单个的开头、结尾，单个的照旧只出一个。手机一排 6 格（右边另有删除、锁定、空格一列），按 6 个一排排：
 * 第一排断句标点，第二排引号和圆括号（成对、左、右），第三排 ；… 书名号 ～，第四排方括号、单引号。
 */
fun commonSymbolsFor(textLabel: String): List<String> = when (textLabel) {
    "ABC" -> listOf(".", ",", "?", "!", "'", "\"", ":", ";", "-", "_", "/", "\\",
        "@", "#", "$", "%", "&", "*", "()", "(", ")", "[]", "[", "]", "{}", "{", "}", "<", ">", "~", "+", "=", "`", "…", "°",
        "℃", "^", "|", "€", "£", "¥", "×", "÷", "±", "≈", "≠", "•", "§", "©", "®", "™")
    "あいう" -> listOf("、", "。", "？", "！", "ー", "・", "「」", "「", "」", "『』", "『", "』",
        "（）", "（", "）", "〜", "…", "［］", "［", "］", "：", "；", "／", "＼", "@", "#", "%", "&", "+", "-", "×", "÷", "=", "♡", "♪", "☆",
        "℃", "°", "※", "→", "←", "↑", "↓", "★", "○", "●", "△", "▲", "□", "■", "◎", "〒")
    else -> listOf("，", "。", "？", "！", "、", "：",
        "“”", "“", "”", "（）", "（", "）",
        "；", "…", "《》", "《", "》", "～",
        "【】", "【", "】", "‘’", "‘", "’",
        "—", "·", "@", "#", "￥", "%", "&", "*", "+", "-", "=", "/", "\\",
        "℃", "°", "×", "÷", "±", "≈", "≠", "‰", "√", "※", "→", "←", "☆", "★", "♡", "✓")
}
