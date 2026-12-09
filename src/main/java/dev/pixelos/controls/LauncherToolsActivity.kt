package dev.pixelos.controls

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pixelos.controls.ui.ComplementsTheme
import dev.pixelos.controls.ui.LargeFolderOptions
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class LauncherToolsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ComplementsTheme { LauncherSettings(this) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LauncherSettings(activity: LauncherToolsActivity) {
    val launcherVersion = remember(activity) {
        try {
            activity.packageManager.getPackageInfo(LauncherOptions.PIXEL_LAUNCHER, 0).longVersionCode
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }
    val compatible = Build.VERSION.SDK_INT == LauncherOptions.SUPPORTED_ANDROID_API &&
        launcherVersion == LauncherOptions.SUPPORTED_LAUNCHER_VERSION.toLong()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var pendingChanges by rememberSaveable { mutableStateOf(false) }
    var reloading by remember { mutableStateOf(false) }
    var showScope by rememberSaveable { mutableStateOf(false) }
    val subtitle = when {
        launcherVersion == null -> stringResource(R.string.launcher_not_installed)
        compatible -> stringResource(R.string.launcher_version, launcherVersion)
        else -> stringResource(R.string.launcher_unsupported_version, launcherVersion,
            LauncherOptions.SUPPORTED_LAUNCHER_VERSION)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(R.string.app_name), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    FilledTonalButton(
                        modifier = Modifier.padding(end = 12.dp),
                        enabled = compatible && !reloading,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        onClick = {
                            reloading = true
                            scope.launch {
                                try {
                                    if (restartLauncher(activity.applicationContext)) {
                                        pendingChanges = false
                                        delay(150)
                                        val opened = runCatching {
                                            activity.startActivity(Intent(Intent.ACTION_MAIN)
                                                .addCategory(Intent.CATEGORY_HOME)
                                                .setPackage(LauncherOptions.PIXEL_LAUNCHER))
                                        }.isSuccess
                                        if (!opened) snackbar.showSnackbar(activity.getString(R.string.launcher_reloaded))
                                    } else {
                                        snackbar.showSnackbar(activity.getString(R.string.launcher_reload_failed))
                                    }
                                } finally {
                                    reloading = false
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (reloading) R.string.launcher_reloading else R.string.launcher_reload))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(subtitle, style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(if (pendingChanges) R.string.launcher_changes_saved
                                    else R.string.launcher_scope_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { showScope = true }) {
                            Icon(Icons.Default.Info, contentDescription = stringResource(R.string.launcher_scope_info))
                        }
                    }
                }
                Column(
                    Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp)
                ) { LargeFolderOptions(onReloadRequired = { pendingChanges = true }) }
            }
        }
    }

    if (showScope) {
        AlertDialog(
            onDismissRequest = { showScope = false },
            title = { Text(stringResource(R.string.launcher_scope_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.launcher_scope_instructions))
                    Text(LauncherOptions.PIXEL_LAUNCHER, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { showScope = false }) { Text(stringResource(R.string.action_done)) } }
        )
    }
}

private suspend fun restartLauncher(context: Context): Boolean = withContext(Dispatchers.IO) {
    val generation = runCatching { StandaloneLauncherOptions.requestReload(context) }.getOrNull()
    if (generation != null) {
        val acknowledged = withTimeoutOrNull(1_500) {
            while (!StandaloneLauncherOptions.acknowledged(context, generation)) delay(50)
            true
        } == true
        if (acknowledged) return@withContext true
    }

    // During first setup the running Launcher may not have loaded the module yet.
    val userId = Process.myUid() / 100_000
    runCatching {
        val command = "am force-stop --user $userId ${LauncherOptions.PIXEL_LAUNCHER}"
        val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true)
            .redirectOutput(File("/dev/null")).start()
        try {
            process.waitFor(8, TimeUnit.SECONDS) && process.exitValue() == 0
        } finally {
            if (process.isAlive) process.destroy()
        }
    }.getOrDefault(false)
}
