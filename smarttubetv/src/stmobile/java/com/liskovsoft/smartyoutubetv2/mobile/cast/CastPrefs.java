package com.liskovsoft.smartyoutubetv2.mobile.cast;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

final class CastPrefs {
    private static final String PREFS_NAME = "mobile_cast_prefs";
    private static final String KEY_DEVICE_ID = "device_id";

    private CastPrefs() {}

    static String deviceId(Context context) {
        SharedPreferences p = prefs(context);
        String id = p.getString(KEY_DEVICE_ID, null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            p.edit().putString(KEY_DEVICE_ID, id).apply();
        }
        return id;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
