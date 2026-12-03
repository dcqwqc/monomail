package com.shrivatsav.monomail.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrivacySettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateToPgpKeys: () -> Unit,
    authManager: com.shrivatsav.monomail.core.data.auth.AuthManager,
    onBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()

    ScrollableSettingsScaffold(title = "Privacy & Security", onBack = onBack) {
        val accounts by produceState(initialValue = emptyList<com.shrivatsav.monomail.core.data.auth.UserProfile>(), authManager) {
            value = authManager.getAccounts()
        }
        Text("Blocked senders", style = MaterialTheme.typography.titleSmall)
        Text("Blocked addresses are hidden from your inbox and new-mail notifications on this device. Messages stay on your mail server and are not moved to Spam or deleted.", style = MaterialTheme.typography.bodySmall)
        if (accounts.isEmpty()) {
            Text("No email accounts available", style = MaterialTheme.typography.bodyMedium)
        }
        accounts.forEach { account ->
            val blocked by viewModel.blockedSendersFlow(account.id).collectAsState(initial = emptySet())
            Text(account.email, style = MaterialTheme.typography.bodyMedium)
            if (blocked.isEmpty()) {
                Text("No blocked senders", style = MaterialTheme.typography.bodySmall)
            } else {
                SettingsCard {
                    blocked.sorted().forEach { sender ->
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(sender, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { viewModel.unblockSender(account.id, sender) }) { Text("Unblock") }
                        }
                    }
                }
            }
        }
        SettingsCard {
            SettingsToggleRow(
                icon = Icons.Rounded.ImageNotSupported,
                title = "Load Remote Images",
                subtitle = "When off, external images in emails are blocked until you tap to load them",
                checked = settings.loadRemoteImages,
                onCheckedChange = { viewModel.setLoadRemoteImages(it) }
            )
            CardDivider()
            SettingsActionRow(
                icon = Icons.Rounded.Lock,
                title = "PGP Encryption",
                subtitle = "Manage encryption keys",
                onClick = onNavigateToPgpKeys
            )
        }
    }
}
