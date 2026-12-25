package nickrout.lenslauncher.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import androidx.appcompat.app.AppCompatDelegate;

/**
 * Created by nicholasrout on 2016/04/02.
 */
public class Settings {

    public static final float DEFAULT_ICON_SIZE = 18.0f;
    public static final float DEFAULT_DISTORTION_FACTOR = 2.5f;
    public static final float DEFAULT_SCALE_FACTOR = 1.0f;
    public static final long DEFAULT_ANIMATION_TIME = 200;
    public static final boolean DEFAULT_VIBRATE_APP_HOVER = false;
    public static final boolean DEFAULT_VIBRATE_APP_LAUNCH = true;
    public static final boolean DEFAULT_SHOW_NAME_APP_HOVER = true;
    public static final boolean DEFAULT_SHOW_TOUCH_SELECTION = false;
    public static final boolean DEFAULT_SHOW_NEW_APP_TAG = true;
    public static final boolean DEFAULT_USAGE_RINGS = true;
    public static final boolean DEFAULT_SHOW_CLOCK = true;
    public static final boolean DEFAULT_JOYSTICK = true;
    public static final boolean DEFAULT_GESTURE_PAD = true;
    public static final boolean DEFAULT_PAD_ARROWS = true;
    public static final boolean DEFAULT_PAD_HAPTICS = true;
    public static final boolean DEFAULT_LEFT_HANDED = false;
    public static final boolean DEFAULT_APP_NAMES = false;
    public static final String KEY_SUGGESTIONS = "suggestions"; // a soft green glow on the app you usually open around now
    public static final boolean DEFAULT_SUGGESTIONS = true;
    public static final String KEY_LEARN_PLACES = "learn_places"; // Suggestions also notice coming to a place (Your routine)
    public static final boolean DEFAULT_LEARN_PLACES = false; // off: it is about where you are, so you choose it
    public static final String KEY_COOL_DOWN = "cool_down"; // apps opened 8+ times in the last hour fade a little
    public static final boolean DEFAULT_COOL_DOWN = false;
    public static final String KEY_TRAY_LETTERS = "tray_letters"; // a small letter on the first app of each letter
    public static final boolean DEFAULT_TRAY_LETTERS = false; // off: there for those who want it (Settings › Home)
    public static final String KEY_LETTER_SIZE = "tray_letter_size"; // 1 (small) .. 10 (big)
    public static final int DEFAULT_LETTER_SIZE = 5;
    public static final String KEY_LETTER_PLACE = "tray_letter_place"; // 0 top corner, 1 under the app, 2 above it, 3 between apps (a line before the first app, letter on top)
    public static final int DEFAULT_LETTER_PLACE = 0;
    // docs/mockups/letter-styles-all.html: 0 plain, 1 bold, 2 big, 3 badge, 4 with a line; plain is the default
    public static final String KEY_LETTER_STYLE = "tray_letter_style";
    public static final int DEFAULT_LETTER_STYLE = 0;
    public static final String KEY_LETTER_COLOR = "tray_letter_color"; // 0 accent, 1 white, 2 gold, 3 grey
    public static final int DEFAULT_LETTER_COLOR = 0;
    public static final int DEFAULT_JOYSTICK_STYLE = 0; // JoystickView.Style.HAIRLINE
    public static final int DEFAULT_PAD_STYLE = 0;      // GesturePadView.Style.HAIRLINE
    public static final int DEFAULT_JOYSTICK_SPEED = 1; // 0 slow (2x), 1 normal (3x), 2 fast (4x)
    public static final int DEFAULT_HALO_STYLE = 1;     // 0 gap + glow, 1 gap (default: a plain line, no glow), 2 glow, 3 dots
    public static final int DEFAULT_BOTTOM_LAYOUT = 0;  // 0 separate controls, 1 split zones
    public static final int DEFAULT_HALO_SOURCE = 0;    // 0 opens from Pollex, 1 Android screen time (usage access)
    public static final boolean DEFAULT_MAGNIFIER_DOT = false;
    public static final boolean DEFAULT_SEARCH_BOTTOM = true;
    public static final boolean DEFAULT_AUTO_OPEN = true;
    public static final boolean DEFAULT_RECENTS = true;
    public static final boolean DEFAULT_TODAY_CARD = true;
    public static final boolean DEFAULT_NOTIFICATION_DOTS = false;
    public static final boolean DEFAULT_FLICK_CANCEL = true;
    public static final int DEFAULT_ICON_STYLE = 0;      // 0 original colours, 1 monochrome
    public static final int DEFAULT_CLOCK_SUBTITLE = 0;  // 0 nothing, 1 next alarm, 2 battery, 3 second time zone, 4 next event
    public static final int DEFAULT_SECOND_ZONE = 0;     // index into R.array.second_zones
    public static final int DEFAULT_HOME_STYLE = 1;      // Tray. 0 classic, 1 tray, 2 editorial, 3 focus row
    public static final String DEFAULT_BACKGROUND = "Wallpaper";
    public static final String DEFAULT_BACKGROUND_COLOR = "#FF121113"; // graphite (was the old pink)
    public static final String DEFAULT_HIGHLIGHT_COLOR = "#FFE0643A";
    public static final String DEFAULT_ICON_PACK_LABEL_NAME = "Default Icon Pack";
    public static final int DEFAULT_SORT_TYPE = 0;
    public static final int DEFAULT_NIGHT_MODE = AppCompatDelegate.MODE_NIGHT_YES;

