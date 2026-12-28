package com.shrivatsav.monomail.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.shrivatsav.monomail.core.data.settings.BlockedSenderRules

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
        GroupLabel(text = "Blocked senders", modifier = Modifier.padding(horizontal = 16.dp))
        Text(
            "Block individual addresses or entire domains (@example.com) per account. Matching mail is muted and excluded from your inbox and search.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(12.dp))
        SettingsCard {
            SettingsToggleRow(
                icon = Icons.Rounded.Report,
                title = "Move blocked mail to Spam",
                subtitle = "Automatically move matching inbox mail to Spam/Junk and mark it read on sync",
                checked = settings.autoMoveBlockedToSpam,
                onCheckedChange = { viewModel.setAutoMoveBlockedToSpam(it) }
            )
        }
        val accounts by authManager.accountsFlow.collectAsState(initial = emptyList())
        if (accounts.isEmpty()) {
            Text(
                "No email accounts available",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
        accounts.forEach { account ->
            val blocked by remember(account.id) { viewModel.blockedSendersFlow(account.id) }
                .collectAsState(initial = emptySet())
            BlockedAccountCard(
                accountEmail = account.email,
                blocked = blocked,
                onUnblock = { viewModel.unblockSender(account.id, it) },
                onBlock = { viewModel.blockSender(account.id, it) }
            )
        }
        Spacer(Modifier.height(16.dp))
        GroupLabel(text = "Security", modifier = Modifier.padding(horizontal = 16.dp))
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

@Composable
private fun BlockedAccountCard(
    accountEmail: String,
    blocked: Set<String>,
    onUnblock: (String) -> Unit,
    onBlock: (String) -> Unit = {}
) {
    var showAdd by remember(accountEmail) { mutableStateOf(false) }
    var ruleInput by remember(accountEmail) { mutableStateOf("") }
    if (showAdd) {
        val normalized = BlockedSenderRules.normalize(ruleInput)
        val isSelf = BlockedSenderRules.isSelfRule(normalized, accountEmail)
        val valid = BlockedSenderRules.isValid(normalized) && normalized !in blocked && !isSelf
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Block sender or domain") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Enter an email address (sender@example.com) or domain (@example.com) to block for $accountEmail.")
                    OutlinedTextField(
                        value = ruleInput,
                        onValueChange = { ruleInput = it },
                        label = { Text("Address or @domain") },
                        singleLine = true,
                        isError = isSelf,
                        supportingText = if (isSelf) {
                            { Text("Cannot block your own account address or domain.") }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    onBlock(normalized)
                    showAdd = false
                }) { Text("Block") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
    Spacer(Modifier.height(16.dp))
    Text(
        accountEmail,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() }
    )
    Spacer(Modifier.height(8.dp))
    SettingsCard {
        if (blocked.isEmpty()) {
            Text(
                "No blocked senders or domains",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        } else {
            blocked.sorted().forEachIndexed { index, rule ->
                if (index > 0) CardDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        rule,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(
                        onClick = { onUnblock(rule) },
                        modifier = Modifier.heightIn(min = 48.dp).semantics {
                            contentDescription = "Unblock $rule for $accountEmail"
                        }
                    ) {
                        Text("Unblock")
                    }
                }
            }
        }
        CardDivider()
        SettingsActionRow(
            icon = Icons.Rounded.Add,
            title = "Block sender or domain",
            subtitle = "Add an email address or @domain",
            onClick = { ruleInput = ""; showAdd = true }
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun BlockedAccountCardPreview() {
    MaterialTheme {
        BlockedAccountCard(
            accountEmail = "sample@example.invalid",
            blocked = setOf("blocked@example.invalid", "@spam.example"),
            onUnblock = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 320, name = "Narrow blocked senders")
@Composable
private fun BlockedAccountCardNarrowPreview() {
    MaterialTheme {
        BlockedAccountCard(
            accountEmail = "long-account-address@example.invalid",
            blocked = setOf("very-long-blocked-sender-address@example.invalid"),
            onUnblock = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 600, name = "Tablet empty blocked senders")
@Composable
private fun BlockedAccountCardTabletPreview() {
    MaterialTheme {
        BlockedAccountCard(
            accountEmail = "second-account@example.invalid",
            blocked = emptySet(),
            onUnblock = {}
        )
    }
}
