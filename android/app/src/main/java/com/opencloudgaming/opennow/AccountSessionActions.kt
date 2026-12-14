package com.opencloudgaming.opennow

import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

private enum class AccountRemoval { Current, All }

@Composable
internal fun AccountSessionActions(
    account: SavedAccount?,
    savedAccounts: List<SavedAccount>,
    enabled: Boolean,
    onAdd: () -> Unit,
    onSignOut: () -> Unit,
    onSignOutAll: () -> Unit,
) {
    // An approval for one identity must never survive a change of account,
    // membership of the saved list, activity recreation or a new stream.
    var pending by remember(account, savedAccounts, enabled) { mutableStateOf<AccountRemoval?>(null) }
    val add: @Composable (Modifier) -> Unit = { size ->
        SettingsButton(onClick = onAdd, enabled = enabled, modifier = size.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.account_add))
        }
    }
    val remove: @Composable (Modifier) -> Unit = { size ->
        SettingsOutlinedButton(
            onClick = { pending = AccountRemoval.Current },
            enabled = enabled,
            modifier = size.heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.account_sign_out)) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (account == null) {
            add(Modifier.fillMaxWidth())
        } else if (maxWidth < 268.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                add(Modifier.fillMaxWidth())
                remove(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                add(Modifier.weight(1f))
                remove(Modifier.weight(1f))
            }
        }
    }
    if (savedAccounts.size > 1 || (account == null && savedAccounts.isNotEmpty())) {
        TextButton(onClick = { pending = AccountRemoval.All }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.account_sign_out_all), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    pending?.let { target ->
        val all = target == AccountRemoval.All
        val action = stringResource(if (all) R.string.account_sign_out_all else R.string.account_sign_out)
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(action) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!all && account != null) {
                        Text(account.displayName.ifBlank { account.providerCode },
                            style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    }
                    Text(stringResource(if (all) R.string.dev_sign_out_all_confirm else R.string.account_confirm_current))
                }
            },
            confirmButton = {
                TextButton(
                    enabled = enabled,
                    onClick = {
                        if (pending == target && enabled) {
                            pending = null
                            if (all) onSignOutAll() else onSignOut()
                        }
                    },
                ) { Text(action, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
