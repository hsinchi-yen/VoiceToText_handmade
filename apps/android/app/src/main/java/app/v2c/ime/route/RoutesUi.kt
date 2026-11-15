package app.v2c.ime.route

import android.content.Context
import android.speech.SpeechRecognizer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.v2c.ime.R
import app.v2c.ime.asr.local.LocalModels
import app.v2c.ime.cloud.CloudSetup
import app.v2c.ime.ffi.AsrPick
import app.v2c.ime.ffi.LanSite
import app.v2c.ime.ffi.V2cFfiException
import app.v2c.ime.net.HttpUrlConnectionProber
import app.v2c.ime.net.LanCatalog
import app.v2c.ime.net.LanDetector
import app.v2c.ime.net.NetworkWatcher
import app.v2c.ime.ui.LocalV2cStatus
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 「一般」: the polish switch (off by default). */
@Composable
fun GeneralCard(setup: CloudSetup, version: Int, onChanged: () -> Unit) {
    val on = remember(version) { setup.routes.polishOn }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = on, role = Role.Switch, onValueChange = {
                setup.routes.polishOn = it
                onChanged()
            })
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.polish_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.polish_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = on, onCheckedChange = null)
    }
}

/**
 * 「各用途由誰處理」 (same wording as the desktop): recognition (= the keyboard chip's choice),
 * polish and translation, each with its cloud service when set to "auto".
 */
