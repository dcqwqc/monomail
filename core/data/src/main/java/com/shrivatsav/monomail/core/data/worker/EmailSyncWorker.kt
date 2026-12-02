package com.shrivatsav.monomail.core.data.worker

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.shrivatsav.monomail.core.data.auth.AccountManager
import com.shrivatsav.monomail.core.data.repository.EmailRepository
import com.shrivatsav.monomail.model.InboxTab
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

@HiltWorker
class EmailSyncWorker @AssistedInject constructor(
    private val syncEngine: InboxSyncEngine,
    private val accountManager: AccountManager,
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {
    companion object {
        const val KEY_ACCOUNT_ID = "account_id"
        private const val TAG = "EmailSyncWorker"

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
        val overallHasFailure = results.any { it.first }
        return if (overallHasFailure) Result.retry() else Result.success()
    }

}
