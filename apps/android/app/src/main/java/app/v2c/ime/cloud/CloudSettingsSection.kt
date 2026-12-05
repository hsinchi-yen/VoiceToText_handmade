package app.v2c.ime.cloud

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.v2c.ime.R
import app.v2c.ime.asr.SharedPrefsSourcePrefs
import app.v2c.ime.asr.SourcePrefs
import app.v2c.ime.ffi.CloudModelChoices
import app.v2c.ime.ffi.CloudUse
import app.v2c.ime.ffi.UniffiV2cFfi
import app.v2c.ime.ffi.V2cFfi
import app.v2c.ime.net.ConnectivityNetworkValidity
import app.v2c.ime.route.RouteLabels
import app.v2c.ime.route.RouteLogic
import app.v2c.ime.route.RoutePrefs
import app.v2c.ime.route.RoutePurpose
import app.v2c.ime.route.SharedPrefsRoutePrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The setup page's plumbing, shared by both tabs: the cloud services, the routes and the
 * recognition pick (the same preferences the keyboard reads).
 */
class CloudSetup(
    val repo: CloudRepository,
    val ffi: V2cFfi,
    val runtime: CloudRuntime,
    val routes: RoutePrefs,
    val source: SourcePrefs,
) {
    /** The recognition cloud service is configured (the keyboard menu then offers "cloud"). Reads prefs. */
    fun asrConfigured(): Boolean {
        val id = routes.asrCloud ?: return false
        return repo.services().any { it.id == id && it.hasAsr }
    }

    /** Clears routes to services that are gone, then reloads the FFI. Blocking: Dispatchers.IO. */
    fun afterServicesChanged() {
        RouteLogic.prune(routes, source, repo.services())
        runtime.reload()
    }
}

@Composable
fun rememberCloudSetup(): CloudSetup {
    val context = LocalContext.current
    return remember {
        val repo = CloudRepository.create(context)
        val ffi = UniffiV2cFfi()
        val routes = SharedPrefsRoutePrefs(context)
        CloudSetup(
            repo,
            ffi,
            CloudRuntime(repo, ffi, ConnectivityNetworkValidity(context), routes = routes),
            routes,
            SharedPrefsSourcePrefs(context),
        )
    }
}

/**
 * "雲端服務" block of the services tab (plan section 8.3): pick a provider, get a key, paste it,
 * set models, test, save. What each purpose uses is chosen on the settings tab (「各用途由誰處理」);
 * a newly added service becomes the cloud service of every purpose that has none yet.
 *
 * [version] is bumped by the caller when something else changed the services or the routes;
 * [onChanged] is called after this block saved or removed one.
 *
 * Privacy: the typed key lives only in `remember` state (not in the saved instance state), is
 * shown masked, and goes straight to [CloudRepository] / the FFI. Nothing here logs.
 */
