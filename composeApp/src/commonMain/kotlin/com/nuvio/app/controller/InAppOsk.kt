package com.nuvio.app.controller

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.nuvio.app.controller.audio.ControllerSoundPlayer
import com.nuvio.app.core.time.EpisodeReleaseDatePlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object InAppOskSettings {
    private var loaded = false
    private val _nativeWindowsKeyboardEnabled = MutableStateFlow(true)
    val nativeWindowsKeyboardEnabled: StateFlow<Boolean> = _nativeWindowsKeyboardEnabled.asStateFlow()

    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        _nativeWindowsKeyboardEnabled.value =
            runCatching { NewArrivalsStorage.loadNativeWindowsKeyboardEnabled() }.getOrDefault(true)
    }

    fun isNativeWindowsKeyboardEnabled(): Boolean {
        ensureLoaded()
        return _nativeWindowsKeyboardEnabled.value
    }

    fun setNativeWindowsKeyboardEnabled(enabled: Boolean) {
        ensureLoaded()
        _nativeWindowsKeyboardEnabled.value = enabled
        runCatching { NewArrivalsStorage.saveNativeWindowsKeyboardEnabled(enabled) }
    }

    fun shouldUseInAppOsk(): Boolean = PlatformVirtualKeyboard.isInAppOskSupported
}

enum class OskShiftMode {
    Off,
    Once,
    Caps,
}

object InAppOskController {
    private const val AUTO_FOCUS_COOLDOWN_AFTER_HIDE_MS = 850L

    private val _isVisible = MutableStateFlow(false)
    val isVisible: StateFlow<Boolean> = _isVisible.asStateFlow()

    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text.asStateFlow()

    private val _cursorPosition = MutableStateFlow(0)
    val cursorPosition: StateFlow<Int> = _cursorPosition.asStateFlow()

    private val _shiftMode = MutableStateFlow(OskShiftMode.Off)
    val shiftMode: StateFlow<OskShiftMode> = _shiftMode.asStateFlow()

    private val _symbolMode = MutableStateFlow(false)
    val symbolMode: StateFlow<Boolean> = _symbolMode.asStateFlow()

    private var getTextCallback: (() -> String)? = null
    private var onTextChangeCallback: ((String) -> Unit)? = null
    private var onSubmitCallback: (() -> Unit)? = null
    private var suppressAutoOpenUntilMs: Long = 0L

    fun registerSession(
        getText: () -> String,
        onTextChange: (String) -> Unit,
        onSubmit: () -> Unit,
    ) {
        getTextCallback = getText
        onTextChangeCallback = onTextChange
        onSubmitCallback = onSubmit
    }

    fun unregisterSession() {
        getTextCallback = null
        onTextChangeCallback = null
        onSubmitCallback = null
        if (_isVisible.value) {
            dismiss(suppressAutoMs = 0L)
        }
    }

    fun syncExternalText(newText: String) {
        if (!_isVisible.value) return
        if (_text.value != newText) {
            _text.value = newText
            _cursorPosition.value = _cursorPosition.value.coerceIn(0, newText.length)
        }
    }

    fun openRegistered(fromAutoFocus: Boolean = false) {
        if (!ControllerManager.isControllerActive.value) return
        if (onTextChangeCallback == null) return
        val now = EpisodeReleaseDatePlatform.nowEpochMs()
        if (fromAutoFocus && now < suppressAutoOpenUntilMs) return
        val initial = getTextCallback?.invoke().orEmpty()
        _text.value = initial
        _cursorPosition.value = initial.length
        _shiftMode.value = OskShiftMode.Off
        _symbolMode.value = false
        _isVisible.value = true
        PlatformVirtualKeyboard.isKeyboardActive = true
    }

    fun insertText(value: String) {
        val current = _text.value
        val pos = _cursorPosition.value.coerceIn(0, current.length)
        val updated = current.substring(0, pos) + value + current.substring(pos)
        _text.value = updated
        _cursorPosition.value = pos + value.length
        onTextChangeCallback?.invoke(updated)
        if (_shiftMode.value == OskShiftMode.Once) {
            _shiftMode.value = OskShiftMode.Off
        }
    }

    fun backspace() {
        val current = _text.value
        val pos = _cursorPosition.value.coerceIn(0, current.length)
        if (pos <= 0 || current.isEmpty()) return
        val updated = current.removeRange(pos - 1, pos)
        _text.value = updated
        _cursorPosition.value = pos - 1
        onTextChangeCallback?.invoke(updated)
    }

    fun moveCursorLeft() {
        val pos = _cursorPosition.value.coerceIn(0, _text.value.length)
        if (pos > 0) _cursorPosition.value = pos - 1
    }

