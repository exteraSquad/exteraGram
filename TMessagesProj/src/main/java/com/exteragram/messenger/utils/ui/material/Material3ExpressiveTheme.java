/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui.material;

import android.content.SharedPreferences;
import android.content.res.Configuration;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.utils.ui.MonetUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NotificationCenter;
import org.telegram.ui.ActionBar.Theme;

/**
 * Dynamic color part of the Material 3 Expressive preset.
 * <p>
 * Enabling switches the app to the built-in Monet themes, which take their colors from the system
 * wallpaper palette (Material You, Android 12+): "Monet Light" for the day and "Monet Dark" for the
 * night, with the night theme following the system dark mode. The themes and night mode the user
 * had before are remembered and put back when the preset is turned off.
 */
public final class Material3ExpressiveTheme {

    public static final String MONET_LIGHT = "Monet Light";
    public static final String MONET_DARK = "Monet Dark";

    private static final String KEY_SAVED = "m3eThemeSaved";
    private static final String KEY_DAY_THEME = "m3eDayTheme";
    private static final String KEY_NIGHT_THEME = "m3eNightTheme";
    private static final String KEY_AUTO_NIGHT_TYPE = "m3eAutoNightType";

    private Material3ExpressiveTheme() {
    }

    /** Dynamic colors need the system palette, available since Android 12. */
    public static boolean isSupported() {
        return MonetUtils.isSupported()
                && Theme.getTheme(MONET_LIGHT) != null
                && Theme.getTheme(MONET_DARK) != null;
    }

    public static void apply(boolean enabled) {
        if (!isSupported()) {
            return;
        }
        if (enabled) {
            enable();
        } else {
            restore();
        }
    }

    private static void enable() {
        final Theme.ThemeInfo light = Theme.getTheme(MONET_LIGHT);
        final Theme.ThemeInfo dark = Theme.getTheme(MONET_DARK);
        final SharedPreferences prefs = ExteraConfig.getPreferences();

        if (!prefs.getBoolean(KEY_SAVED, false)) {
            final Theme.ThemeInfo day = Theme.getCurrentTheme();
            final Theme.ThemeInfo night = Theme.getCurrentNightTheme();
            prefs.edit()
                    .putBoolean(KEY_SAVED, true)
                    .putString(KEY_DAY_THEME, day != null ? day.getKey() : null)
                    .putString(KEY_NIGHT_THEME, night != null ? night.getKey() : null)
                    .putInt(KEY_AUTO_NIGHT_TYPE, Theme.selectedAutoNightType)
                    .apply();
        }

        Theme.selectedAutoNightType = Theme.AUTO_NIGHT_TYPE_SYSTEM;
        if (isSystemInDarkMode()) {
            Theme.setCurrentDayTheme(light);
            Theme.setCurrentNightTheme(dark);
            Theme.saveAutoNightThemeConfig();
            if (Theme.getActiveTheme() != dark) {
                switchTheme(dark, true);
            }
        } else {
            Theme.setCurrentNightTheme(dark);
            Theme.saveAutoNightThemeConfig();
            if (Theme.getActiveTheme() != light) {
                switchTheme(light, false);
            }
        }
    }

    private static void restore() {
        final SharedPreferences prefs = ExteraConfig.getPreferences();
        if (!prefs.getBoolean(KEY_SAVED, false)) {
            return;
        }
        final Theme.ThemeInfo day = getTheme(prefs.getString(KEY_DAY_THEME, null));
        final Theme.ThemeInfo night = getTheme(prefs.getString(KEY_NIGHT_THEME, null));
        final int autoNightType = prefs.getInt(KEY_AUTO_NIGHT_TYPE, Theme.AUTO_NIGHT_TYPE_NONE);
        prefs.edit()
                .remove(KEY_SAVED)
                .remove(KEY_DAY_THEME)
                .remove(KEY_NIGHT_THEME)
                .remove(KEY_AUTO_NIGHT_TYPE)
                .apply();

        // only undo what the preset set up: themes the user picked by hand since then stay
        final boolean wasNight = Theme.isCurrentThemeNight();
        final Theme.ThemeInfo currentNight = Theme.getCurrentNightTheme();
        final Theme.ThemeInfo currentDay = Theme.getCurrentTheme();
        final boolean restoreNight = Theme.selectedAutoNightType == Theme.AUTO_NIGHT_TYPE_SYSTEM
                && currentNight != null && MONET_DARK.equals(currentNight.getKey());
        final boolean restoreDay = day != null && currentDay != null && MONET_LIGHT.equals(currentDay.getKey());

        if (restoreNight) {
            Theme.selectedAutoNightType = autoNightType;
            if (night != null) {
                Theme.setCurrentNightTheme(night);
            }
            Theme.saveAutoNightThemeConfig();
        }

        if (wasNight && Theme.selectedAutoNightType != Theme.AUTO_NIGHT_TYPE_NONE) {
            // night mode stays on screen: remember the day theme and show the restored night theme
            if (restoreDay) {
                Theme.setCurrentDayTheme(day);
            }
            final Theme.ThemeInfo nightTheme = Theme.getCurrentNightTheme();
            if (restoreNight && nightTheme != null && Theme.getActiveTheme() != nightTheme) {
                switchTheme(nightTheme, true);
            }
        } else if (restoreDay && Theme.getActiveTheme() != day) {
            switchTheme(day, false);
        }
        // the restored night mode may want the other theme right now
        Theme.checkAutoNightThemeConditions(true);
    }

    private static Theme.ThemeInfo getTheme(String key) {
        return key == null ? null : Theme.getTheme(key);
    }

    private static void switchTheme(Theme.ThemeInfo theme, boolean night) {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needSetDayNightTheme, theme, night, null, -1);
    }

    private static boolean isSystemInDarkMode() {
        final int mode = ApplicationLoader.applicationContext.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }
}
