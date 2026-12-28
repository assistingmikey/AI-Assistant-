package com.assistingmikey.assistant

import android.service.notification.NotificationListenerService

/**
 * User-enabled notification listener used only as Android's authorization
 * token for reading active media sessions through MediaSessionManager.
 * Neelm does not inspect or store ordinary notification contents.
 */
class MusicNotificationListener : NotificationListenerService()