    // These values are for the progress bars, their real values = (MAX_VALUE / INTERVAL (eg. 2)) + MIN_VALUE
    public static final int MAX_ICON_SIZE = 45;
    public static final int MAX_DISTORTION_FACTOR = 9;
    public static final int MAX_SCALE_FACTOR = 5;
    public static final int MAX_ANIMATION_TIME = 600;

    public static final int SHOW_NEW_APP_TAG_DURATION = 12 * 60 * 60 * 1000; /* An app has the new tag for twelve hours. If openCount >= 1, the new tag is not drawn. */

    public static final float MIN_ICON_SIZE = 10.0f;
    public static final float MIN_DISTORTION_FACTOR = 0.5f;
    public static final float MIN_SCALE_FACTOR = 1.0f;
    public static final long MIN_ANIMATION_TIME = 100;

    public static final float DEFAULT_FLOAT = Float.MIN_VALUE;
    public static final long DEFAULT_LONG = Long.MIN_VALUE;
    public static final boolean DEFAULT_BOOLEAN = false;
    public static final String DEFAULT_STRING = "";

    public static final String KEY_ICON_SIZE = "min_icon_size";
    public static final String KEY_DISTORTION_FACTOR = "distortion_factor";
    public static final String KEY_SCALE_FACTOR = "scale_factor";
    public static final String KEY_ANIMATION_TIME = "animation_time";
    public static final String KEY_VIBRATE_APP_HOVER = "vibrate_app_hover";
    public static final String KEY_VIBRATE_APP_LAUNCH = "vibrate_app_launch";
    public static final String KEY_SHOW_NAME_APP_HOVER = "show_name_app_hover";
    public static final String KEY_SHOW_TOUCH_SELECTION = "show_touch_selection";
    public static final String KEY_SHOW_NEW_APP_TAG = "show_new_tag_app";
    public static final String KEY_USAGE_RINGS = "usage_rings";
    public static final String KEY_SHOW_CLOCK = "show_clock";
    public static final String KEY_JOYSTICK = "joystick";
    public static final String KEY_GESTURE_PAD = "gesture_pad";
    public static final String KEY_PAD_ARROWS = "pad_arrows";
    public static final String KEY_PAD_HAPTICS = "pad_haptics";
    public static final String KEY_LEFT_HANDED = "left_handed";
    public static final String KEY_APP_NAMES = "app_names_on_grid";
    public static final String KEY_JOYSTICK_STYLE = "joystick_style";
    public static final String KEY_PAD_STYLE = "pad_style";
    public static final String KEY_CROSSHAIR = "crosshair"; // 0 open cross, 1 open cross + dot, 2 full cross, 3 off
    public static final int DEFAULT_CROSSHAIR = 0;
    public static final String KEY_JOYSTICK_SPEED = "joystick_speed";
    public static final String KEY_WALKTHROUGH_DONE = "walkthrough_done";
    public static final String KEY_HALO_STYLE = "halo_style";
    // 0 gold ring, 1 gold arc, 2 gold dashes, 3 gold glow, 4 off. A new key: the old "favourite_mark" had 3 = off,
    // and is carried over once (see sharedPreferences()), so nobody's Off turns into the new glow.
    public static final String KEY_FAV_MARK = "favourite_mark_v2";
    public static final int FAV_MARK_OFF = 4;
    public static final String KEY_FREE_MODE = "free_mode"; // own order and groups instead of a sort
    public static final boolean DEFAULT_FREE_MODE = false;
    public static final int DEFAULT_FAV_MARK = 0;
    public static final String KEY_BOTTOM_LAYOUT = "bottom_layout";
    public static final String KEY_HALO_SOURCE = "halo_source";
    public static final String KEY_MAGNIFIER_DOT = "magnifier_dot";
    public static final String KEY_SPLIT_LINE = "split_line";
    public static final String KEY_MAGNET = "magnetic_cursor";
    public static final String KEY_FOCUS_ROW_SIZE = "focus_row_size"; // 0 small, 1 medium, 2 large, 3 extra large
    public static final int DEFAULT_FOCUS_ROW_SIZE = 1;
    public static final String KEY_FOCUS_ROW_COUNT = "focus_row_count"; // 0..3 = 3..6 apps
    // the apps picked for the focus row, as app identifiers in the order picked; empty = favourites, then recent apps
    public static final String KEY_FOCUS_ROW_APPS = "focus_row_apps";
    public static final int DEFAULT_FOCUS_ROW_COUNT = 1;
    // 0 favourites then recent apps, 1 the apps picked. The picks stay when switching back and forth.
    public static final String KEY_FOCUS_ROW_MODE = "focus_row_mode";
    public static final String KEY_LAST_ROW = "last_row"; // a short last row of the grid: 0 left, 1 centre, 2 right
    public static final int DEFAULT_LAST_ROW = 0;
    public static final String KEY_FOCUS = "focus_hours";
    public static final boolean DEFAULT_FOCUS = false;
    public static final String KEY_FOCUS_START = "focus_start"; // minutes after midnight
    public static final int DEFAULT_FOCUS_START = 9 * 60;
    public static final String KEY_FOCUS_END = "focus_end";
    public static final int DEFAULT_FOCUS_END = 17 * 60;
    public static final String KEY_FOCUS_APPS = "focus_apps"; // package names, comma separated
    public static final String KEY_FOCUS_STRENGTH = "focus_strength"; // 0 soft (pause), 1 firm (longer pause, notifications wait), 2 strict (code)
    public static final int DEFAULT_FOCUS_STRENGTH = 0;
    public static final String KEY_FOCUS_HIDE = "focus_hide"; // 1: focus apps leave home during focus, 0: they fade
    public static final int DEFAULT_FOCUS_HIDE = 0;
    public static final String KEY_FOCUS_CODE = "focus_code"; // salted SHA-256 of the focus code, "" when none
    public static final String KEY_FOCUS_BREAK_LEN = "focus_break_len"; // 0..3 = 5, 10, 15, 20 minutes
    public static final int DEFAULT_FOCUS_BREAK_LEN = 0;
    public static final String KEY_FOCUS_BREAKS = "focus_breaks"; // 0..4 = none, 1, 2, 3, as many as you like
    public static final int DEFAULT_FOCUS_BREAKS = 2;
    public static final String KEY_DAILY_LIMITS = "daily_limits"; // "package=minutes,package=minutes"
    public static final boolean DEFAULT_MAGNET = false; // off: it can feel odd at first; on for those who want it
    public static final String KEY_PEEK = "read_without_opening"; // rest the magnifier on an app with a dot: its newest message
    public static final boolean DEFAULT_PEEK = false; // off: it reads what notifications say, so you choose it
    public static final String KEY_FLICK = "flick_to_open"; // a quick flick of the joystick opens one of three apps (util/Flick.kt)
    public static final boolean DEFAULT_FLICK = false; // off until you choose it
    public static final String KEY_FLICK_APPS = "flick_apps";
    public static final String KEY_FLICK_THUMB = "flick_thumb"; // from the try-out
    public static final String KEY_FLICK_USES = "flick_uses"; // the icons round the joystick show for the first ones
    public static final String KEY_TAP_LAST = "joystick_tap_last"; // a tap on the joystick opens the last app (util/LastApps.kt)
    public static final boolean DEFAULT_TAP_LAST = true;
    public static final String KEY_OWN_LOOK = "own_look"; // your own mix, kept while a ready-made look is worn (util/Looks.kt)
    public static final String KEY_WORN_LOOK = "worn_look"; // the ready-made look put on last, empty when it was your own mix
    public static final String KEY_FAVOUR_USED = "favour_used_apps"; // between two icons the joystick picks the one you open more (util/Lean.kt)
    public static final boolean DEFAULT_FAVOUR_USED = true;
    public static final String KEY_MAGNET_STRENGTH = "magnet_strength"; // 1 (barely) .. 10 (strong)
    public static final int DEFAULT_MAGNET_STRENGTH = 5;
    public static final String KEY_ZONE_DOT = "zone_dot"; // split joystick third: a small grey dot at rest
    public static final boolean DEFAULT_ZONE_DOT = false;
    public static final boolean DEFAULT_SPLIT_LINE = true;
    public static final String KEY_SEARCH_BOTTOM = "search_bottom";
    public static final String KEY_AUTO_OPEN = "auto_open";
    public static final String KEY_RECENTS = "recents";
    public static final String KEY_UPDATE_CHECK = "update_check"; // ask GitHub once a day for the latest version (Updates)
    public static final boolean DEFAULT_UPDATE_CHECK = true;
    public static final String KEY_NEW_APPS = "new_apps_section"; // app list: apps installed in the last 24 hours
    public static final boolean DEFAULT_NEW_APPS = true;
    public static final long NEW_APPS_WINDOW = 24L * 60 * 60 * 1000;
    public static final String KEY_TODAY_CARD = "today_card";
    public static final String KEY_CALENDAR_CARD = "calendar_card";
    public static final String KEY_WEATHER = "weather"; // 0 off, 1 on the date line, 2 own line with more
    public static final int DEFAULT_WEATHER = 0;
    public static final boolean DEFAULT_CALENDAR_CARD = true;
    public static final String KEY_NOTIFICATION_DOTS = "notification_dots";
    public static final String KEY_FLICK_CANCEL = "flick_cancel";
    public static final String KEY_ICON_STYLE = "icon_style";
    public static final String KEY_CLOCK_SUBTITLE = "clock_subtitle";
    public static final String KEY_SECOND_ZONE = "second_zone";
    public static final String KEY_HOME_STYLE = "home_style";
    public static final String KEY_BACKGROUND = "background";
    public static final String KEY_BACKGROUND_COLOR = "background_color";
    public static final String KEY_HIGHLIGHT_COLOR = "show_touch_selection_color";
    public static final String KEY_ICON_PACK_LABEL_NAME = "icon_pack_label_name";
    public static final String KEY_SORT_TYPE = "sort_type";
    public static final String KEY_NIGHT_MODE = "night_mode";

