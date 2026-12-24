@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.strict

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.focustasks.R
import app.focustasks.core.appContainer
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.ConfirmDialog
import app.focustasks.core.ui.formatCountdown
import app.focustasks.core.ui.formatElapsed
import app.focustasks.core.ui.theme.FocusTasksTheme
import app.focustasks.core.ui.theme.isDark
import app.focustasks.core.ui.theme.tabularDigits
import app.focustasks.domain.timer.TimerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

object BlockTags {
    const val SCREEN = "strict_block"
    const val BACK_TO_FOCUS = "strict_block_back"
    const val HOME = "strict_block_home"
    const val PHONE = "strict_block_phone"
    const val END_FOCUS = "strict_block_end"
}

/** Covers a blocked app. Closes by itself as soon as the focus is over. */
class BlockActivity : ComponentActivity() {
    private var blockedPackage by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        blockedPackage = intent.getStringExtra(EXTRA_PACKAGE)
        val container = appContainer
        // Not from the composition, which rests while the screen is off or another app is in front.
        lifecycleScope.launch {
            container.focusController.state.first { !it.isFocusing }
            finishAndRemoveTask()
        }
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle()
            val timer by container.focusController.state.collectAsStateWithLifecycle()
            val dark = settings.appearance.isDark(isSystemInDarkTheme())
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(0, 0) { dark }
                enableEdgeToEdge(bars, bars)
            }
            val time by produceState(timeText(timer), timer) {
                while (true) {
                    value = timeText(timer)
                    delay(500)
                }
            }
            CompositionLocalProvider(LocalAppContainer provides container) {
                FocusTasksTheme(settings.appearance) {
                    BlockScreen(
                        appName = remember(blockedPackage) { appLabel(blockedPackage) },
                        time = time,
                        countingUp = timer.targetMillis <= 0,
                        onBackToFocus = {
                            startActivity(DeepLink.Timer.intent(this))
                            finish()
                        },
                        onHome = ::goHome,
                        onPhone = {
                            // Straight to the phone app; it is never blocked.
                            try {
                                startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                finish()
                            } catch (_: ActivityNotFoundException) {
                                goHome()
                            }
                        },
                        onEndFocus = { container.appScope.launch { container.focusController.stop() } },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        blockedPackage = intent.getStringExtra(EXTRA_PACKAGE)
    }

    /** Not simply back: the blocked app is right below. */
    private fun goHome() {
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            moveTaskToBack(true)
        }
        finish()
    }

    private fun timeText(timer: TimerState): String {
        val now = appContainer.time.stamp()
        return if (timer.targetMillis > 0) formatCountdown(timer.remainingMillis(now)) else formatElapsed(timer.elapsedMillis(now))
    }

    companion object {
        const val EXTRA_PACKAGE = "package"

        fun intent(context: Context, packageName: String): Intent = Intent(context, BlockActivity::class.java)
            .putExtra(EXTRA_PACKAGE, packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}

@Composable
fun BlockScreen(
    appName: String,
    time: String,
    countingUp: Boolean,
    onBackToFocus: () -> Unit,
    onHome: () -> Unit,
    onPhone: () -> Unit,
    onEndFocus: () -> Unit,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = onHome)
    Surface(
        Modifier.fillMaxSize().testTag(BlockTags.SCREEN),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        val window = LocalWindowInfo.current.containerDpSize
        Box(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (window.width > window.height) {
                Row(
                    Modifier.widthIn(max = 840.dp),
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BlockMessage(appName, time, countingUp, Modifier.weight(1f))
                    BlockActions(onBackToFocus, onHome, onPhone, { confirming = true }, Modifier.weight(1f))
                }
            } else {
                Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(40.dp)) {
                    BlockMessage(appName, time, countingUp)
                    BlockActions(onBackToFocus, onHome, onPhone, { confirming = true })
                }
            }
        }
    }
    if (confirming) {
        ConfirmDialog(
            title = stringResource(R.string.strict_end_title),
            text = stringResource(R.string.strict_end_text),
            confirmLabel = stringResource(R.string.strict_end_focus),
            dismissLabel = stringResource(R.string.strict_keep_focusing),
            destructive = true,
            onConfirm = {
                confirming = false
                onEndFocus()
            },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
private fun BlockMessage(appName: String, time: String, countingUp: Boolean, modifier: Modifier = Modifier) {
    // One friendly wiggle, like shaking a head.
    val tilt = remember { Animatable(-24f) }
    val spring = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { tilt.animateTo(0f, spring) }
    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(128.dp).rotate(tilt.value)
                    .background(MaterialTheme.colorScheme.primary, MaterialShapes.Cookie12Sided.toShape()),
            )
            Icon(
                painterResource(R.drawable.ic_shield_fill),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(56.dp),
            )
        }
        Spacer(Modifier.size(4.dp))
        Text(
            stringResource(R.string.strict_block_title, appName),
            style = MaterialTheme.typography.headlineLargeEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(if (countingUp) R.string.strict_block_text_up else R.string.strict_block_text, time),
            style = MaterialTheme.typography.bodyLarge.tabularDigits(),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BlockActions(
    onBackToFocus: () -> Unit,
    onHome: () -> Unit,
    onPhone: () -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
) = Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val height = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = onBackToFocus,
        shapes = ButtonDefaults.shapesFor(height),
        contentPadding = ButtonDefaults.contentPaddingFor(height),
        modifier = Modifier.fillMaxWidth().heightIn(height).testTag(BlockTags.BACK_TO_FOCUS),
    ) { Text(stringResource(R.string.strict_back_to_focus), style = ButtonDefaults.textStyleFor(height)) }
    TonalAction(R.drawable.ic_home, R.string.strict_home, onHome, Modifier.testTag(BlockTags.HOME))
    TonalAction(R.drawable.ic_call, R.string.strict_phone, onPhone, Modifier.testTag(BlockTags.PHONE))
    TextButton(
        onClick = onEnd,
        shapes = ButtonDefaults.shapes(),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
        modifier = Modifier.fillMaxWidth().heightIn(48.dp).testTag(BlockTags.END_FOCUS),
    ) { Text(stringResource(R.string.strict_end_focus)) }
}

@Suppress("UnusedReceiverParameter")
@Composable
private fun ColumnScope.TonalAction(icon: Int, label: Int, onClick: () -> Unit, modifier: Modifier) = FilledTonalButton(
    onClick = onClick,
    shapes = ButtonDefaults.shapes(),
    colors = ButtonDefaults.filledTonalButtonColors(
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ),
    modifier = modifier.fillMaxWidth().heightIn(48.dp),
) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
    Text(stringResource(label))
}
