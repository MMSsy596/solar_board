package com.pawboard.keyboard.layout

import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.LayoutConfig
import com.pawboard.keyboard.config.MascotConfig
import com.pawboard.keyboard.config.OneHandedMode
import kotlin.math.max

object KeyboardLayoutBuilder {
    fun computeTotalHeightPx(layout: LayoutConfig, density: Float): Float {
        val toolbar = if (layout.showToolbar) layout.toolbarHeightDp else 0f
        val extraNumber = if (layout.showNumberRow) 38f else 0f
        val extraUtility = if (layout.showUtilityRow) 40f else 0f
        val totalDp = toolbar + layout.keyboardHeightDp + extraNumber + extraUtility + layout.bottomPaddingDp
        return max(120f, totalDp * density)
    }

    fun build(
        widthPx: Float,
        density: Float,
        layout: LayoutConfig,
        mascot: MascotConfig,
        page: KeyboardPage,
        shifted: Boolean,
        inputMode: InputMode,
        enterLabel: String = "Gửi"
    ): KeyboardGeometry {
        val safeWidth = max(100f, widthPx)
        val totalHeightPx = computeTotalHeightPx(layout, density)
        val panelTopPx = 0f

        // One-handed mode shrinks active typing surface to 78% width, docked left or right
        val activeLeftPx: Float
        val activeRightPx: Float
        val gutterBounds: RectBounds?
        val swapBounds: RectBounds?
        val expandBounds: RectBounds?
        when (layout.oneHandedMode) {
            OneHandedMode.LEFT -> {
                activeLeftPx = 0f
                activeRightPx = safeWidth * 0.78f
                gutterBounds = RectBounds(activeRightPx, panelTopPx, safeWidth, totalHeightPx)
            }
            OneHandedMode.RIGHT -> {
                activeLeftPx = safeWidth * 0.22f
                activeRightPx = safeWidth
                gutterBounds = RectBounds(0f, panelTopPx, activeLeftPx, totalHeightPx)
            }
            OneHandedMode.OFF -> {
                activeLeftPx = 0f
                activeRightPx = safeWidth
                gutterBounds = null
            }
        }
        val activeWidth = max(80f, activeRightPx - activeLeftPx)
        if (gutterBounds != null) {
            val gCx = gutterBounds.centerX
            val btnR = minOf(gutterBounds.width * 0.34f, 22f * density)
            val midY = totalHeightPx * 0.44f
            swapBounds = RectBounds(gCx - btnR, midY - btnR * 2.4f, gCx + btnR, midY - btnR * 0.4f)
            expandBounds = RectBounds(gCx - btnR, midY + btnR * 0.4f, gCx + btnR, midY + btnR * 2.4f)
        } else {
            swapBounds = null
            expandBounds = null
        }

        val toolbarHeightPx = if (layout.showToolbar) layout.toolbarHeightDp * density else 0f
        val toolbarBounds = if (layout.showToolbar) {
            RectBounds(activeLeftPx, panelTopPx, activeRightPx, panelTopPx + toolbarHeightPx)
        } else {
            null
        }

        val hPad = layout.horizontalPaddingDp * density * (if (layout.oneHandedMode == OneHandedMode.OFF) 1f else 0.55f)
        val gapX = layout.keyGapXDp * density * (if (layout.oneHandedMode == OneHandedMode.OFF) 1f else 0.78f)
        val gapY = layout.keyGapYDp * density
        val bottomPadPx = layout.bottomPaddingDp * density
        val utilityHeightPx = if (layout.showUtilityRow) 40f * density else 0f

        val keysAreaTopPx = panelTopPx + toolbarHeightPx + gapY * 0.6f
        val keysAreaBottomPx = totalHeightPx - bottomPadPx - utilityHeightPx - gapY * 0.4f
        val availableKeysHeight = max(80f, keysAreaBottomPx - keysAreaTopPx)

        val rows = buildRows(
            page = page,
            shifted = shifted,
            inputMode = inputMode,
            showNumberRow = layout.showNumberRow,
            showLanguageKey = layout.showLanguageKey,
            enterLabel = enterLabel
        )

        val totalGapsY = gapY * max(0, rows.size - 1)
        val usableRowsHeight = max(40f, availableKeysHeight - totalGapsY)
        val rowWeights = rows.mapIndexed { index, _ ->
            if (index == rows.lastIndex) layout.bottomRowScale else 1.0f
        }
        val rowWeightSum = rowWeights.sum()

        val keyRects = mutableListOf<KeyRect>()
        var curY = keysAreaTopPx
        rows.forEachIndexed { rowIndex, row ->
            val rowHeight = usableRowsHeight * (rowWeights[rowIndex] / rowWeightSum)
            val totalWeight = row.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
            val visibleCount = row.count { !it.isSpacer }
            val usableRowWidth = max(40f, activeWidth - hPad * 2f - gapX * max(0, visibleCount - 1))

            var curX = activeLeftPx + hPad
            val nonSpacerIndices = row.indices.filter { !row[it].isSpacer }
            val lastVisibleIdx = nonSpacerIndices.lastOrNull() ?: -1

            row.forEachIndexed { idx, spec ->
                val rawWidth = usableRowWidth * (spec.weight / totalWeight)
                if (spec.isSpacer) {
                    curX += rawWidth
                } else {
                    val right = if (idx == lastVisibleIdx) activeRightPx - hPad else curX + rawWidth
                    keyRects.add(
                        KeyRect(
                            spec = spec,
                            bounds = RectBounds(curX, curY, max(curX + 4f, right), curY + rowHeight)
                        )
                    )
                    curX = right + gapX
                }
            }
            curY += rowHeight + gapY
        }

        // Optional utility row (globe / studio / voice) matching the bottom row in the reference video
        if (layout.showUtilityRow) {
            val utilTop = totalHeightPx - bottomPadPx - utilityHeightPx
            val utilSize = utilityHeightPx * 0.9f
            keyRects.add(
                KeyRect(
                    spec = KeySpec("globe", "🌐", type = KeyType.GLOBE, weight = 1f, isModifier = false),
                    bounds = RectBounds(activeLeftPx + hPad + 4f * density, utilTop, activeLeftPx + hPad + 4f * density + utilSize, utilTop + utilSize)
                )
            )
            keyRects.add(
                KeyRect(
                    spec = KeySpec("studio", "⚙", type = KeyType.VOICE_OR_STUDIO, weight = 1f, isModifier = false),
                    bounds = RectBounds(
                        activeRightPx - hPad - 4f * density - utilSize,
                        utilTop,
                        activeRightPx - hPad - 4f * density,
                        utilTop + utilSize
                    )
                )
            )
        }

        val mascotAnchorX = (activeLeftPx + activeWidth * mascot.positionRatio)
            .coerceIn(activeLeftPx + 26f * density, activeRightPx - 26f * density)
        val mascotAnchorY = if (toolbarBounds != null) {
            toolbarBounds.bottom - 2f * density
        } else {
            keysAreaTopPx
        }

        // Dynamically distribute toolbar icons around the mascot gap so ZERO icons ever hide behind the pet!
        val toolbarButtons = if (toolbarBounds != null) {
            val actions = if (layout.oneHandedMode == OneHandedMode.OFF) {
                listOf(
                    ToolbarAction.THEMES,
                    ToolbarAction.MASCOTS,
                    ToolbarAction.UNDO,
                    ToolbarAction.CLIPBOARD,
                    ToolbarAction.MEDIA,
                    ToolbarAction.TRANSLATE,
                    ToolbarAction.VOICE,
                    ToolbarAction.LAYOUT_QUICK,
                    ToolbarAction.OPEN_STUDIO
                )
            } else {
                listOf(
                    ToolbarAction.UNDO,
                    ToolbarAction.CLIPBOARD,
                    ToolbarAction.MEDIA,
                    ToolbarAction.TRANSLATE,
                    ToolbarAction.VOICE,
                    ToolbarAction.LAYOUT_QUICK
                )
            }
            val padX = 6f * density
            if (!mascot.enabled) {
                val btnW = (activeWidth - padX * 2f) / actions.size
                actions.mapIndexed { i, action ->
                    val left = activeLeftPx + padX + i * btnW
                    ToolbarButtonSpec(action, RectBounds(left, toolbarBounds.top, left + btnW, toolbarBounds.bottom))
                }
            } else {
                val gapHalf = 28f * density * mascot.scale.coerceIn(0.75f, 1.35f)
                val leftZoneW = (mascotAnchorX - gapHalf - (activeLeftPx + padX)).coerceAtLeast(0f)
                val rightZoneStart = (mascotAnchorX + gapHalf).coerceAtMost(activeRightPx - padX)
                val rightZoneW = (activeRightPx - padX - rightZoneStart).coerceAtLeast(0f)
                val totalFreeW = (leftZoneW + rightZoneW).coerceAtLeast(1f)

                val minBtn = if (layout.oneHandedMode == OneHandedMode.OFF) 28f * density else 28f * density
                val maxLeftCount = (leftZoneW / minBtn).toInt().coerceIn(0, actions.size)
                val maxRightCount = (rightZoneW / minBtn).toInt().coerceIn(0, actions.size)

                val desiredLeft = kotlin.math.round(actions.size * (leftZoneW / totalFreeW)).toInt()
                    .coerceIn(0, actions.size)
                val leftCount = when {
                    desiredLeft > maxLeftCount -> maxLeftCount
                    actions.size - desiredLeft > maxRightCount -> (actions.size - maxRightCount).coerceAtLeast(0)
                    else -> desiredLeft
                }
                val rightCount = actions.size - leftCount

                buildList {
                    if (leftCount > 0 && leftZoneW > 0f) {
                        val bw = leftZoneW / leftCount
                        for (i in 0 until leftCount) {
                            val l = activeLeftPx + padX + i * bw
                            add(ToolbarButtonSpec(actions[i], RectBounds(l, toolbarBounds.top, l + bw, toolbarBounds.bottom)))
                        }
                    }
                    if (rightCount > 0 && rightZoneW > 0f) {
                        val bw = rightZoneW / rightCount
                        for (i in 0 until rightCount) {
                            val l = rightZoneStart + i * bw
                            add(ToolbarButtonSpec(actions[leftCount + i], RectBounds(l, toolbarBounds.top, l + bw, toolbarBounds.bottom)))
                        }
                    }
                }
            }
        } else {
            emptyList()
        }

        return KeyboardGeometry(
            widthPx = safeWidth,
            heightPx = totalHeightPx,
            panelTopPx = panelTopPx,
            toolbarBounds = toolbarBounds,
            keysAreaTopPx = keysAreaTopPx,
            keysAreaBottomPx = keysAreaBottomPx,
            bottomPaddingPx = bottomPadPx,
            mascotAnchorX = mascotAnchorX,
            mascotAnchorY = mascotAnchorY,
            keys = keyRects,
            toolbarButtons = toolbarButtons,
            activeLeftPx = activeLeftPx,
            activeRightPx = activeRightPx,
            oneHandedGutterBounds = gutterBounds,
            oneHandedSwapBounds = swapBounds,
            oneHandedExpandBounds = expandBounds
        )
    }

