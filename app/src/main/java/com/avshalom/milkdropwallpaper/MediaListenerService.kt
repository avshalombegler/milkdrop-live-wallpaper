package com.avshalom.milkdropwallpaper

import android.service.notification.NotificationListenerService

/**
 * Does nothing by itself. Android only lets an app read the active media sessions
 * (which app is playing) when the user has granted it notification access.
 */
class MediaListenerService : NotificationListenerService()