@Composable
fun CloudSettingsSection(setup: CloudSetup, version: Int, onChanged: () -> Unit) {
    val repo = setup.repo
    val ffi = setup.ffi
    val runtime = setup.runtime
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<CloudKind?>(null) }
    var assignedTo by remember { mutableStateOf<List<RoutePurpose>>(emptyList()) }

    val services = remember(version) { repo.services() }
    val pick = setup.source.pick

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.cloud_intro), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.cloud_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    stringResource(R.string.cloud_one_per_kind),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (assignedTo.isNotEmpty()) {
                    Text(
                        stringResource(R.string.cloud_assigned_note, RouteLabels.purposes(assignedTo)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            CloudKind.entries.forEach { kind ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val saved = services.firstOrNull { it.kind == kind }
                val usedFor = saved?.let { RouteLogic.usedFor(setup.routes, pick, it.id) }.orEmpty()
                ProviderRow(kind, saved, usedFor, open = editing == kind) {
                    editing = if (editing == kind) null else kind
                }
                if (editing == kind) {
                    // Decrypting the saved key is a Keystore call: off the main thread.
                    var savedKeyHint by remember(kind, version) { mutableStateOf<String?>(null) }
                    LaunchedEffect(kind, version) {
                        savedKeyHint = withContext(Dispatchers.IO) { CloudSetupLogic.maskedKey(repo.lastFour(kind)) }
                    }
                    ProviderEditor(
                        kind = kind,
                        saved = saved,
                        repo = repo,
                        savedKeyHint = savedKeyHint,
                        onTest = { draft, key ->
                            withContext(Dispatchers.IO) {
                                try {
                                    CloudSetupLogic.testDraft(ffi, draft, key, repo.snapshot())
                                } finally {
                                    // The draft stays in Rust memory after a test; restore the saved set.
                                    runtime.reload(force = true)
                                }
                            }
                        },
                        onSave = { draft, key ->
                            val wasNew = saved == null
                            val (ok, assigned) = withContext(Dispatchers.IO) {
                                val ok = repo.save(draft, key)
                                val assigned = if (ok && wasNew) RouteLogic.assignNewService(setup.routes, draft) else emptyList()
                                setup.afterServicesChanged()
                                ok to assigned
                            }
                            assignedTo = assigned
                            onChanged()
                            ok
                        },
                        onRemove = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    repo.remove(kind)
                                    setup.afterServicesChanged()
                                }
                                editing = null
                                assignedTo = emptyList()
                                onChanged()
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * "設定檔" block (under "更多" on the settings tab): import / export the cloud services and their
 * routes. [onChanged] runs on the main thread after an import was applied.
 */
@Composable
fun CloudConfigFileSection(setup: CloudSetup, onChanged: () -> Unit) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ConfigFileControls(
            repo = setup.repo,
            routes = setup.routes,
            ffi = setup.ffi,
            onApplied = { setup.afterServicesChanged() },
            onChanged = onChanged,
        )
    }
}

@Composable
private fun ProviderRow(
    kind: CloudKind,
    saved: CloudServiceSettings?,
    usedFor: List<RoutePurpose>,
    open: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(kind.label, style = MaterialTheme.typography.titleMedium)
            Text(
                when {
                    saved == null -> stringResource(R.string.cloud_status_not_configured)
                    usedFor.isEmpty() -> stringResource(R.string.cloud_status_unused)
                    else -> stringResource(R.string.cloud_status_used_for, RouteLabels.purposes(usedFor))
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when {
            open -> TextButton(onClick = onToggle) { Text(stringResource(R.string.cloud_close)) }
            saved == null -> FilledTonalButton(onClick = onToggle) { Text(stringResource(R.string.cloud_configure)) }
            else -> OutlinedButton(onClick = onToggle) { Text(stringResource(R.string.cloud_configure)) }
        }
    }
}

@Composable
private fun ProviderEditor(
    kind: CloudKind,
    saved: CloudServiceSettings?,
    repo: CloudRepository,
    savedKeyHint: String?,
    onTest: suspend (CloudServiceSettings, String?) -> DraftTest,
    onSave: suspend (CloudServiceSettings, String?) -> Boolean,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val start = saved ?: CloudServiceSettings.suggested(kind)

    // Plain `remember`: the typed key must never reach the saved instance state.
    var key by remember(kind) { mutableStateOf("") }
    var model by remember(kind) { mutableStateOf(start.model) }
    var asrModel by remember(kind) { mutableStateOf(start.asrModel) }
    var baseUrl by remember(kind) { mutableStateOf(start.baseUrl) }
    var testing by remember(kind) { mutableStateOf(false) }
    var results by remember(kind) { mutableStateOf<List<UseTestResult>>(emptyList()) }
    // The service's model list, read by a passing connection test; fills the model pickers.
    var choices by remember(kind) { mutableStateOf<CloudModelChoices?>(null) }
    var problem by remember(kind) { mutableStateOf<DraftProblem?>(null) }
    var savedNote by remember(kind) { mutableStateOf(false) }
    var saveFailed by remember(kind) { mutableStateOf(false) }

    fun draft() = CloudServiceSettings(kind, model, asrModel, baseUrl)

    fun check(): Boolean {
        problem = CloudSetupLogic.validate(draft(), keyAvailable = key.isNotBlank() || repo.hasKey(kind))
        return problem == null
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Step: how to get a key.
        Text(
            stringResource(
                when (kind) {
                    CloudKind.CUSTOM -> R.string.cloud_get_key_custom
                    CloudKind.XAI -> R.string.cloud_get_key_xai
                    else -> R.string.cloud_get_key_help
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        kind.keyPageUrl?.let { url ->
            OutlinedButton(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: ActivityNotFoundException) {
                    // No browser installed; the URL is not secret but there is nowhere to open it.
                }
            }) { Text(stringResource(R.string.cloud_open_key_page)) }
        }

        if (kind == CloudKind.CUSTOM) {
            OutlinedTextField(
                value = baseUrl,
                onValueChange = {
                    baseUrl = it
                    // Another endpoint has another list.
                    choices = null
                },
                label = { Text(stringResource(R.string.cloud_base_url_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // Step: paste the key (masked; only the last four characters of a saved key are shown).
        OutlinedTextField(
            value = key,
            onValueChange = {
                key = it
                // A different key may see different models; test again to refresh the list.
                choices = null
            },
            label = { Text(stringResource(R.string.cloud_key_label)) },
            placeholder = {
                Text(
                    when {
                        savedKeyHint != null -> stringResource(R.string.cloud_key_saved, savedKeyHint.takeLast(4))
                        !kind.keyRequired -> stringResource(R.string.cloud_key_optional)
                        else -> ""
                    },
                )
            },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            // Other keyboards must not learn or suggest the key.
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        // Step: models (pre-filled with the suggested ones; after a passing test, pick from the list).
        ModelField(
            value = model,
            onValueChange = { model = it },
            label = stringResource(R.string.cloud_model_label),
            options = choices?.text.orEmpty(),
        )
        if (kind.supportsAsr) {
            ModelField(
                value = asrModel,
                onValueChange = { asrModel = it },
                label = stringResource(R.string.cloud_asr_model_label),
                options = choices?.asr.orEmpty(),
            )
        } else {
            Text(
                stringResource(R.string.cloud_use_asr_only_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (choices != null) {
            Text(
                stringResource(R.string.cloud_models_pick_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        problem?.let {
            Text(stringResource(it.message), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        results.forEach { r ->
            val name = stringResource(if (r.use == CloudUse.ASR) R.string.cloud_use_asr else R.string.cloud_test_text)
            if (r.error == null) {
                Text(
                    stringResource(R.string.cloud_test_ok, name, r.latencyMs),
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Text(
                    stringResource(R.string.cloud_test_fail, name, stringResource(CloudSetupLogic.testErrorMessage(r.error))),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        if (saveFailed) {
            Text(
                stringResource(R.string.cloud_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (savedNote) Text(stringResource(R.string.cloud_saved), style = MaterialTheme.typography.bodySmall)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                enabled = !testing,
                onClick = {
                    if (check()) {
                        testing = true
                        results = emptyList()
                        savedNote = false
                        val d = draft()
                        val typed = key
                        scope.launch {
                            val test = onTest(d, typed)
                            results = test.results
                            choices = test.models
                            testing = false
                        }
                    }
                },
            ) { Text(stringResource(if (testing) R.string.cloud_testing else R.string.cloud_test)) }
            Button(
                enabled = !testing,
                onClick = {
                    if (check()) {
                        val d = draft()
                        val typed = key
                        scope.launch {
                            val ok = onSave(d, typed)
                            saveFailed = !ok
                            savedNote = ok
                            if (ok) key = ""
                        }
                    }
                },
            ) { Text(stringResource(R.string.cloud_save)) }
            if (saved != null) {
                TextButton(onClick = onRemove) { Text(stringResource(R.string.cloud_remove)) }
            }
        }
    }
}

/**
 * A model name field that also offers [options] (the service's model list) in a menu; typing any
 * other name still works. Without options it is a plain text field.
 */
@Composable
private fun ModelField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    options: List<String>,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            trailingIcon = if (options.isEmpty()) {
                null
            } else {
                { TextButton(onClick = { open = true }) { Text(stringResource(R.string.cloud_models_pick)) } }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { m ->
                DropdownMenuItem(
                    text = { Text(m) },
                    onClick = {
                        open = false
                        onValueChange(m)
                    },
                )
            }
        }
    }
}
