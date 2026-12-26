package com.youtubeneo.youtubeapi.service

import com.youtubeneo.mediaserviceinterfaces.NotificationsService
import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup
import com.youtubeneo.mediaserviceinterfaces.data.MediaItem
import com.youtubeneo.mediaserviceinterfaces.data.NotificationState
import com.youtubeneo.sharedutils.rx.RxHelper
import com.youtubeneo.youtubeapi.notifications.NotificationsServiceInt
import com.youtubeneo.youtubeapi.notifications.NotificationsServiceIntWrapper
import io.reactivex.Observable

internal object YouTubeNotificationsService: NotificationsService {
    override fun getNotificationItems(): MediaGroup? {
        checkSigned()

        return getNotificationServiceInt().getItems()
    }

    override fun hideNotification(item: MediaItem?) {
        checkSigned()

        getNotificationServiceInt().hideNotification(item)
    }

    override fun setNotificationState(state: NotificationState?) {
        checkSigned()

        getNotificationServiceInt().modifyNotification(state)
    }

    override fun getNotificationItemsObserve(): Observable<MediaGroup> {
        return RxHelper.fromCallable { notificationItems }
    }

    override fun hideNotificationObserve(item: MediaItem?): Observable<Void> {
        return RxHelper.fromRunnable { hideNotification(item) }
    }

    override fun setNotificationStateObserve(state: NotificationState?): Observable<Void> {
        return RxHelper.fromRunnable { setNotificationState(state) }
    }

    private fun checkSigned() {
        getYouTubeSignInService().checkAuth()
    }

    private fun getYouTubeSignInService(): YouTubeSignInService = YouTubeSignInService.instance()
    private fun getNotificationServiceInt(): NotificationsServiceInt = NotificationsServiceIntWrapper
}