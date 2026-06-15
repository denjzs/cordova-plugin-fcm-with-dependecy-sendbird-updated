package com.gae.scaffolder.plugin;

import android.util.Log;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.HashMap;
import java.util.Map;

public class MyFirebaseMessagingService extends FirebaseMessagingService {

    private static final String TAG = "FCMPlugin";

    @Override
    public void onNewToken(String token) {
        super.onNewToken(token);
        Log.d(TAG, "New token: " + token);
        FCMPlugin.sendTokenRefresh(token);
    }

    @Override
    public void onMessageReceived(RemoteMessage remoteMessage) {
        Log.d(TAG, "==> MyFirebaseMessagingService onMessageReceived");

        if (remoteMessage.getNotification() != null) {
            Log.d(TAG, "\tNotification Title: " + remoteMessage.getNotification().getTitle());
            Log.d(TAG, "\tNotification Message: " + remoteMessage.getNotification().getBody());
        }

        Map<String, String> fcmData = remoteMessage.getData();
        Log.d(TAG, "FCM data keys count: " + (fcmData != null ? fcmData.size() : 0));

        if (fcmData != null) {
            for (Map.Entry<String, String> entry : fcmData.entrySet()) {
                Log.d(TAG, "\tKey: " + entry.getKey() + " Value: " + entry.getValue());
            }
        }

        boolean isSendbirdCall = SendbirdCallNotificationHelper.isSendbirdCallMessage(fcmData);
        if (isSendbirdCall) {
            Log.d(TAG, "Sendbird call FCM data message received");
            if (!SendbirdCallNotificationHelper.isAppInForeground(this)) {
                SendbirdCallNotificationHelper.handleSendbirdCallNotification(this, fcmData);
            }
        } else if (fcmData != null && !fcmData.isEmpty() && !SendbirdCallNotificationHelper.isAppInForeground(this)) {
            Log.d(TAG, "FCM data message (unknown shape); not showing call notification");
        }

        Map<String, Object> data = new HashMap<String, Object>();
        data.put("wasTapped", false);

        if (remoteMessage.getNotification() != null) {
            data.put("title", remoteMessage.getNotification().getTitle());
            data.put("body", remoteMessage.getNotification().getBody());
        }

        if (fcmData != null) {
            for (String key : fcmData.keySet()) {
                data.put(key, fcmData.get(key));
            }
        }

        Log.d(TAG, "\tNotification Data: " + data.toString());
        FCMPlugin.sendPushPayload(data);
    }
}
