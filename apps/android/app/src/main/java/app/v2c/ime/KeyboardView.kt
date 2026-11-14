package app.v2c.ime

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.v2c.ime.asr.ErrorMapping
import app.v2c.ime.asr.SourceMenuState
import app.v2c.ime.asr.local.LocalModelPrompt
import app.v2c.ime.asr.local.LocalModels
import app.v2c.ime.ffi.AsrSource
import app.v2c.ime.keyboard.BackspaceRepeat
import app.v2c.ime.keyboard.GoldClock
import app.v2c.ime.keyboard.GoldTrace
import app.v2c.ime.keyboard.RecordButton
import app.v2c.ime.keyboard.RecordLook
import app.v2c.ime.keyboard.SourceController
import app.v2c.ime.keyboard.rememberGoldClock
import app.v2c.ime.ui.LocalV2cKeyboard
import app.v2c.ime.ui.V2cTheme
import app.v2c.ime.ui.overlay.DONE_HOLD_SECS
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One side key's touch cell: three of them stack beside the record button (>= 48 dp each). */
private val SideKeyCell = 48.dp
private val KeyRowHeight = SideKeyCell * 3
private val SideKeyWidth = 88.dp
private val RecordSize = 128.dp
private val StatusHeight = 56.dp
private val Gold = Color(0xFFF7C52B)

/** Pure helper so the recording timer is easy to test. */
internal fun formatElapsed(elapsedMs: Long): String {
    val totalSeconds = (elapsedMs / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

@Composable
fun KeyboardView(
    session: VoiceSession,
    source: SourceController,
    onOpenSetup: () -> Unit,
    onOpenSourceSettings: () -> Unit,
    onInstallSpeechService: () -> Unit,
    onBackspace: (repeating: Boolean) -> Boolean = { false },
    onSpace: () -> Unit = {},
    onEnter: () -> Unit = {},
) {
    V2cTheme {
        val colors = LocalV2cKeyboard.current
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.base)
                    // Soft purple glow from the top left, gold from the bottom right.
                    .drawBehind {
                        drawRect(
                            Brush.radialGradient(
                                listOf(colors.glowPurple, Color.Transparent),
                                center = Offset(size.width * 0.15f, 0f),
                                radius = size.maxDimension * 0.7f,
                            ),
                        )
                        drawRect(
                            Brush.radialGradient(
                                listOf(colors.glowGold, Color.Transparent),
                                center = Offset(size.width * 0.9f, size.height),
                                radius = size.maxDimension * 0.65f,
                            ),
                        )
                    }
                    // Android 15+ is edge-to-edge: keep the keys above the gesture / nav bar.
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (source.promptVisible) {
                    LocalModelPrompt(
                        state = source.downloadState,
                        spec = LocalModels.DEFAULT,
                        alreadyAsked = false,
                        onDownload = source::download,
                        onCancel = source::cancelDownload,
                        onDecline = source::decline,
                    )
                }
                TopRow(source, onOpenSourceSettings)
                KeyRow(session, onBackspace, onSpace, onEnter)
                StatusArea(session, source, onOpenSetup, onInstallSpeechService)
            }
        }
    }
}

