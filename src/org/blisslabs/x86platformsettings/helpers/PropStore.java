/*
 * Copyright (C) 2026 BlissLabs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.blisslabs.x86platformsettings.helpers;

import android.os.SystemProperties;
import android.text.TextUtils;
import android.util.Log;

/**
 * Durable storage for the app's own choices ({@code persist.vendor.x86.*}),
 * plus guarded writes to the live properties the platform reads.
 *
 * <p>Live {@code vendor.*} and {@code media.*} properties do not persist across
 * reboots, so every user choice is saved under {@code persist.vendor.x86.*}
 * and mirrored into the corresponding live property by {@code init.x86_platform.rc},
 * {@link org.blisslabs.x86platformsettings.BootReceiver}, and {@link #mirror}.
 *
 * <p>Mirroring is presence-gated: keys the user never touched are never
 * published, so untouched systems keep their {@code init.sh} and compiled-in
 * defaults.
 */
public final class PropStore {

    private static final String TAG = "PropStore";

    /** Prefix for every durable key this app owns. */
    public static final String PREFIX = "persist.vendor.x86.";

    // GalliumHUD state.
    public static final String HUD_ENABLED = PREFIX + "hud_enabled";
    public static final String HUD_GLOBAL = PREFIX + "hud_global";
    public static final String HUD_METRICS = PREFIX + "hud_metrics";
    public static final String HUD_LAYOUT = PREFIX + "hud_layout";
    public static final String HUD_PERIOD = PREFIX + "hud_period";
    public static final String HUD_VISIBLE = PREFIX + "hud_visible";
    public static final String HUD_OPACITY = PREFIX + "hud_opacity";
    public static final String HUD_SCALE = PREFIX + "hud_scale";
    public static final String HUD_ROTATION = PREFIX + "hud_rotation";
    public static final String HUD_X = PREFIX + "hud_x";
    public static final String HUD_Y = PREFIX + "hud_y";
    public static final String HUD_WIDTH = PREFIX + "hud_w";
    public static final String HUD_HEIGHT = PREFIX + "hud_h";
    public static final String HUD_DYNAMIC = PREFIX + "hud_dyn";
    public static final String HUD_CEILING = PREFIX + "hud_ceiling";

    /** Every GalliumHUD key this app owns. */
    public static final String[] HUD_KEYS = {
            HUD_ENABLED, HUD_GLOBAL, HUD_METRICS, HUD_LAYOUT, HUD_PERIOD,
            HUD_VISIBLE, HUD_OPACITY, HUD_SCALE, HUD_ROTATION, HUD_X, HUD_Y,
            HUD_WIDTH, HUD_HEIGHT, HUD_DYNAMIC, HUD_CEILING,
    };

    // c2.ffmpeg state.
    public static final String FF_THREADS = PREFIX + "ff_threads";
    public static final String FF_FAST = PREFIX + "ff_fast";
    public static final String FF_HWACCEL = PREFIX + "ff_hwaccel";
    public static final String FF_DRM_PRIME = PREFIX + "ff_drm";
    public static final String FF_DEINTERLACE = PREFIX + "ff_deint";
    public static final String FF_VAAPI_DEINTERLACE = PREFIX + "ff_vadeint";
    public static final String FF_RANK = PREFIX + "ff_rank";
    public static final String FF_RANK_AUDIO = PREFIX + "ff_rank_a";
    public static final String FF_RANK_VIDEO = PREFIX + "ff_rank_v";
    public static final String FF_LOGLEVEL = PREFIX + "ff_loglevel";
    public static final String FF_PIXEL_FORMAT = PREFIX + "ff_pixfmt";

    /** Every c2.ffmpeg key this app owns. */
    public static final String[] MEDIA_KEYS = {
            FF_THREADS, FF_FAST, FF_HWACCEL, FF_DRM_PRIME, FF_DEINTERLACE,
            FF_VAAPI_DEINTERLACE, FF_RANK, FF_RANK_AUDIO, FF_RANK_VIDEO,
            FF_LOGLEVEL, FF_PIXEL_FORMAT,
    };

    // c2.android state.
    public static final String C2_PREFER_RGB = PREFIX + "c2_prefer_rgb";
    public static final String C2_FORCE_RGB = PREFIX + "c2_force_rgb";

    /** Every c2.android key this app owns. */
    public static final String[] C2_ANDROID_KEYS = {
            C2_PREFER_RGB, C2_FORCE_RGB,
    };

    /** Every durable key this app owns, for bulk reset paths. */
    public static final String[] OWNED_KEYS = {
            HUD_ENABLED, HUD_GLOBAL, HUD_METRICS, HUD_LAYOUT, HUD_PERIOD,
            HUD_VISIBLE, HUD_OPACITY, HUD_SCALE, HUD_ROTATION, HUD_X, HUD_Y,
            HUD_WIDTH, HUD_HEIGHT, HUD_DYNAMIC, HUD_CEILING,
            FF_THREADS, FF_FAST, FF_HWACCEL, FF_DRM_PRIME, FF_DEINTERLACE,
            FF_VAAPI_DEINTERLACE, FF_RANK, FF_RANK_AUDIO, FF_RANK_VIDEO,
            FF_LOGLEVEL, FF_PIXEL_FORMAT,
            C2_PREFER_RGB, C2_FORCE_RGB,
    };