@Composable
fun RoutesCard(setup: CloudSetup, version: Int, onChanged: () -> Unit) {
    val routes = setup.routes
    val services = remember(version) { setup.repo.services() }
    val pick = remember(version) { setup.source.pick }
    fun changed() = onChanged()

    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        // Recognition.
        val asrOptions = RouteLabels.asrOptions(services)
        val asrNow = RouteLabels.asrChoice(pick, routes.asrCloud)
        ChoiceRow(
            label = stringResource(R.string.route_asr),
            value = RouteLabels.labelOf(asrOptions, asrNow),
            options = asrOptions,
        ) {
            RouteLogic.selectAsr(setup.source, routes, it.pick, it.cloudId)
            changed()
        }
        if (pick == AsrPick.AUTO) {
            FallbackRow(stringResource(R.string.route_asr_cloud), RoutePurpose.ASR, setup, services, version, ::changed)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Polish and translation.
        val llmOptions = RouteLabels.llmOptions(services)
        val polishOn = routes.polishOn
        Column(modifier = Modifier.alpha(if (polishOn) 1f else DIMMED)) {
            ChoiceRow(
                label = stringResource(R.string.route_polish),
                value = RouteLabels.labelOf(llmOptions, routes.polish),
                options = llmOptions,
            ) {
                routes.polish = it
                changed()
            }
            if (routes.polish == LlmRoute.Auto) {
                FallbackRow(stringResource(R.string.route_fallback), RoutePurpose.POLISH, setup, services, version, ::changed)
            }
            if (!polishOn) Hint(stringResource(R.string.route_polish_off))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ChoiceRow(
            label = stringResource(R.string.route_translate),
            value = RouteLabels.labelOf(llmOptions, routes.translate),
            options = llmOptions,
        ) {
            routes.translate = it
            changed()
        }
        if (routes.translate == LlmRoute.Auto) {
            FallbackRow(stringResource(R.string.route_fallback), RoutePurpose.TRANSLATE, setup, services, version, ::changed)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Hint(stringResource(R.string.routes_hint))
    }
}

private const val DIMMED = 0.55f

/** The small "when the company LAN is unreachable use: [service ▾ | none]" line under "auto". */
@Composable
private fun FallbackRow(
    label: String,
    purpose: RoutePurpose,
    setup: CloudSetup,
    services: List<app.v2c.ime.cloud.CloudServiceSettings>,
    version: Int,
    onChanged: () -> Unit,
) {
    val options = RouteLabels.fallbackOptions(services, purpose)
    if (options.size <= 1) {
        // Only "none": there is no cloud service to fall back to yet.
        Hint(stringResource(R.string.routes_no_cloud), indent = true)
        return
    }
    val current = remember(version) { setup.routes.cloudFallback(purpose) }
    ChoiceRow(label = label, value = RouteLabels.labelOf(options, current, RouteLabels.NO_CLOUD), options = options, small = true) {
        setup.routes.setCloudFallback(purpose, it)
        onChanged()
    }
}

/** A label with the current value; tapping opens the list of [options]. */
@Composable
private fun <T> ChoiceRow(
    label: String,
    value: String,
    options: List<RouteOption<T>>,
    small: Boolean = false,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.DropdownList) { open = true }
            .padding(start = if (small) 32.dp else 16.dp, end = 8.dp, top = if (small) 0.dp else 4.dp, bottom = if (small) 4.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleMedium,
            color = if (small) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Box {
            TextButton(onClick = { open = true }) {
                Text(
                    "$value ▾",
                    style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.labelLarge,
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { o ->
                    DropdownMenuItem(
                        text = { Text(o.label) },
                        onClick = {
                            open = false
                            onSelect(o.value)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String, indent: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = if (indent) 32.dp else 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
    )
}

/**
 * Live state behind 「目前使用中」: its own LAN detection (the keyboard's lives in the IME service)
 * and the network watcher while the services tab is shown. Android glue, not unit tested; the
 * decisions are [RouteLogic] / [RouteLabels] and the FFI's `chooseAsr`.
 */
class LiveStatus(private val context: Context, private val setup: CloudSetup) {
    private val executor = Executors.newCachedThreadPool { r -> Thread(r, "v2c-setup-probe").apply { isDaemon = true } }
    private val catalog = LanCatalog(setup.ffi)
    private val detector = LanDetector(catalog, HttpUrlConnectionProber(), executor)
    private val llm = LlmRouter(setup.routes, detector, catalog, setup.runtime)
    private var scope: CoroutineScope? = null
    private val watcher = NetworkWatcher(
        context,
        onChanged = {
            detector.invalidate()
            scope?.launch { probe() }
        },
        onValidatedChanged = { scope?.launch { tick++ } },
    )

    /** Bumped whenever the lines may have changed (Compose reads it). */
    var tick by mutableIntStateOf(0)
        private set

    @Volatile private var localReady = false

    fun start(scope: CoroutineScope) {
        this.scope = scope
        watcher.start()
        scope.launch { probe() }
    }

    fun stop() {
        watcher.stop()
        scope = null
    }

    fun close() {
        stop()
        executor.shutdownNow()
    }

    /** Recompute without probing (routes, keys or settings changed). */
    fun bump() {
        tick++
    }

    private suspend fun probe() {
        withContext(Dispatchers.IO) {
            if (!catalog.isLoaded) {
                try {
                    val tn = context.assets.open(PRESET_TN).bufferedReader().use { it.readText() }
                    val rd = context.assets.open(PRESET_RD).bufferedReader().use { it.readText() }
                    catalog.load(tn, rd)
                } catch (_: Exception) {
                    // No presets (or the FFI refused them): no LAN, the other sources still show.
                }
            }
            localReady = localModelInstalled()
            try {
                detector.refresh()
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                // The page closed (executor shut down) while this probe was still running.
                return@withContext
            }
        }
        tick++
    }

    private fun localModelInstalled(): Boolean {
        val spec = LocalModels.DEFAULT
        val dir = File(File(context.filesDir, "models"), spec.id)
        return spec.files.all { File(dir, it.name).let { f -> f.isFile && f.length() == it.sizeBytes } }
    }

    fun lan(): LanSite = detector.current()

    fun asr(): StatusLine {
        val runtime = setup.runtime
        val stored = setup.source.pick
        val pick = if (stored == AsrPick.CLOUD && !runtime.asrConfigured) AsrPick.AUTO else stored
        val plan = try {
            setup.ffi.chooseAsr(
                lan(),
                runtime.asrReady(),
                SpeechRecognizer.isRecognitionAvailable(context),
                localReady,
                pick,
            )
        } catch (_: V2cFfiException) {
            return StatusLine("—", warn = true)
        }
        return RouteLabels.asrStatus(plan, lan(), runtime.asrLabel())
    }

    fun polish(): StatusLine =
        RouteLabels.polishStatus(setup.routes.polishOn, llm.target(RoutePurpose.POLISH), setup.runtime::label)

    fun translate(): StatusLine =
        RouteLabels.translateStatus(llm.target(RoutePurpose.TRANSLATE), setup.runtime::label)

    private companion object {
        const val PRESET_TN = "presets/TN_CUSTOM_LLM_ADDR.toml"
        const val PRESET_RD = "presets/RD_CUSTOM_LLM_ADDR.toml"
    }
}

/** 「目前使用中」 card: what each purpose would use for the next sentence, refreshed live. */
@Composable
fun RuntimeStatusCard(setup: CloudSetup, version: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val live = remember { LiveStatus(context.applicationContext, setup) }
    DisposableEffect(live) {
        live.start(scope)
        onDispose { live.close() }
    }
    // Routes, keys and the validated state can change without a network event: recompute often.
    LaunchedEffect(live) {
        while (isActive) {
            delay(REFRESH_MS)
            live.bump()
        }
    }
    LaunchedEffect(version) { live.bump() }
    @Suppress("UNUSED_VARIABLE")
    val tick = live.tick // read: recompose on every change
    val rows = listOf(
        stringResource(R.string.route_asr) to live.asr(),
        stringResource(R.string.route_polish) to live.polish(),
        stringResource(R.string.route_translate) to live.translate(),
    )
    val status = LocalV2cStatus.current
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        rows.forEachIndexed { i, (label, line) ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    line.text,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (line.warn) status.warning else MaterialTheme.colorScheme.onSurface,
                )
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Hint(stringResource(R.string.runtime_hint))
    }
}

private const val REFRESH_MS = 3_000L