    fun moveCursorRight() {
        val maxPos = _text.value.length
        val pos = _cursorPosition.value.coerceIn(0, maxPos)
        if (pos < maxPos) _cursorPosition.value = pos + 1
    }

    fun toggleShift() {
        _shiftMode.value = when (_shiftMode.value) {
            OskShiftMode.Off -> OskShiftMode.Once
            OskShiftMode.Once -> OskShiftMode.Caps
            OskShiftMode.Caps -> OskShiftMode.Off
        }
    }

    fun toggleSymbols() {
        _symbolMode.value = !_symbolMode.value
    }

    fun submit() {
        onSubmitCallback?.invoke()
        dismiss(suppressAutoMs = AUTO_FOCUS_COOLDOWN_AFTER_HIDE_MS)
    }

    fun dismiss(suppressAutoMs: Long = AUTO_FOCUS_COOLDOWN_AFTER_HIDE_MS) {
        if (!_isVisible.value) return
        if (suppressAutoMs > 0L) {
            suppressAutoOpenUntilMs = EpisodeReleaseDatePlatform.nowEpochMs() + suppressAutoMs
        }
        _isVisible.value = false
        PlatformVirtualKeyboard.isKeyboardActive = false
    }

    fun handleControllerButton(button: XboxButton): Boolean {
        if (!_isVisible.value) return false
        return when (button) {
            XboxButton.X -> {
                ControllerSoundPlayer.playBack()
                backspace()
                true
            }
            XboxButton.Y -> {
                ControllerSoundPlayer.playSelect()
                insertText(" ")
                true
            }
            XboxButton.LB -> {
                ControllerSoundPlayer.playNavigate()
                moveCursorLeft()
                true
            }
            XboxButton.RB -> {
                ControllerSoundPlayer.playNavigate()
                moveCursorRight()
                true
            }
            XboxButton.LT -> {
                ControllerSoundPlayer.playNavigate()
                toggleSymbols()
                true
            }
            XboxButton.LS -> {
                ControllerSoundPlayer.playNavigate()
                toggleShift()
                true
            }
            XboxButton.Menu -> {
                ControllerSoundPlayer.playSelect()
                submit()
                true
            }
            XboxButton.B -> {
                ControllerSoundPlayer.playBack()
                dismiss()
                true
            }
            else -> false
        }
    }
}

private val LettersRows = listOf(
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
    listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
    listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "'"),
    listOf("z", "x", "c", "v", "b", "n", "m", ";", ":", "!"),
)

private val SymbolRows = listOf(
    listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")"),
    listOf("-", "_", "=", "+", "[", "]", "{", "}", "\\", "/"),
    listOf(":", ";", "\"", "'", "<", ">", "?", ",", ".", "@"),
    listOf("~", "`", "|", "&", "*", "(", ")", "_", "-", "+"),
)

private val OskPanelBackground = Color(18, 19, 24, 244)
private val OskKeyBackground = Color.White.copy(alpha = 0.08f)
private val OskUtilityBackground = Color.White.copy(alpha = 0.05f)
private val OskFocusedBackground = Color.White.copy(alpha = 0.22f)
private val OskKeyShape = RoundedCornerShape(10.dp)
private val OskKeyHeight = 50.dp
private val OskKeyGap = 7.dp
private val OskSideColWidth = 96.dp

