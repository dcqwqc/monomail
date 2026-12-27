package com.shrivatsav.monomail.core.data.worker

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import com.shrivatsav.monomail.core.data.auth.AccountManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.TimeUnit

@HiltWorker
class EmailSyncWorker @AssistedInject constructor(
    private val syncEngine: InboxSyncEngine,
    private val accountManager: AccountManager,
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {
    companion object {
        const val KEY_ACCOUNT_ID = "account_id"
        const val KEY_CONTINUE_ADAPTIVE_SYNC = "continue_adaptive_sync"
        private const val TAG = "EmailSyncWorker"
        private const val ADAPTIVE_INTERVAL_MINUTES = 2L
        private const val ADAPTIVE_ACTIVITY_WINDOW_MINUTES = 5L
        private const val FALLBACK_INTERVAL_MINUTES = 15L
        private const val ADAPTIVE_SYNC_WORK_NAME = "adaptive_email_sync"
    }

    override suspend fun doWork(): Result {
        val specificAccountId = inputData.getString(KEY_ACCOUNT_ID)
        val allAccounts = accountManager.getAccounts()
        val accounts = if (specificAccountId != null) {
            allAccounts.filter { it.id == specificAccountId }
        } else {
            allAccounts
        }
        if (accounts.isEmpty()) {
            Log.w(TAG, "No accounts found to sync")
            return Result.success()
        }
        val results = coroutineScope {
            accounts.map { account ->
                async(Dispatchers.IO) { syncEngine.syncAccount(account, backfill = true) }
            }.awaitAll()
        }
        if (results.any { it.first }) return Result.retry()
        if (inputData.getBoolean(KEY_CONTINUE_ADAPTIVE_SYNC, false)) {
            scheduleNextAdaptiveSync(applicationContext, accountManager)
        }
        return Result.success()
    }

    private suspend fun scheduleNextAdaptiveSync(context: Context, accountManager: AccountManager) {
        val lastActive = accountManager.getLastActiveTime()
        val now = System.currentTimeMillis()
        val isRecentlyActive = lastActive > 0 && (now - lastActive) < TimeUnit.MINUTES.toMillis(ADAPTIVE_ACTIVITY_WINDOW_MINUTES)

        val delayMinutes = if (isRecentlyActive) ADAPTIVE_INTERVAL_MINUTES else FALLBACK_INTERVAL_MINUTES
        val workRequest = OneTimeWorkRequestBuilder<EmailSyncWorker>()
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(
                androidx.work.workDataOf(KEY_CONTINUE_ADAPTIVE_SYNC to true)
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            ADAPTIVE_SYNC_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, workRequest
        ).await()
    }
}
