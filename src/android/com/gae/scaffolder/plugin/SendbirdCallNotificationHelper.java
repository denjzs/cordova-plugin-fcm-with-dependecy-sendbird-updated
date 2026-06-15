package com.gae.scaffolder.plugin;

import android.app.ActivityManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import org.json.JSONObject;

import java.util.List;
import java.util.Map;

/**
 * Shows a system notification for Sendbird Calls FCM data messages.
 * Sendbird delivers call pushes as data-only FCM; when the app is killed no JS runs,
 * so we must post the notification from native code here.
 */
public final class SendbirdCallNotificationHelper {

    private static final String TAG = "FCMPlugin";
    private static final String CHANNEL_ID = "sendbird_incoming_call";
    private static final int NOTIFICATION_ID = 99001;

    private SendbirdCallNotificationHelper() {}

    static boolean isSendbirdCallMessage(Map<String, String> data) {
        if (data == null || data.isEmpty()) {
            return false;
        }
        if (data.containsKey("sendbird_call")) {
            return true;
        }
        for (Map.Entry<String, String> entry : data.entrySet()) {
            String lowerKey = entry.getKey().toLowerCase();
            if (lowerKey.startsWith("sendbird")) {
                return true;
            }
            if (lowerKey.contains("sendbird") && lowerKey.contains("call")) {
                return true;
            }
            if (lowerKey.contains("direct_call") || lowerKey.equals("call_id")) {
                return true;
            }
            String value = entry.getValue();
            if (value != null) {
                String lowerValue = value.toLowerCase();
                if (lowerValue.contains("sendbird") && lowerValue.contains("call")) {
                    return true;
                }
            }
        }
        return false;
    }

    static void handleSendbirdCallNotification(Context context, Map<String, String> fcmData) {
        String commandType = getCommandType(fcmData);
        Log.d(TAG, "Sendbird call command type: " + commandType);

        if ("dial".equals(commandType)) {
            showIncomingCallNotification(context, fcmData);
            return;
        }

        if ("cancel".equals(commandType) || "end".equals(commandType)) {
            cancelIncomingCallNotification(context);
            return;
        }

        Log.d(TAG, "Sendbird call command ignored for notification");
    }

    static void showIncomingCallNotification(Context context, Map<String, String> fcmData) {
        if (context == null || fcmData == null) {
            return;
        }

        try {
            NotificationManager notificationManager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (notificationManager == null) {
                return;
            }

            createNotificationChannel(context, notificationManager);

            String[] parsed = parseCallerFromPayload(fcmData);
            String title = parsed[0];
            String body = parsed[1];
            Intent intent = new Intent(context, FCMPluginActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            intent.setAction("FCM_PLUGIN_ACTIVITY");

            for (Map.Entry<String, String> entry : fcmData.entrySet()) {
                intent.putExtra(entry.getKey(), entry.getValue());
            }
            intent.putExtra("sendBirdNotification", true);
            intent.putExtra("wasTapped", false);

            int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                pendingFlags |= PendingIntent.FLAG_IMMUTABLE;
            }

            PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                intent,
                pendingFlags
            );

            Uri ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);

            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(context.getApplicationInfo().icon)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setOngoing(true)
                .setSound(ringtoneUri)
                .setVibrate(new long[] { 0, 1000, 1000, 1000 })
                .setContentIntent(pendingIntent)
                .setFullScreenIntent(pendingIntent, true);

            notificationManager.notify(NOTIFICATION_ID, builder.build());
            Log.d(TAG, "Sendbird incoming call notification displayed");
        } catch (Exception e) {
            Log.e(TAG, "Failed to show Sendbird call notification: " + e.getMessage());
        }
    }

    private static void cancelIncomingCallNotification(Context context) {
        if (context == null) {
            return;
        }

        NotificationManager notificationManager =
            (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager != null) {
            notificationManager.cancel(NOTIFICATION_ID);
            Log.d(TAG, "Sendbird incoming call notification cancelled");
        }
    }

    private static String getCommandType(Map<String, String> fcmData) {
        if (fcmData == null || !fcmData.containsKey("sendbird_call")) {
            return "";
        }

        try {
            JSONObject root = new JSONObject(fcmData.get("sendbird_call"));
            if (root.has("command")) {
                JSONObject command = root.getJSONObject("command");
                if (command.has("type") && !command.isNull("type")) {
                    return command.getString("type");
                }
            }
        } catch (Exception e) {
            Log.d(TAG, "Could not parse Sendbird command type: " + e.getMessage());
        }

        return "";
    }

    private static String[] parseCallerFromPayload(Map<String, String> fcmData) {
        String title = "Incoming call";
        String body = "You have an incoming call";

        if (!fcmData.containsKey("sendbird_call")) {
            return new String[] { title, body };
        }

        try {
            JSONObject root = new JSONObject(fcmData.get("sendbird_call"));
            if (root.has("caller")) {
                JSONObject caller = root.getJSONObject("caller");
                if (caller.has("nickname") && !caller.isNull("nickname")) {
                    String nickname = caller.getString("nickname");
                    if (nickname.length() > 0) {
                        body = nickname + " is calling";
                        return new String[] { title, body };
                    }
                }
                if (caller.has("userId") && !caller.isNull("userId")) {
                    body = caller.getString("userId") + " is calling";
                }
            }
        } catch (Exception e) {
            Log.d(TAG, "Could not parse sendbird_call payload: " + e.getMessage());
        }

        return new String[] { title, body };
    }

    private static void createNotificationChannel(
        Context context,
        NotificationManager notificationManager
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }

        NotificationChannel existing = notificationManager.getNotificationChannel(CHANNEL_ID);
        if (existing != null) {
            return;
        }

        Uri ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        AudioAttributes audioAttributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();

        NotificationChannel channel = new NotificationChannel(
            CHANNEL_ID,
            "Incoming calls",
            NotificationManager.IMPORTANCE_HIGH
        );
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            channel.setBypassDnd(true);
        }
        channel.setDescription("Incoming Sendbird voice and video calls");
        channel.enableVibration(true);
        channel.setVibrationPattern(new long[] { 0, 1000, 1000, 1000 });
        channel.setSound(ringtoneUri, audioAttributes);
        channel.setLockscreenVisibility(NotificationCompat.VISIBILITY_PUBLIC);

        notificationManager.createNotificationChannel(channel);
    }

    static boolean isAppInForeground(Context context) {
        try {
            ActivityManager activityManager =
                (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (activityManager == null) {
                return false;
            }

            List<ActivityManager.RunningAppProcessInfo> processes =
                activityManager.getRunningAppProcesses();
            if (processes == null) {
                return false;
            }

            String packageName = context.getPackageName();
            for (ActivityManager.RunningAppProcessInfo process : processes) {
                if (process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
                    && packageName.equals(process.processName)) {
                    return true;
                }
            }
        } catch (Exception e) {
            Log.d(TAG, "isAppInForeground check failed: " + e.getMessage());
        }
        return false;
    }
}