    private PropStore() {
    }

    /**
     * Reads a stored or live property value. An unset or empty key yields
     * {@code fallback}.
     */
    public static String get(String key, String fallback) {
        String value = SystemProperties.get(key);
        return TextUtils.isEmpty(value) ? fallback : value;
    }

    public static boolean getBoolean(String key, boolean fallback) {
        String value = get(key, null);
        if (value == null) {
            return fallback;
        }
        return parseBoolean(value, fallback);
    }

    public static int getInt(String key, int fallback) {
        String value = get(key, null);
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            Log.w(TAG, "Stored value for " + key + " is not an integer: " + value);
            return fallback;
        }
    }

    /**
     * Reads an unsigned 32-bit integer property (such as Codec2 ranks up to
     * {@code 4294967295} / {@code 0xFFFFFFFF}).
     */
    public static int getUnsignedInt(String key, int fallback) {
        String value = get(key, null);
        if (value == null) {
            return fallback;
        }
        return parseUnsignedInt(value, fallback);
    }

    /** Parses an Android-style boolean property string. */
    public static boolean parseBoolean(String value, boolean fallback) {
        if (TextUtils.isEmpty(value)) {
            return fallback;
        }
        String v = value.trim();
        if (v.equals("1") || v.equalsIgnoreCase("true")
                || v.equalsIgnoreCase("on") || v.equalsIgnoreCase("yes")
                || v.equalsIgnoreCase("y")) {
            return true;
        }
        if (v.equals("0") || v.equalsIgnoreCase("false")
                || v.equalsIgnoreCase("off") || v.equalsIgnoreCase("no")
                || v.equalsIgnoreCase("n")) {
            return false;
        }
        return fallback;
    }

    /**
     * Parses an unsigned 32-bit decimal or {@code 0x}-prefixed hex integer,
     * returning {@code fallback} on malformed or negative input.
     */
    public static int parseUnsignedInt(String value, int fallback) {
        if (TextUtils.isEmpty(value)) {
            return fallback;
        }
        String v = value.trim();
        try {
            if (v.startsWith("0x") || v.startsWith("0X")) {
                return Integer.parseUnsignedInt(v.substring(2), 16);
            }
            return Integer.parseUnsignedInt(v, 10);
        } catch (NumberFormatException e) {
            Log.w(TAG, "Value is not an unsigned 32-bit integer: " + value);
            return fallback;
        }
    }

    /** Stores a durable value. Writing empty string clears the key. */
    public static boolean set(String key, String value) {
        return setLive(key, value);
    }

    public static boolean setBoolean(String key, boolean value) {
        return set(key, value ? "1" : "0");
    }

    public static boolean setInt(String key, int value) {
        return set(key, Integer.toString(value));
    }

    /**
     * Stores an unsigned 32-bit value.
     *
     * <p>{@link #setInt} is wrong for values above {@link Integer#MAX_VALUE}:
     * {@code Integer.toString(0xFFFFFFFF)} renders as {@code "-1"}, which
     * {@code android::base::ParseUint} rejects.
     */
    public static boolean setUnsignedInt(String key, int value) {
        return set(key, Integer.toUnsignedString(value));
    }

    /**
     * Writes a system property directly, turning any {@link RuntimeException}
     * from {@link SystemProperties#set} into a log message and returning
     * whether the write succeeded.
     */
    public static boolean setLive(String key, String value) {
        if (TextUtils.isEmpty(key)) {
            Log.w(TAG, "Refusing to set empty property key");
            return false;
        }
        try {
            SystemProperties.set(key, value == null ? "" : value);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to set " + key, e);
            return false;
        }
    }

    public static String getLive(String key) {
        return get(key, null);
    }

    /**
     * Whether the user has explicitly stored a value for this key.
     *
     * <p>Reset writes an empty string, so a reverted key reports {@code false}
     * again and stops being mirrored on subsequent boots.
     */
    public static boolean has(String key) {
        return !TextUtils.isEmpty(SystemProperties.get(key));
    }

    /**
     * Mirrors a stored choice into the live property the platform reads, only
     * when the user actually stored that choice.
     *
     * @return true if the stored key was present and the live write succeeded.
     */
    public static boolean mirror(String storedKey, String liveKey) {
        if (!has(storedKey)) {
            return false;
        }
        return setLive(liveKey, SystemProperties.get(storedKey));
    }

    /**
     * Drops every stored key and clears all live properties this app drives.
     */
    public static void resetAll() {
        for (String key : OWNED_KEYS) {
            setLive(key, "");
        }
        for (String option : LiveProps.MESA_OPTIONS) {
            MesaOptions.clear(option);
        }
        LiveProps.clearAll();
        LiveProps.clearC2Android();
    }
}
