package uz.carhome;

import android.service.notification.NotificationListenerService;

/**
 * Empty listener. Android only lets an app read which song is playing in other
 * apps when the user grants it "notification access"; this service is what
 * appears in that settings list.
 */
public class MediaListener extends NotificationListenerService {
}
