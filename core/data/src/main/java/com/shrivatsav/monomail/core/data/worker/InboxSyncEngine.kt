package com.shrivatsav.monomail.core.data.worker

import android.content.Context
import android.util.Log
import com.shrivatsav.monomail.core.data.auth.AccountManager
import com.shrivatsav.monomail.core.data.auth.UserProfile
import com.shrivatsav.monomail.core.data.repository.EmailRepository
import com.shrivatsav.monomail.core.data.settings.SettingsDataStore
import com.shrivatsav.monomail.model.InboxTab
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InboxSyncEngine @Inject constructor(
    private val emailRepository: EmailRepository,
    private val accountManager: AccountManager,
    private val settingsDataStore: SettingsDataStore,
    @ApplicationContext private val context: Context
) {
    private val syncMutex = Mutex()
    private val tag = "EmailSyncWorker"

    suspend fun syncAccount(account: UserProfile, backfill: Boolean): Pair<Boolean, Boolean> {
        val result = syncMutex.withLock { syncAccountLocked(account) }
        if (backfill && !result.first && !result.second) {
            emailRepository.triggerBodyBackfill(account.id)
        }
        return result
    }

    private suspend fun syncAccountLocked(account: UserProfile): Pair<Boolean, Boolean> {
        val accountId = account.id
        Log.i(tag, "Starting sync for account $accountId")
        // Deliver queued sends first: a send stuck in pending_sends (undo-send
        // countdown expired without the app being opened) must not wait for
        // the user to reopen the inbox. Failures keep the row for the next run.
        try {
            emailRepository.drainPendingSendsForAccount(accountId)
        } catch (e: Exception) {
            Log.w(tag, "Draining pending sends failed for $accountId", e)
        }
        val refreshResult = emailRepository.refreshInbox(InboxTab.INBOX, accountId = accountId)

        if (refreshResult.isFailure) {
            return handleSyncFailure(accountId, refreshResult.exceptionOrNull())
        }

        val newestThread = emailRepository.getLatestInboxThread(accountId)
        val latestAllowedThread = emailRepository.getInboxThreadsFlow(InboxTab.INBOX, accountId)
            .first()
            .maxByOrNull { it.date }

        val checkpointTimestamp = maxOf(newestThread?.date ?: 0L, latestAllowedThread?.date ?: 0L)
        if (checkpointTimestamp <= 0L) {
            Log.w(tag, "No inbox threads available for $accountId")
            return Pair(false, false)
        }

        // Check if the latest allowed message is a draft or was sent by this account to avoid false notifications
        val latestEmail = latestAllowedThread?.let {
            emailRepository.getEmailEntityById(it.latestMessageId, accountId)
        }
        val isLatestDraft = latestEmail?.inDrafts == true
        val isSelfSent = latestEmail?.fromEmail?.equals(account.email, ignoreCase = true) == true

        // Claim atomically before posting so overlapping push, periodic, and adaptive
        // workers cannot all notify for the same message, while preserving the filtered
        // checkpoint even when the newest inbox item is from a blocked sender.
        val timestampAdvance = accountManager.advanceLastKnownEmailTimestamp(accountId, checkpointTimestamp)
        val previousTimestamp = timestampAdvance.previousTimestamp
        val isAllowedTrulyNew = latestAllowedThread != null &&
            previousTimestamp != null &&
            latestAllowedThread.date > previousTimestamp
        val isUnread = latestAllowedThread != null && !latestAllowedThread.isRead

        if (isAllowedTrulyNew && !isLatestDraft && !isSelfSent && isUnread) {
            val disabledAccounts = settingsDataStore.settingsFlow.value.disabledNotificationAccounts
            if (disabledAccounts.contains(accountId)) {
                Log.i(tag, "New email detected for $accountId, but notifications are disabled for this account. Skipping notification banner.")
            } else {
                Log.i(tag, "New email detected for $accountId! Showing notification...")
                showNotification(account, latestAllowedThread!!, accountId.hashCode())
            }
        } else if (latestAllowedThread == null) {
            Log.i(tag, "All inbox senders are blocked or inbox is empty. Skipping notification banner.")
        } else if (isLatestDraft) {
            Log.i(tag, "Newest message is a draft. Skipping notification banner.")
        } else if (isSelfSent) {
            Log.i(tag, "Newest message was sent by this account. Skipping notification banner.")
        } else if (previousTimestamp == null) {
            Log.i(tag, "lastKnownTimestamp was null (first sync baseline). Skipping notification banner.")
        } else {
            Log.i(tag, "No new emails detected (timestamp matched lastKnownTimestamp).")
        }
        return Pair(false, false)
    }

    private fun handleSyncFailure(accountId: String, error: Throwable?): Pair<Boolean, Boolean> {
        val msg = error?.message ?: ""
        return if (msg.contains("sign in", ignoreCase = true) || msg.contains("Session expired", ignoreCase = true) || msg.contains("Authentication failed", ignoreCase = true)) {
            Log.w(tag, "Auth failure for account $accountId — skipping retry")
            Pair(false, true)
        } else {
            Log.e(tag, "refreshInbox failed for account $accountId", error)
            Pair(true, false)
        }
    }

    private suspend fun showNotification(
        account: UserProfile,
        thread: com.shrivatsav.monomail.data.model.EmailThread,
        notificationId: Int
    ) {
        showNewEmailNotification(
            context = context,
            account = account,
            thread = thread,
            notificationId = notificationId,
            quickActions = settingsDataStore.settingsFlow.value.notificationQuickActions,
            profile = settingsDataStore.getNotificationProfile(account.id)
        )
    }
}