    private Context mContext;
    private SharedPreferences mPrefs;

    public Settings(Context context) {
        mContext = context;
    }

    // Pictures in Settings of a look that is not chosen yet (ui/HomePicture.kt): while one is being drawn, the main thread
    // reads these values instead of the saved ones and writes nothing. Other threads always see the real settings.
    private static java.util.Map<String, Object> sTried = null;

    public static void startTrying(java.util.Map<String, Object> tried) {
        sTried = tried;
    }

    /** True while a picture is being drawn with a pretend value for this setting. */
    public static boolean isTried(String name) {
        return sTried != null && sTried.containsKey(name);
    }

    public static void stopTrying() {
        sTried = null;
    }

    private SharedPreferences sharedPreferences() {
        SharedPreferences real = realPreferences();
        return sTried != null && android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
                ? new TryPrefs(real, sTried) : real;
    }

    private SharedPreferences realPreferences() {
        if (mPrefs == null) {
            mPrefs = PreferenceManager.getDefaultSharedPreferences(mContext);
            if (!mPrefs.contains("joystick_looks_v3")) {
                // 3.2.3: one list of joystick looks for both bars (0 hairline, 1 classic, 2 thin ring, 3 dot, 4 empty).
                // Split had Empty / Dot / Magnifier dot; Separate had a Travelling dot (both just repeated the
                // crosshair, so they are gone). Everyone keeps what they saw at rest.
                android.content.SharedPreferences.Editor e = mPrefs.edit().putBoolean("joystick_looks_v3", true);
                if (mPrefs.getInt(KEY_BOTTOM_LAYOUT, DEFAULT_BOTTOM_LAYOUT) == 1) {
                    e.putInt(KEY_JOYSTICK_STYLE, mPrefs.getBoolean(KEY_ZONE_DOT, false) ? 3 : 4);
                } else if (mPrefs.getInt(KEY_JOYSTICK_STYLE, DEFAULT_JOYSTICK_STYLE) == 4) {
                    e.putInt(KEY_JOYSTICK_STYLE, 3); // travelling dot: its dot at rest
                }
                e.apply();
            }
            if (!mPrefs.contains(KEY_FAV_MARK) && mPrefs.contains("favourite_mark")) {
                int old = mPrefs.getInt("favourite_mark", DEFAULT_FAV_MARK);
                mPrefs.edit().putInt(KEY_FAV_MARK, old == 3 ? FAV_MARK_OFF : old).apply();
            }
        }
        return mPrefs;
    }

