package dev.pocketfront

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class NotifItem(val key: String, val app: String, val title: String, val text: String, val time: Long)

/** Shows your Android notifications in the quick settings panel (needs notification access). */
class NotificationService : NotificationListenerService() {
    override fun onListenerConnected() {
        instance = this
        refresh()
    }

    override fun onListenerDisconnected() {
        instance = null
        _items.value = emptyList()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        val list = runCatching { activeNotifications?.toList() }.getOrNull() ?: emptyList()
        _items.value = list
            .filter { it.isClearable && !it.isOngoing && it.packageName != packageName }
            .sortedByDescending { it.postTime }
            .take(30)
            .map { sbn ->
                val extras = sbn.notification.extras
                val app = runCatching {
                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
                }.getOrDefault(sbn.packageName)
                NotifItem(
                    key = sbn.key,
                    app = app,
                    title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                    text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
                    time = sbn.postTime,
                )
            }
    }

    companion object {
        private val _items = MutableStateFlow<List<NotifItem>>(emptyList())
        val items: StateFlow<List<NotifItem>> = _items
        private var instance: NotificationService? = null

        fun clearAll() {
            instance?.let { runCatching { it.cancelAllNotifications() } }
        }
    }
}
