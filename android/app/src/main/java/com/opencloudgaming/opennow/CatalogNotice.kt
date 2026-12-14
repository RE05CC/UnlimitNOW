package com.opencloudgaming.opennow

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opencloudgaming.opennow.ui.theme.OpenNowPalette

internal enum class CatalogProblem { Lookup, Timeout, Other }

internal fun catalogProblem(raw: String): CatalogProblem {
    val message = raw.lowercase()
    return when {
        "dns lookup failed" in message || "unable to resolve host" in message ||
            "unknownhostexception" in message -> CatalogProblem.Lookup
        "timeout" in message || "timed out" in message -> CatalogProblem.Timeout
        else -> CatalogProblem.Other
    }
}

private val whitespace = Regex("\\s+")

internal fun safeErrorSummary(raw: String): String =
    sanitizeDiagnosticText(raw).replace(whitespace, " ").trim()
        .let { if (it.length > 240) it.take(239) + "…" else it }

@Composable
internal fun CatalogNotice(error: String?, busy: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    if (error.isNullOrBlank()) return
    val problem = remember(error) { catalogProblem(error) }
    val title = stringResource(when (problem) {
        CatalogProblem.Lookup -> R.string.catalog_dns_title
        CatalogProblem.Timeout -> R.string.catalog_timeout_title
        CatalogProblem.Other -> R.string.catalog_problem_title
    })
    val detail = when (problem) {
        CatalogProblem.Lookup -> stringResource(R.string.catalog_dns_body)
        CatalogProblem.Timeout -> stringResource(R.string.catalog_timeout_body)
        CatalogProblem.Other -> remember(error) { safeErrorSummary(error) }
    }
    Surface(
        modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        color = OpenNowPalette.ErrorContainer, contentColor = OpenNowPalette.OnErrorContainer,
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            val message: @Composable (Modifier) -> Unit = { size ->
                Column(size.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            }
            // A launch or authentication error can share this space. Refresh
            // only reloads games and never replays a failed launch or login.
            val refresh: @Composable () -> Unit = {
                if (problem != CatalogProblem.Other) {
                    TextButton(onClick = onRefresh, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.catalog_refresh_games))
                    }
                }
            }
            if (maxWidth < 460.dp * LocalDensity.current.fontScale) {
                Column { message(Modifier.fillMaxWidth()); refresh() }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    message(Modifier.weight(1f))
                    refresh()
                }
            }
        }
    }
}
