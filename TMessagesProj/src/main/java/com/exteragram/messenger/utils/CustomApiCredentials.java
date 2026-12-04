/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.telegram.messenger.ApplicationLoader;

import java.util.regex.Pattern;

/**
 * api_id / api_hash entered by the user on the login screen.
 * <p>
 * Every Telegram client identifies itself with a pair from my.telegram.org. A build made without
 * the project's private keys has none, so the user can put their own pair here; it replaces the
 * built-in one for the whole app. The network layer reads the api_id only when it starts, so a
 * change takes effect after a restart of the app.
 */
public final class CustomApiCredentials {

    private static final String PREFS_NAME = "customApiCredentials";
    private static final String KEY_APP_ID = "appId";
    private static final String KEY_APP_HASH = "appHash";
    private static final Pattern APP_HASH_PATTERN = Pattern.compile("^[0-9a-fA-F]{32}$");

    private static volatile boolean loaded;
    private static int appId;
    private static String appHash;

    private CustomApiCredentials() {
    }

    private static SharedPreferences prefs() {
        final Context context = ApplicationLoader.applicationContext;
        return context == null ? null : context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static void load() {
        if (loaded) {
            return;
        }
        final SharedPreferences prefs = prefs();
        if (prefs == null) {
            return;
        }
        final int id = prefs.getInt(KEY_APP_ID, 0);
        final String hash = prefs.getString(KEY_APP_HASH, null);
        if (isValidAppId(id) && isValidAppHash(hash)) {
            appId = id;
            appHash = hash;
        } else {
            appId = 0;
            appHash = null;
        }
        loaded = true;
    }

    /** Whether the user has set their own pair. */
    public static boolean isSet() {
        load();
        return appId != 0 && appHash != null;
    }

    /** The user's api_id, or 0 if none is set. */
    public static int getAppId() {
        load();
        return appHash != null ? appId : 0;
    }

    /** The user's api_hash, or null if none is set. */
    public static String getAppHash() {
        load();
        return appId != 0 ? appHash : null;
    }

    public static boolean isValidAppId(int id) {
        return id > 0;
    }

    public static boolean isValidAppHash(String hash) {
        return !TextUtils.isEmpty(hash) && APP_HASH_PATTERN.matcher(hash).matches();
    }

    /** Parses the api_id the way the user typed it; returns 0 if it is not a valid id. */
    public static int parseAppId(String text) {
        if (text == null) {
            return 0;
        }
        try {
            final int id = Integer.parseInt(text.trim());
            return isValidAppId(id) ? id : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static void save(int id, String hash) {
        final SharedPreferences prefs = prefs();
        if (prefs == null || !isValidAppId(id) || !isValidAppHash(hash)) {
            return;
        }
        prefs.edit().putInt(KEY_APP_ID, id).putString(KEY_APP_HASH, hash.toLowerCase()).commit();
        loaded = false;
    }

    public static void clear() {
        final SharedPreferences prefs = prefs();
        if (prefs == null) {
            return;
        }
        prefs.edit().clear().commit();
        loaded = false;
    }

    /** Starts the app again, so the network layer picks the new pair up. */
    public static void restartApp(Activity activity) {
        if (activity == null) {
            return;
        }
        final Intent intent = activity.getPackageManager().getLaunchIntentForPackage(activity.getPackageName());
        activity.finishAffinity();
        if (intent != null) {
            activity.startActivity(intent);
        }
        System.exit(0);
    }
}