@Composable
fun BoxScope.InAppOskOverlay(modifier: Modifier = Modifier) {
    val visible by InAppOskController.isVisible.collectAsState()
    val isControllerActive by ControllerManager.isControllerActive.collectAsState()
    val text by InAppOskController.text.collectAsState()
    val cursorPos by InAppOskController.cursorPosition.collectAsState()
    val shiftMode by InAppOskController.shiftMode.collectAsState()
    val symbolMode by InAppOskController.symbolMode.collectAsState()

    LaunchedEffect(visible, isControllerActive) {
        if (visible && !isControllerActive) {
            InAppOskController.dismiss()
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 2 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it / 2 },
        modifier = modifier
            .align(Alignment.BottomCenter)
            .padding(horizontal = 28.dp, vertical = 18.dp)
            .zIndex(95f),
    ) {
        val activeRows = if (symbolMode) SymbolRows else LettersRows
        val isUpper = !symbolMode && shiftMode != OskShiftMode.Off

        Surface(
            modifier = Modifier
                .widthIn(max = 940.dp)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent()
                        }
                    }
                },
            shape = RoundedCornerShape(22.dp),
            color = OskPanelBackground,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            shadowElevation = 24.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OskPreviewHeader(
                    text = text,
                    cursorPos = cursorPos.coerceIn(0, text.length),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    // Left utility rail: #+= (LT), < (LB), Shift (LS)
                    Column(
                        modifier = Modifier.width(OskSideColWidth),
                        verticalArrangement = Arrangement.spacedBy(OskKeyGap),
                    ) {
                        OskUtilityKey(
                            id = "osk_key_symbols",
                            label = if (symbolMode) "ABC" else "#+=",
                            badge = { XboxTriggerBadge("LT") },
                            horizontal = true,
                            highlighted = symbolMode,
                            height = OskKeyHeight,
                            onSelect = { InAppOskController.toggleSymbols() },
                        )
                        OskUtilityKey(
                            id = "osk_key_cursor_left",
                            badge = { XboxBumperBadge("LB") },
                            height = OskKeyHeight * 2 + OskKeyGap,
                            onSelect = { InAppOskController.moveCursorLeft() },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Move cursor left",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        OskUtilityKey(
                            id = "osk_key_shift",
                            badge = { XboxStickBadge("LS") },
                            highlighted = shiftMode != OskShiftMode.Off,
                            height = OskKeyHeight * 2 + OskKeyGap,
                            onSelect = { InAppOskController.toggleShift() },
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "Shift",
                                    tint = if (shiftMode != OskShiftMode.Off) Color.White else Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(19.dp),
                                )
                                if (shiftMode == OskShiftMode.Caps) {
                                    Box(
                                        modifier = Modifier
                                            .width(14.dp)
                                            .height(2.5.dp)
                                            .clip(CircleShape)
                                            .background(Color.White),
                                    )
                                }
                            }
                        }
                    }

                    // Center 10-column QWERTY / Symbol grid + Space bar row
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(OskKeyGap),
                    ) {
                        activeRows.forEachIndexed { rowIndex, rowChars ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(OskKeyGap),
                            ) {
                                rowChars.forEachIndexed { colIndex, rawChar ->
                                    val displayChar = if (isUpper && rawChar.length == 1 && rawChar[0].isLetter()) {
                                        rawChar.uppercase()
                                    } else {
                                        rawChar
                                    }
                                    OskCharacterKey(
                                        id = "osk_key_r${rowIndex}_$colIndex",
                                        label = displayChar,
                                        isDefaultFocus = rowIndex == 1 && colIndex == 5,
                                        modifier = Modifier.weight(1f),
                                        onSelect = { InAppOskController.insertText(displayChar) },
                                    )
                                }
                            }
                        }

                        // Bottom Space bar row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(OskKeyGap),
                        ) {
                            OskSpaceKey(
                                id = "osk_key_space",
                                modifier = Modifier.weight(1f),
                                onSelect = { InAppOskController.insertText(" ") },
                            )
                        }
                    }

                    // Right action rail: Backspace (X), > (RB), Search (Menu)
                    Column(
                        modifier = Modifier.width(OskSideColWidth),
                        verticalArrangement = Arrangement.spacedBy(OskKeyGap),
                    ) {
                        OskUtilityKey(
                            id = "osk_key_backspace",
                            badge = { XboxFaceButtonBadge("X", XboxBlue) },
                            horizontal = true,
                            height = OskKeyHeight,
                            onSelect = { InAppOskController.backspace() },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = "Backspace",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        OskUtilityKey(
                            id = "osk_key_cursor_right",
                            badge = { XboxBumperBadge("RB") },
                            height = OskKeyHeight * 2 + OskKeyGap,
                            onSelect = { InAppOskController.moveCursorRight() },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Move cursor right",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        OskSearchSubmitKey(
                            id = "osk_key_search",
                            height = OskKeyHeight * 2 + OskKeyGap,
                            onSelect = { InAppOskController.submit() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OskPreviewHeader(
    text: String,
    cursorPos: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val annotated = remember(text, cursorPos) {
            buildAnnotatedString {
                if (text.isEmpty()) {
                    withStyle(SpanStyle(color = Color.White)) { append("|") }
                    withStyle(SpanStyle(color = Color.White.copy(alpha = 0.42f))) {
                        append(" Type to search...")
                    }
                } else {
                    val before = text.substring(0, cursorPos)
                    val after = text.substring(cursorPos)
                    withStyle(SpanStyle(color = Color.White)) { append(before) }
                    withStyle(SpanStyle(color = Color(0xFF4DA3FF), fontWeight = FontWeight.Bold)) { append("|") }
                    withStyle(SpanStyle(color = Color.White)) { append(after) }
                }
            }
        }
        Text(
            text = annotated,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OskLegendHint(label = "Type") { XboxFaceButtonBadge("A", XboxGreen) }
            OskLegendHint(label = "Delete") { XboxFaceButtonBadge("X", XboxBlue) }
            OskLegendHint(label = "Space") { XboxFaceButtonBadge("Y", XboxAmber) }
            OskLegendHint(label = "Search") { XboxMenuBadge() }
            OskLegendHint(label = "Close") { XboxFaceButtonBadge("B", XboxRed) }
        }
    }
}

@Composable
private fun OskLegendHint(
    label: String,
    glyph: @Composable () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        glyph()
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.78f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun OskCharacterKey(
    id: String,
    label: String,
    isDefaultFocus: Boolean = false,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
) {
    val focusedId by ControllerFocusEngine.focusedNodeId.collectAsState()
    val isControllerActive by ControllerManager.isControllerActive.collectAsState()
    val isFocused = isControllerActive && focusedId == id
    Box(
        modifier = modifier
            .height(OskKeyHeight)
            .clip(OskKeyShape)
            .background(if (isFocused) OskFocusedBackground else OskKeyBackground)
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                color = if (isFocused) Color.White else Color.White.copy(alpha = 0.08f),
                shape = OskKeyShape,
            )
            .controllerFocusable(
                id = id,
                zone = ControllerFocusZone.Overlay,
                groupKey = "in_app_osk",
                isDefaultFocus = isDefaultFocus,
                shape = OskKeyShape,
                scaleOnFocus = 1.05f,
                selectLabel = "Type $label",
                onSelect = onSelect,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onSelect,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun OskSpaceKey(
    id: String,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
) {
    val focusedId by ControllerFocusEngine.focusedNodeId.collectAsState()
    val isControllerActive by ControllerManager.isControllerActive.collectAsState()
    val isFocused = isControllerActive && focusedId == id
    Box(
        modifier = modifier
            .height(OskKeyHeight)
            .clip(OskKeyShape)
            .background(if (isFocused) OskFocusedBackground else OskKeyBackground)
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                color = if (isFocused) Color.White else Color.White.copy(alpha = 0.08f),
                shape = OskKeyShape,
            )
            .controllerFocusable(
                id = id,
                zone = ControllerFocusZone.Overlay,
                groupKey = "in_app_osk",
                shape = OskKeyShape,
                scaleOnFocus = 1.02f,
                selectLabel = "Space",
                onSelect = onSelect,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onSelect,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.SpaceBar,
                contentDescription = "Space",
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(20.dp),
            )
            XboxFaceButtonBadge("Y", XboxAmber)
        }
    }
}

@Composable
private fun OskUtilityKey(
    id: String,
    badge: @Composable () -> Unit,
    height: androidx.compose.ui.unit.Dp,
    label: String? = null,
    horizontal: Boolean = false,
    highlighted: Boolean = false,
    onSelect: () -> Unit,
    content: (@Composable () -> Unit)? = null,
) {
    val focusedId by ControllerFocusEngine.focusedNodeId.collectAsState()
    val isControllerActive by ControllerManager.isControllerActive.collectAsState()
    val isFocused = isControllerActive && focusedId == id
    val bg = when {
        isFocused -> OskFocusedBackground
        highlighted -> Color.White.copy(alpha = 0.16f)
        else -> OskUtilityBackground
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(OskKeyShape)
            .background(bg)
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                color = if (isFocused || highlighted) Color.White.copy(alpha = if (isFocused) 1f else 0.35f) else Color.White.copy(alpha = 0.08f),
                shape = OskKeyShape,
            )
            .controllerFocusable(
                id = id,
                zone = ControllerFocusZone.Overlay,
                groupKey = "in_app_osk",
                shape = OskKeyShape,
                scaleOnFocus = 1.04f,
                selectLabel = label ?: "Action",
                onSelect = onSelect,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onSelect,
            )
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (horizontal) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (content != null) {
                    content()
                } else if (label != null) {
                    Text(
                        text = label,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                badge()
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (content != null) {
                    content()
                } else if (label != null) {
                    Text(
                        text = label,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                badge()
            }
        }
    }
}

@Composable
private fun OskSearchSubmitKey(
    id: String,
    height: androidx.compose.ui.unit.Dp,
    onSelect: () -> Unit,
) {
    val focusedId by ControllerFocusEngine.focusedNodeId.collectAsState()
    val isControllerActive by ControllerManager.isControllerActive.collectAsState()
    val isFocused = isControllerActive && focusedId == id
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(OskKeyShape)
            .background(if (isFocused) OskFocusedBackground else Color.White.copy(alpha = 0.16f))
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) Color.White else Color.White.copy(alpha = 0.45f),
                shape = OskKeyShape,
            )
            .controllerFocusable(
                id = id,
                zone = ControllerFocusZone.Overlay,
                groupKey = "in_app_osk",
                shape = OskKeyShape,
                scaleOnFocus = 1.05f,
                selectLabel = "Search",
                onSelect = onSelect,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onSelect,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search",
                tint = Color.White,
                modifier = Modifier.size(22.dp),
            )
            XboxMenuBadge()
        }
    }
}