    private fun buildRows(
        page: KeyboardPage,
        shifted: Boolean,
        inputMode: InputMode,
        showNumberRow: Boolean,
        showLanguageKey: Boolean,
        enterLabel: String
    ): List<List<KeySpec>> {
        val rows = mutableListOf<List<KeySpec>>()

        if (showNumberRow && page == KeyboardPage.ALPHA) {
            rows.add("1234567890".map { ch ->
                KeySpec("num_$ch", ch.toString(), ch.toString())
            })
        }

        when (page) {
            KeyboardPage.ALPHA -> {
                if (inputMode == InputMode.KO_HANGUL) {
                    val row1 = if (shifted) "ㅃㅉㄸㄲㅆㅛㅕㅑㅒㅖ" else "ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ"
                    rows.add(row1.map { KeySpec("ko_$it", it.toString(), it.toString()) })
                    rows.add(buildList {
                        add(KeySpec("sp_l", "", isSpacer = true, weight = 0.45f))
                        "ㅁㄴㅇㄹㅎㅗㅓㅏㅣ".forEach { add(KeySpec("ko_$it", it.toString(), it.toString())) }
                        add(KeySpec("sp_r", "", isSpacer = true, weight = 0.45f))
                    })
                    rows.add(buildList {
                        add(KeySpec("shift", "⇧", type = KeyType.SHIFT, weight = 1.45f, isModifier = true))
                        "ㅋㅌㅊㅍㅠㅜㅡ".forEach { add(KeySpec("ko_$it", it.toString(), it.toString())) }
                        add(KeySpec("backspace", "⌫", type = KeyType.BACKSPACE, weight = 1.45f, isModifier = true))
                    })
                } else {
                    val digits = "1234567890"
                    rows.add("qwertyuiop".mapIndexed { idx, ch ->
                        charKey(ch, shifted, if (showNumberRow) "" else digits[idx].toString())
                    })
                    rows.add(buildList {
                        add(KeySpec("sp_l", "", isSpacer = true, weight = 0.45f))
                        "asdfghjkl".forEach { add(charKey(it, shifted)) }
                        add(KeySpec("sp_r", "", isSpacer = true, weight = 0.45f))
                    })
                    rows.add(buildList {
                        add(KeySpec("shift", "⇧", type = KeyType.SHIFT, weight = 1.45f, isModifier = true))
                        "zxcvbnm".forEach { add(charKey(it, shifted)) }
                        add(KeySpec("backspace", "⌫", type = KeyType.BACKSPACE, weight = 1.45f, isModifier = true))
                    })
                }
                rows.add(buildBottomRow(modeKey = KeySpec("sym1", "123", type = KeyType.MODE_SYMBOLS_1, weight = 1.55f, isModifier = true), inputMode = inputMode, showLanguageKey = showLanguageKey, enterLabel = enterLabel))
            }
            KeyboardPage.SYMBOLS_1 -> {
                rows.add("1234567890".map { KeySpec("s1_$it", it.toString(), it.toString()) })
                rows.add(listOf("@", "#", "$", "%", "&", "-", "+", "(", ")").map { KeySpec("s1_$it", it, it) })
                rows.add(buildList {
                    add(KeySpec("sym2", "=\\<", type = KeyType.MODE_SYMBOLS_2, weight = 1.45f, isModifier = true))
                    listOf("*", "\"", "'", ":", ";", "!", "?").forEach { add(KeySpec("s1_$it", it, it)) }
                    add(KeySpec("backspace", "⌫", type = KeyType.BACKSPACE, weight = 1.45f, isModifier = true))
                })
                rows.add(buildBottomRow(modeKey = KeySpec("abc", "ABC", type = KeyType.MODE_ALPHA, weight = 1.55f, isModifier = true), inputMode = inputMode, showLanguageKey = showLanguageKey, enterLabel = enterLabel))
            }
            KeyboardPage.SYMBOLS_2 -> {
                rows.add(listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "△").map { KeySpec("s2_$it", it, it) })
                rows.add(listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}").map { KeySpec("s2_$it", it, it) })
                rows.add(buildList {
                    add(KeySpec("sym1", "123", type = KeyType.MODE_SYMBOLS_1, weight = 1.45f, isModifier = true))
                    listOf("\\", "©", "®", "™", "✓", "[", "]").forEach { add(KeySpec("s2_$it", it, it)) }
                    add(KeySpec("backspace", "⌫", type = KeyType.BACKSPACE, weight = 1.45f, isModifier = true))
                })
                rows.add(buildBottomRow(modeKey = KeySpec("abc", "ABC", type = KeyType.MODE_ALPHA, weight = 1.55f, isModifier = true), inputMode = inputMode, showLanguageKey = showLanguageKey, enterLabel = enterLabel))
            }
            KeyboardPage.NUMBER_PAD -> {
                rows.add(listOf(
                    KeySpec("np_1", "1", "1", weight = 1.2f),
                    KeySpec("np_2", "2", "2", weight = 1.2f),
                    KeySpec("np_3", "3", "3", weight = 1.2f),
                    KeySpec("np_minus", "-", "-", weight = 1.0f, isModifier = true)
                ))
                rows.add(listOf(
                    KeySpec("np_4", "4", "4", weight = 1.2f),
                    KeySpec("np_5", "5", "5", weight = 1.2f),
                    KeySpec("np_6", "6", "6", weight = 1.2f),
                    KeySpec("np_plus", "+", "+", weight = 1.0f, isModifier = true)
                ))
                rows.add(listOf(
                    KeySpec("np_7", "7", "7", weight = 1.2f),
                    KeySpec("np_8", "8", "8", weight = 1.2f),
                    KeySpec("np_9", "9", "9", weight = 1.2f),
                    KeySpec("backspace", "⌫", type = KeyType.BACKSPACE, weight = 1.0f, isModifier = true)
                ))
                rows.add(listOf(
                    KeySpec("np_abc", "ABC", type = KeyType.MODE_ALPHA, weight = 1.2f, isModifier = true),
                    KeySpec("np_0", "0", "0", weight = 1.2f),
                    KeySpec("np_dot", ".", ".", weight = 1.2f),
                    KeySpec("enter", enterLabel, "\n", type = KeyType.ENTER, weight = 1.0f, isAccent = true)
                ))
            }
        }
        return rows
    }

    private fun buildBottomRow(
        modeKey: KeySpec,
        inputMode: InputMode,
        showLanguageKey: Boolean,
        enterLabel: String
    ): List<KeySpec> = buildList {
        add(modeKey)
        add(KeySpec("comma", ",", ",", longPressOutput = ""))
        add(KeySpec("space", inputMode.spaceTitle, " ", type = KeyType.SPACE, weight = if (showLanguageKey) 3.7f else 4.7f))
        if (showLanguageKey) {
            val nextMode = inputMode.next()
            val langLabel = "${inputMode.label}/${nextMode.label}"
            add(KeySpec("lang", langLabel, type = KeyType.LANGUAGE, weight = 1.2f, isModifier = true))
        }
        add(KeySpec("dot", ".", ".", longPressOutput = "?"))
        add(KeySpec("enter", enterLabel, "\n", type = KeyType.ENTER, weight = 1.9f, isAccent = true))
    }

    private fun charKey(ch: Char, shifted: Boolean, longPress: String = ""): KeySpec {
        val display = if (shifted) ch.uppercaseChar().toString() else ch.toString()
        return KeySpec("ch_$ch", display, display, KeyType.CHAR, longPressOutput = longPress)
    }
}
