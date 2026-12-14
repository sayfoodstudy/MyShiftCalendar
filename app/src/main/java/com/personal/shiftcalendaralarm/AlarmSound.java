package com.personal.shiftcalendaralarm;

import android.content.Context;
import android.database.Cursor;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

public class AlarmSound {
    public static final String PHONE_DEFAULT_LABEL = "휴대폰 기본 알람음";

    public static Uri systemDefaultUri() {
        Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        return uri;
    }

    public static boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    public static Uri parse(String value) {
        if (isEmpty(value)) return null;
        try {
            return Uri.parse(value.trim());
        } catch (Exception e) {
            return null;
        }
    }

    public static Uri resolve(String alarmSound, String appDefaultSound) {
        Uri uri = parse(alarmSound);
        if (uri == null) uri = parse(appDefaultSound);
        if (uri == null) uri = systemDefaultUri();
        return uri;
    }

    public static String title(Context context, String value) {
        Uri uri = parse(value);
        if (uri == null) return PHONE_DEFAULT_LABEL;

        String title = null;
        try {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                title = queryString(context, uri, OpenableColumns.DISPLAY_NAME);
            } else if (MediaStore.AUTHORITY.equals(uri.getAuthority())) {
                title = queryString(context, uri, MediaStore.Audio.Media.TITLE);
            }
        } catch (Exception ignored) { }

        if (isEmpty(title)) {
            try {
                Ringtone ringtone = RingtoneManager.getRingtone(context, uri);
                if (ringtone != null) title = ringtone.getTitle(context);
            } catch (Exception ignored) { }
        }
        return isEmpty(title) ? "선택한 알람음" : title;
    }

    private static String queryString(Context context, Uri uri, String column) {
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(uri, new String[]{column}, null, null, null);
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return null;
    }
}
