package com.shrivatsav.monomail.core.data.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import com.shrivatsav.monomail.core.data.auth.AccountManager
import com.shrivatsav.monomail.core.data.auth.UserProfile
import com.shrivatsav.monomail.core.data.repository.EmailRepository
import com.shrivatsav.monomail.core.data.settings.SettingsDataStore
import com.shrivatsav.monomail.core.data.settings.SyncFrequency
import com.shrivatsav.monomail.core.network.provider.imap.ImapProvider
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@AndroidEntryPoint
class InboxPushService : Service() {
    @Inject lateinit var accounts: AccountManager
    @Inject lateinit var settings: SettingsDataStore
    @Inject lateinit var repository: EmailRepository
    @Inject lateinit var sync: InboxSyncEngine

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watcher: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Mail sync", NotificationManager.IMPORTANCE_LOW))
        val open = packageManager.getLaunchIntentForPackage(packageName)
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(com.shrivatsav.monomail.core.data.R.drawable.ic_notification_leaf)
            .setContentTitle("Mail sync")
            .setContentText("Listening for new emails")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(open?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) })
            .build()
        startForeground(NOTIFICATION, notification)
        if (watcher?.isActive != true) {
            watcher = scope.launch {
                combine(accounts.accountsFlow, settings.settingsFlow.map { it.syncFrequency }.distinctUntilChanged()) { profiles, frequency ->
                    if (frequency == SyncFrequency.MANUAL) emptyList() else profiles.filter { it.provider == "imap" }
                }.distinctUntilChanged().collectLatest { profiles ->
                    if (profiles.isEmpty()) {
                        stopSelf()
                    } else {
                        supervisorScope {
                            profiles.forEach { account -> launch { monitor(account) } }
                            awaitCancellation()
                        }
                    }
                }
            }
        }
        return START_STICKY
    }

    private suspend fun monitor(account: UserProfile) {
        var failures = 0
        while (currentCoroutineContext().isActive) {
            try {
                val provider = repository.getProviderForAccount(account.id) as? ImapProvider ?: return
                provider.watchInboxChanges {
                    val result = sync.syncAccount(account, backfill = false)
                    if (result.first || result.second) throw IllegalStateException("Inbox refresh unsuccessful")
                    failures = 0
                    Log.i("InboxPush", "Inbox sync completed")
                }
                delay(1_000)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failures = (failures + 1).coerceAtMost(5)
                Log.w("InboxPush", "Reconnecting after " + e.javaClass.simpleName)
                try {
                    sync.syncAccount(account, backfill = false)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (ignored: Exception) {
                    Log.w("InboxPush", "Fallback sync unsuccessful")
                }
                delay(minOf(120_000L, 10_000L * (1L shl failures)))
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "inbox_push"
        private const val NOTIFICATION = 0xD1

        fun start(context: Context) {
            if (!com.shrivatsav.monomail.core.data.BuildConfig.IS_GITHUB_BUILD) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, InboxPushService::class.java))
            } catch (e: RuntimeException) {
                Log.w("InboxPush", "Start deferred: " + e.javaClass.simpleName)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, InboxPushService::class.java))
        }
    }
}

class InboxPushRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            InboxPushService.start(context)
        }
    }
}
