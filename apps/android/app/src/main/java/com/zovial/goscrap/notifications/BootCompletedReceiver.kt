package com.zovial.goscrap.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.firebase.messaging.FirebaseMessaging
import com.zovial.goscrap.GoScrapApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != "android.intent.action.MY_PACKAGE_REPLACED"
        ) {
            return
        }

        val app = context.applicationContext as? GoScrapApp ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                NotificationChannels.ensureAll(context)
                val session = app.container.sessionStore.current()
                if (session.isLoggedIn) {
                    runCatching {
                        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                            if (!token.isNullOrBlank()) {
                                CoroutineScope(Dispatchers.IO).launch {
                                    app.container.authRepository.updateFcmToken(token)
                                }
                            }
                        }
                    }
                    ChatNotificationManager.restoreUnreadNotifications(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