@Composable
private fun KeyRow(
    session: VoiceSession,
    onBackspace: (repeating: Boolean) -> Boolean,
    onSpace: () -> Unit,
    onEnter: () -> Unit,
) {
    val state = session.state
    val recording = state is VoiceUiState.Recording
    // The record button and the trace share one frame clock that only ticks while recording.
    val clock = rememberGoldClock(recording, { session.level }, { session.levelEvents })

    // Finish animation after a committed result (not after an error, not on first composition).
    // Derived in the same composition as the state change, so the orb never blinks out between
    // "recognizing" and "done".
    val completions = session.completions
    var finished by remember { mutableIntStateOf(completions) }
    val finishing = completions != finished
    LaunchedEffect(completions) {
        if (completions == finished) return@LaunchedEffect
        delay((DONE_HOLD_SECS * 1000).toLong())
        finished = completions
    }
    val look = when {
        state is VoiceUiState.Recording -> RecordLook.RECORDING
        state is VoiceUiState.Recognizing -> RecordLook.RECOGNIZING
        finishing && state is VoiceUiState.Idle -> RecordLook.DONE
        else -> RecordLook.READY
    }

    Row(
        modifier = Modifier.fillMaxWidth().height(KeyRowHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TranslateKey(session, Modifier.width(SideKeyWidth).height(SideKeyCell * 2))
        RecordButton(
            look = look,
            clock = clock,
            description = stringResource(R.string.desc_mic),
            recognizingDescription = stringResource(R.string.status_recognizing),
            onPress = session::onMicPress,
            onRelease = session::onMicRelease,
            modifier = Modifier.size(RecordSize),
        )
        Column(modifier = Modifier.width(SideKeyWidth).fillMaxHeight()) {
            BackspaceKey(onBackspace)
            SpaceKey(onSpace)
            EnterKey(onEnter)
        }
    }
    // Kept here so the trace reads the same clock as the button.
    RecordingTrace(state, clock)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopRow(source: SourceController, onOpenSourceSettings: () -> Unit) {
    val plan = source.plan
    val menu = source.menu
    val reason = if (plan != null && plan.primary == AsrSource.NONE) ErrorMapping.forHint(plan.hint) else null
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (menu.menuOpen) {
                // Inline menu instead of a popup window: popups are unreliable inside an IME window.
                source.menuItems().forEach { pick ->
                    val selected = pick == menu.pick
                    Box(
                        modifier = Modifier
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                RoundedCornerShape(50),
                            )
                            .clickable(role = Role.Button) { source.select(pick) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = SourceMenuState.shortLabel(pick),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                        )
                    }
                }
                TextButton(onClick = source::dismissMenu) { Text("×") }
            } else {
                val chipDescription = stringResource(R.string.desc_source_chip)
                Box(
                    modifier = Modifier
                        .semantics { contentDescription = chipDescription }
                        .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(50))
                        // A tap or a long press both open the menu.
                        .combinedClickable(
                            role = Role.Button,
                            onLongClick = source::openMenu,
                            onClick = source::openMenu,
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = source.chipText() + " ▾",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                if (reason != null) {
                    // A forced (or the only) source that cannot be used: say why, never switch silently.
                    Text(
                        text = stringResource(reason.message),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        IconButton(onClick = onOpenSourceSettings) {
            Icon(
                painter = painterResource(R.drawable.ic_settings),
                contentDescription = stringResource(R.string.desc_source_settings),
                tint = LocalV2cKeyboard.current.onKey,
            )
        }
    }
}

/** A side key: a 48 dp touch cell with a slightly smaller rounded face and an icon. */
@Composable
private fun SideKeyFace(icon: Int, description: String, modifier: Modifier = Modifier, height: Dp = SideKeyCell) {
    val colors = LocalV2cKeyboard.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                contentDescription = description
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 3.dp)
                .background(colors.key, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = colors.onKey,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun BackspaceKey(onBackspace: (repeating: Boolean) -> Boolean) {
    val view = LocalView.current
    val repeat = remember { BackspaceRepeat() }
    SideKeyFace(
        icon = R.drawable.ic_backspace,
        description = stringResource(R.string.key_backspace),
        modifier = Modifier.pointerInput(onBackspace) {
            detectTapGestures(onPress = {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onBackspace(false)
                coroutineScope {
                    val job = launch {
                        var i = 0
                        while (true) {
                            delay(repeat.delayBeforeRepeat(i++))
                            // Stops when the input connection changed or went away.
                            if (!onBackspace(true)) break
                        }
                    }
                    try {
                        awaitRelease()
                    } finally {
                        job.cancel()
                    }
                }
            })
        },
    )
}

@Composable
private fun SpaceKey(onSpace: () -> Unit) {
    val view = LocalView.current
    SideKeyFace(
        icon = R.drawable.ic_space,
        description = stringResource(R.string.key_space),
        // One space per tap; holding does not repeat.
        modifier = Modifier.pointerInput(onSpace) {
            detectTapGestures(
                onPress = { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) },
                onTap = { onSpace() },
            )
        },
    )
}

@Composable
private fun EnterKey(onEnter: () -> Unit) {
    val view = LocalView.current
    SideKeyFace(
        icon = R.drawable.ic_enter,
        description = stringResource(R.string.key_enter),
        modifier = Modifier.pointerInput(onEnter) {
            detectTapGestures(
                onPress = { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) },
                // Fire on release so sliding off the key cancels it (enter may send a message).
                onTap = { onEnter() },
            )
        },
    )
}

@Composable
private fun TranslateKey(session: VoiceSession, modifier: Modifier = Modifier) {
    val colors = LocalV2cKeyboard.current
    val enabled = session.translateEnabled
    val description = stringResource(if (enabled) R.string.key_translate else R.string.desc_translate_off)
    // Greyed out (light off) without a company LAN or cloud translation; a tap still goes to the
    // session, which shows the reason ("需要連上公司網路或設定雲端服務").
    Box(
        modifier = modifier
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .alpha(if (enabled) 1f else 0.4f)
            .background(colors.key, RoundedCornerShape(18.dp))
            .pointerInput(session) {
                awaitEachGesture {
                    awaitFirstDown()
                    session.onTranslatePress()
                    do {
                        val event = awaitPointerEvent()
                    } while (event.changes.any { it.pressed })
                    session.onTranslateRelease()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_translate),
            contentDescription = null,
            tint = colors.onKey,
            modifier = Modifier.size(30.dp),
        )
        // Status light, top right: gold when the key works, off otherwise.
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .size(8.dp)
                .background(if (enabled) Gold else colors.lightOff, CircleShape),
        )
    }
}

@Composable
private fun RecordingTrace(state: VoiceUiState, clock: GoldClock) {
    if (state !is VoiceUiState.Recording) return
    var nowMs by remember(state) { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(state) {
        while (true) {
            nowMs = SystemClock.uptimeMillis()
            delay(250)
        }
    }
    val description = stringResource(R.string.status_recording)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(StatusHeight)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.CenterEnd,
    ) {
        GoldTrace(clock, Modifier.fillMaxWidth().height(40.dp))
        Text(
            text = formatElapsed(nowMs - state.startedAtMs),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 4.dp),
        )
    }
}

@Composable
private fun StatusArea(
    session: VoiceSession,
    source: SourceController,
    onOpenSetup: () -> Unit,
    onInstallSpeechService: () -> Unit,
) {
    // Idle and recognizing show nothing (the orb is in the button); recording shows the trace
    // (drawn by KeyRow). Only an error shows text, with its buttons.
    val s = session.state
    if (s is VoiceUiState.Recording) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(StatusHeight),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (s is VoiceUiState.Failed) {
            Text(
                stringResource(s.kind.message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (s.kind) {
                    ErrorKind.NO_PERMISSION -> Button(onClick = onOpenSetup) {
                        Text(stringResource(R.string.setup_button_grant))
                    }
                    ErrorKind.UNAVAILABLE -> Button(onClick = onInstallSpeechService) {
                        Text(stringResource(R.string.action_install_google))
                    }
                    ErrorKind.NO_SOURCE -> {
                        Button(onClick = onInstallSpeechService) {
                            Text(stringResource(R.string.action_install_google))
                        }
                        Button(onClick = source::showPrompt) {
                            Text(stringResource(R.string.action_download_local))
                        }
                    }
                    ErrorKind.LOCAL_NOT_READY -> Button(onClick = source::showPrompt) {
                        Text(stringResource(R.string.action_download_local))
                    }
                    else -> Unit
                }
                TextButton(onClick = session::dismissError) {
                    Text(stringResource(R.string.action_retry))
                }
            }
        }
    }
}
