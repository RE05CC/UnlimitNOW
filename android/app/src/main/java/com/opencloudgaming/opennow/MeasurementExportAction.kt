package com.opencloudgaming.opennow

import android.content.ContentResolver
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream

/** Open only the selected document and close it even when writing fails. */
internal fun writeMeasurementDocument(uri: Uri, json: String, open: (Uri) -> OutputStream?) {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT && !uri.authority.isNullOrBlank())
    require(uri.authority?.substringAfterLast('@') != "${BuildConfig.APPLICATION_ID}.updates")
    requireNotNull(open(uri)).bufferedWriter(Charsets.UTF_8).use { it.write(json) }
}

/** Stay registered during reload or rotation. Save only the small, filtered
 * snapshot from the original selection while the document picker is open. */
@Composable
internal fun MeasurementExportAction(sessions: List<SessionPerformance>?, visible: Boolean) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var explaining by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun notifyResult(saved: Boolean) {
        val message = if (saved) R.string.performance_export_saved else R.string.performance_export_failed
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    val launcher = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        val json = pending
        pending = null
        if (uri != null && json != null) {
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        writeMeasurementDocument(uri, json) { context.contentResolver.openOutputStream(it, "wt") }
                    }
                    notifyResult(true)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    notifyResult(false)
                } finally {
                    busy = false
                }
            }
        }
    }
    if (!visible) return
    val label = stringResource(R.string.performance_export)
    IconButton(enabled = !sessions.isNullOrEmpty() && !busy && pending == null, onClick = { explaining = true }) {
        Icon(Icons.Rounded.SaveAlt, label)
    }
    if (explaining && sessions != null) AlertDialog(
        onDismissRequest = { explaining = false },
        title = { Text(label) },
        text = { Text(stringResource(R.string.performance_export_detail)) },
        dismissButton = {
            TextButton(onClick = { explaining = false }) { Text(stringResource(R.string.action_cancel)) }
        },
        confirmButton = {
            TextButton(onClick = {
                explaining = false
                busy = true
                scope.launch {
                    try {
                        pending = withContext(Dispatchers.Default) {
                            exportSessionMeasurements(sessions.map(::PerformanceHistorySummary))
                        }
                        launcher.launch("UnlimitNOW-measurements.json")
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        pending = null
                        notifyResult(false)
                    } finally {
                        busy = false
                    }
                }
            }) { Text(stringResource(R.string.performance_export_choose)) }
        },
    )
}