    public void save(String name, int value) {
        sharedPreferences().edit().putInt(name, value).apply();
    }

    public @AppCompatDelegate.NightMode int getNightMode() {
        switch (sharedPreferences().getInt(KEY_NIGHT_MODE, DEFAULT_NIGHT_MODE)) {
            case AppCompatDelegate.MODE_NIGHT_AUTO:
                return AppCompatDelegate.MODE_NIGHT_AUTO;
            case AppCompatDelegate.MODE_NIGHT_NO:
                return AppCompatDelegate.MODE_NIGHT_NO;
            case AppCompatDelegate.MODE_NIGHT_YES:
                return AppCompatDelegate.MODE_NIGHT_YES;
            default:
                return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
    }

    public void save(String name, float value) {
        sharedPreferences().edit().putFloat(name, value).apply();
    }

    public float getFloat(String name) {
        if (name.equals(KEY_ICON_SIZE)) {
            if (sharedPreferences().getFloat(name, DEFAULT_ICON_SIZE) < MIN_ICON_SIZE) {
                save(name, MIN_ICON_SIZE);
            } else if (sharedPreferences().getFloat(name, DEFAULT_ICON_SIZE) > getMaxFloatValue(name)) {
                save(name, getMaxFloatValue(name));
            }
            return sharedPreferences().getFloat(name, DEFAULT_ICON_SIZE);
        } else if (name.equals(KEY_DISTORTION_FACTOR)) {
            if (sharedPreferences().getFloat(name, DEFAULT_DISTORTION_FACTOR) < MIN_DISTORTION_FACTOR) {
                save(name, MIN_DISTORTION_FACTOR);
            } else if (sharedPreferences().getFloat(name, DEFAULT_DISTORTION_FACTOR) > getMaxFloatValue(name)) {
                save(name, getMaxFloatValue(name));
            }
            return sharedPreferences().getFloat(name, DEFAULT_DISTORTION_FACTOR);
        } else if (name.equals(KEY_SCALE_FACTOR)) {
            if (sharedPreferences().getFloat(name, DEFAULT_SCALE_FACTOR) < MIN_SCALE_FACTOR) {
                save(name, MIN_SCALE_FACTOR);
            } else if (sharedPreferences().getFloat(name, DEFAULT_SCALE_FACTOR) > getMaxFloatValue(name)) {
                save(name, getMaxFloatValue(name));
            }
            return sharedPreferences().getFloat(name, DEFAULT_SCALE_FACTOR);
        } else {
            return sharedPreferences().getFloat(name, DEFAULT_FLOAT);
        }
    }

    public void save(String name, long value) {
        sharedPreferences().edit().putLong(name, value).apply();
    }

    public long getLong(String name) {
        if (name.equals(KEY_ANIMATION_TIME)) {
            if (sharedPreferences().getLong(name, DEFAULT_ANIMATION_TIME) < MIN_ANIMATION_TIME) {
                save(name, MIN_ANIMATION_TIME);
            } else if (sharedPreferences().getLong(name, DEFAULT_ANIMATION_TIME) > getMaxLongValue(name)) {
                save(name, getMaxLongValue(name));
            }
            return sharedPreferences().getLong(name, DEFAULT_ANIMATION_TIME);
        } else {
            return sharedPreferences().getLong(name, DEFAULT_LONG);
        }
    }

    public void save(String name, String value) {
        sharedPreferences().edit().putString(name, value).apply();
    }

    public String getString(String name) {
        if (name.equals(KEY_BACKGROUND)) {
            return sharedPreferences().getString(name, DEFAULT_BACKGROUND);
        } else if (name.equals(KEY_BACKGROUND_COLOR)) {
            return sharedPreferences().getString(name, DEFAULT_BACKGROUND_COLOR);
        } else if (name.equals(KEY_HIGHLIGHT_COLOR)) {
            return sharedPreferences().getString(name, DEFAULT_HIGHLIGHT_COLOR);
        } else if (name.equals(KEY_ICON_PACK_LABEL_NAME)) {
            return sharedPreferences().getString(name, DEFAULT_ICON_PACK_LABEL_NAME);
        } else {
            return sharedPreferences().getString(name, DEFAULT_STRING);
        }
    }


    public void save(String name, boolean value) {
        sharedPreferences().edit().putBoolean(name, value).apply();
    }

    public boolean getBoolean(String name) {
        if (name.equals(KEY_VIBRATE_APP_HOVER)) {
            return sharedPreferences().getBoolean(name, DEFAULT_VIBRATE_APP_HOVER);
        } else if (name.equals(KEY_VIBRATE_APP_LAUNCH)) {
            return sharedPreferences().getBoolean(name, DEFAULT_VIBRATE_APP_LAUNCH);
        } else if (name.equals(KEY_SHOW_NAME_APP_HOVER)) {
            return sharedPreferences().getBoolean(name, DEFAULT_SHOW_NAME_APP_HOVER);
        } else if (name.equals(KEY_SHOW_TOUCH_SELECTION)) {
            return sharedPreferences().getBoolean(name, DEFAULT_SHOW_TOUCH_SELECTION);
        } else if (name.equals(KEY_SHOW_NEW_APP_TAG)) {
            return sharedPreferences().getBoolean(name, DEFAULT_SHOW_NEW_APP_TAG);
        } else if (name.equals(KEY_USAGE_RINGS)) {
            return sharedPreferences().getBoolean(name, DEFAULT_USAGE_RINGS);
        } else if (name.equals(KEY_SHOW_CLOCK)) {
            return sharedPreferences().getBoolean(name, DEFAULT_SHOW_CLOCK);
        } else if (name.equals(KEY_JOYSTICK)) {
            return sharedPreferences().getBoolean(name, DEFAULT_JOYSTICK);
        } else if (name.equals(KEY_GESTURE_PAD)) {
            return sharedPreferences().getBoolean(name, DEFAULT_GESTURE_PAD);
        } else if (name.equals(KEY_PAD_ARROWS)) {
            return sharedPreferences().getBoolean(name, DEFAULT_PAD_ARROWS);
        } else if (name.equals(KEY_PAD_HAPTICS)) {
            return sharedPreferences().getBoolean(name, DEFAULT_PAD_HAPTICS);
        } else if (name.equals(KEY_LEFT_HANDED)) {
            return sharedPreferences().getBoolean(name, DEFAULT_LEFT_HANDED);
        } else if (name.equals(KEY_APP_NAMES)) {
            return sharedPreferences().getBoolean(name, DEFAULT_APP_NAMES);
        } else if (name.equals(KEY_FREE_MODE)) {
            return sharedPreferences().getBoolean(name, DEFAULT_FREE_MODE);
        } else if (name.equals(KEY_COOL_DOWN)) {
            return sharedPreferences().getBoolean(name, DEFAULT_COOL_DOWN);
        } else if (name.equals(KEY_SUGGESTIONS)) {
            return sharedPreferences().getBoolean(name, DEFAULT_SUGGESTIONS);
        } else if (name.equals(KEY_TRAY_LETTERS)) {
            return sharedPreferences().getBoolean(name, DEFAULT_TRAY_LETTERS);
        } else if (name.equals(KEY_MAGNIFIER_DOT)) {
            return sharedPreferences().getBoolean(name, DEFAULT_MAGNIFIER_DOT);
        } else if (name.equals(KEY_ZONE_DOT)) {
            return sharedPreferences().getBoolean(name, DEFAULT_ZONE_DOT);
        } else if (name.equals(KEY_CALENDAR_CARD)) {
            return sharedPreferences().getBoolean(name, DEFAULT_CALENDAR_CARD);
        } else if (name.equals(KEY_FOCUS)) {
            return sharedPreferences().getBoolean(name, DEFAULT_FOCUS);
        } else if (name.equals(KEY_PEEK)) {
            return sharedPreferences().getBoolean(name, DEFAULT_PEEK);
        } else if (name.equals(KEY_FLICK)) {
            return sharedPreferences().getBoolean(name, DEFAULT_FLICK);
        } else if (name.equals(KEY_TAP_LAST)) {
            return sharedPreferences().getBoolean(name, DEFAULT_TAP_LAST);
        } else if (name.equals(KEY_FAVOUR_USED)) {
            return sharedPreferences().getBoolean(name, DEFAULT_FAVOUR_USED);
        } else if (name.equals(KEY_MAGNET)) {
            return sharedPreferences().getBoolean(name, DEFAULT_MAGNET);
        } else if (name.equals(KEY_SPLIT_LINE)) {
            return sharedPreferences().getBoolean(name, DEFAULT_SPLIT_LINE);
        } else if (name.equals(KEY_SEARCH_BOTTOM)) {
            return sharedPreferences().getBoolean(name, DEFAULT_SEARCH_BOTTOM);
        } else if (name.equals(KEY_AUTO_OPEN)) {
            return sharedPreferences().getBoolean(name, DEFAULT_AUTO_OPEN);
        } else if (name.equals(KEY_UPDATE_CHECK)) {
            return sharedPreferences().getBoolean(name, DEFAULT_UPDATE_CHECK);
        } else if (name.equals(KEY_NEW_APPS)) {
            return sharedPreferences().getBoolean(name, DEFAULT_NEW_APPS);
        } else if (name.equals(KEY_RECENTS)) {
            return sharedPreferences().getBoolean(name, DEFAULT_RECENTS);
        } else if (name.equals(KEY_TODAY_CARD)) {
            return sharedPreferences().getBoolean(name, DEFAULT_TODAY_CARD);
        } else if (name.equals(KEY_NOTIFICATION_DOTS)) {
            return sharedPreferences().getBoolean(name, DEFAULT_NOTIFICATION_DOTS);
        } else if (name.equals(KEY_FLICK_CANCEL)) {
            return sharedPreferences().getBoolean(name, DEFAULT_FLICK_CANCEL);
        } else {
            return sharedPreferences().getBoolean(name, DEFAULT_BOOLEAN);
        }
    }

    // back to the default (getters fall back to defaults for missing keys)
    public void remove(String name) {
        sharedPreferences().edit().remove(name).apply();
    }

    /** How many apps the focus row holds (3 to 6). */
    public int focusRowSize() {
        return 3 + Math.max(0, Math.min(3, getInt(KEY_FOCUS_ROW_COUNT, DEFAULT_FOCUS_ROW_COUNT)));
    }

    /** The apps picked for the focus row, in order. */
    public java.util.List<String> focusRowPicked() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String id : getString(KEY_FOCUS_ROW_APPS).split(",")) {
            if (!id.trim().isEmpty()) out.add(id.trim());
        }
        return out;
    }

    /** True when the row shows the apps you pick (picks made before this setting existed count as yes). */
    public boolean focusRowPicks() {
        return getInt(KEY_FOCUS_ROW_MODE, focusRowPicked().isEmpty() ? 0 : 1) == 1;
    }

    /** The letter style in use: the one chosen, or the nearest one that exists where the letters sit. */
    public int letterStyle() {
        return SettingsRules.letterStyle(getInt(KEY_LETTER_PLACE, DEFAULT_LETTER_PLACE), getInt(KEY_LETTER_STYLE, DEFAULT_LETTER_STYLE));
    }

    /** The home layout in use: Editorial is only its header, so without a clock it is Classic. */
    public int homeStyle() {
        int style = getInt(KEY_HOME_STYLE, DEFAULT_HOME_STYLE);
        return style == 2 && !getBoolean(KEY_SHOW_CLOCK) ? 0 : style;
    }

    /** What SettingsRules needs to know; the light page is the screen's own (Settings can follow the system). */
    public SettingsRules.State rulesState(boolean lightPage, boolean suggestionsOn) {
        AppSorter.SortType sort = getSortType();
        return new SettingsRules.State(getBoolean(KEY_SHOW_CLOCK), getInt(KEY_CLOCK_SUBTITLE, DEFAULT_CLOCK_SUBTITLE),
                homeStyle(), focusRowPicks(), getBoolean(KEY_FREE_MODE),
                sort == AppSorter.SortType.LABEL_ASCENDING || sort == AppSorter.SortType.LABEL_DESCENDING,
                getBoolean(KEY_TRAY_LETTERS), getBoolean(KEY_USAGE_RINGS), getBoolean(KEY_JOYSTICK), getBoolean(KEY_GESTURE_PAD),
                getBoolean(KEY_MAGNET), getInt(KEY_BOTTOM_LAYOUT, DEFAULT_BOTTOM_LAYOUT) == 1, lightPage, suggestionsOn,
                getInt(KEY_FOCUS_BREAKS, DEFAULT_FOCUS_BREAKS), sort == AppSorter.SortType.THUMB_REACH, getBoolean(KEY_NOTIFICATION_DOTS), getBoolean(KEY_FLICK));
    }

    public int getInt(String name, int defaultValue) {
        return sharedPreferences().getInt(name, defaultValue);
    }

    /** A long kept with save(name, long), 0 when missing. */
    public long sharedLong(String name) {
        return sharedPreferences().getLong(name, 0L);
    }

    public void save(AppSorter.SortType value) {
        save(KEY_SORT_TYPE, value.ordinal());
    }

    public AppSorter.SortType getSortType() {
        int ordinal = sharedPreferences().getInt(KEY_SORT_TYPE, DEFAULT_SORT_TYPE);
        AppSorter.SortType[] types = AppSorter.SortType.values();
        return types[Math.max(0, Math.min(types.length - 1, ordinal))];
    }

    public float getMaxFloatValue(String name) {
        if (name.equals(KEY_ICON_SIZE)) {
            return (float) MAX_ICON_SIZE + MIN_ICON_SIZE;
        } else if (name.equals(KEY_DISTORTION_FACTOR)) {
            return (float) MAX_DISTORTION_FACTOR / 2 + MIN_DISTORTION_FACTOR;
        } else if (name.equals(KEY_SCALE_FACTOR)) {
            return (float) MAX_SCALE_FACTOR / 2 + MIN_SCALE_FACTOR;
        } else {
            return DEFAULT_FLOAT;
        }
    }

    public long getMaxLongValue(String name) {
        if (name.equals(KEY_ANIMATION_TIME)) {
            return (long) MAX_ANIMATION_TIME / 2 + MIN_ANIMATION_TIME;
        } else {
            return DEFAULT_LONG;
        }
    }
}
