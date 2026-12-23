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

import java.util.Locale;

/**
 * Reads and writes Mesa driver options through Android system properties.
 *
 * <p>This mirrors {@code os_get_android_option()} in
 * {@code external/mesa/src/util/os_misc.c} exactly, so the values this app
 * writes are the ones Mesa itself will pick up:
 *
 * <ol>
 *   <li>Mesa checks {@code getenv()} first, then falls back to properties.</li>
 *   <li>An option name is lowercased, {@code '_'} becomes {@code '.'}, and
 *       {@code "mesa."} is prepended unless the name already starts with
 *       {@code "MESA_"}. {@code GALLIUM_HUD} therefore becomes
 *       {@code mesa.gallium.hud}.</li>
 *   <li>That key is probed under {@code debug.}, {@code vendor.} and bare, in
 *       that order of preference.</li>
 *   <li>For each prefix a {@code .001}, {@code .002}, ... sequence is
 *       concatenated first; the sequence stops at the first unset index. Only
 *       if no numbered property is set does the plain property get read.</li>
 * </ol>
 *
 * <p>Note that {@code persist.} is deliberately <em>not</em> in Mesa's prefix
 * list, so nothing here writes it. Long-lived state is kept in
 * {@code persist.vendor.x86.*} by {@link PropStore} (or device-protected
 * {@code SharedPreferences} for unbounded sets) and pushed into the live
 * {@code vendor.mesa.*} properties on demand.
 *
 * <p>The split-property handling exists because a single non-{@code ro.}
 * property value is capped at {@link #PROP_VALUE_MAX} bytes, while a realistic
 * {@code GALLIUM_HUD} or {@code GALLIUM_HUD_APP} string can exceed that.
 */
public final class MesaOptions {

    private static final String TAG = "MesaOptions";

    /** A property value holds at most 91 usable bytes, excluding the NUL. */
    public static final int PROP_VALUE_MAX = 91;

    /** Upper bound Mesa reads; kept in sync with OS_ANDROID_OPTION_MAX_CHUNKS. */
    private static final int MAX_CHUNKS = 999;

    /**
     * Upper bound on concatenated option length in bytes, matching
     * {@code OS_ANDROID_OPTION_MAX_VALUE - 1} in {@code os_misc.c}.
     */
    private static final int MAX_VALUE_LENGTH = 4095;

    /** Prefix order Mesa probes, highest preference first. */
    private static final String[] PREFIXES = {"debug.", "vendor.", ""};

    /**
     * Prefix this app writes to.
     *
     * <p>Reads keep {@link #PREFIXES} verbatim so that what the app sees is
     * exactly what Mesa will see, {@code debug.} winning over {@code vendor.}
     * if both happen to be set. Writes go to {@code vendor.}, because these
     * are platform hardware tunables rather than debug scratch space.
     */
    private static final String WRITE_PREFIX = "vendor.";

    /**
     * Longest property name Mesa's {@code os_get_android_option()} reads
     * ({@code PROPERTY_KEY_MAX = 128} on Android API 26+, minus NUL). Android
     * 8+ removed the legacy 31-byte property name cap.
     */
    private static final int MAX_NAME_LENGTH = 127;

    private MesaOptions() {
    }

    /**
     * Translates a Mesa option name into the bare property key Mesa derives
     * from it, e.g. {@code GALLIUM_HUD} to {@code mesa.gallium.hud}.
     */
    public static String toPropertyKey(String option) {
        StringBuilder key = new StringBuilder();
        if (!option.startsWith("MESA_")) {
            key.append("mesa.");
        }
        key.append(option);
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c == '_') {
                key.setCharAt(i, '.');
            } else {
                key.setCharAt(i, Character.toLowerCase(c));
            }
        }
        return key.toString();
    }

    /**
     * Reads the effective value of a Mesa option using Mesa's own resolution
     * order, so the UI reflects what a newly started process would actually
     * see. Returns {@code null} when the option is unset.
     */
    public static String get(String option) {
        String bare = toPropertyKey(option);
        for (String prefix : PREFIXES) {
            String chunked = readChunks(prefix + bare);
            if (chunked != null) {
                return chunked;
            }
            String plain = SystemProperties.get(prefix + bare);
            if (!TextUtils.isEmpty(plain)) {
                return plain;
            }
        }
        return null;
    }

    /**
     * Reads an option as a boolean. An unset option yields {@code fallback},
     * which matches how Mesa applies its own compiled-in defaults.
     */
    public static boolean getBoolean(String option, boolean fallback) {
        String value = get(option);
        return value == null ? fallback : isTruthy(value);
    }

    /**
     * Reads an option as an integer. Mesa parses these with
     * {@code strtoll(s, &end, 0)}, so hex and octal prefixes are honoured; the
     * UI only ever writes plain decimal.
     */
    public static int getInt(String option, int fallback) {
        String value = get(option);
        if (TextUtils.isEmpty(value)) {
            return fallback;
        }
        try {
            return Integer.decode(value.trim());
        } catch (NumberFormatException e) {
            Log.w(TAG, "Option " + option + " is not an integer: " + value);
            return fallback;
        }
    }

    /**
     * Writes an option value, splitting it across numbered properties when it
     * does not fit into a single one.
     *
     * <p>Exactly one representation is left behind: a value that fits is stored
     * plainly, and a longer one is stored as {@code .001}, {@code .002}, ...
     * Any stale trailing chunk from a previous longer write is cleared, because
     * Mesa keeps reading until the first unset index and a leftover tail would
     * silently re-append itself to a shorter value.
     *
     * <p>A null or empty value clears the option, which makes Mesa fall back to
     * its compiled-in default.
     */
    public static void set(String option, String value) {
        String key = WRITE_PREFIX + toPropertyKey(option);

        if (TextUtils.isEmpty(value)) {
            clear(option);
            return;
        }

        if (value.length() <= PROP_VALUE_MAX) {
            if (!canWrite(key, option)) {
                return;
            }
            clearChunksFrom(key, 1);
            write(key, option, value);
            return;
        }

        // Splitting appends ".001", so the base name has to leave room for it.
        if (key.length() + ".001".length() > MAX_NAME_LENGTH) {
            Log.w(TAG, "Refusing to split " + option + ": " + key
                    + " plus a chunk suffix would exceed the " + MAX_NAME_LENGTH
                    + " byte property name limit");
            return;
        }

        String capped = value;
        if (capped.length() > MAX_VALUE_LENGTH) {
            Log.w(TAG, "Option " + option + " is too long, value truncated at "
                    + MAX_VALUE_LENGTH + " bytes");
            capped = capped.substring(0, MAX_VALUE_LENGTH);
        }

        int chunks = 0;
        for (int start = 0; start < capped.length(); start += PROP_VALUE_MAX) {
            if (chunks == MAX_CHUNKS) {
                break;
            }
            chunks++;
            write(chunkKey(key, chunks), option, capped.substring(start,
                    Math.min(capped.length(), start + PROP_VALUE_MAX)));
        }

        // Drop any leftover chunks from an earlier longer value so Mesa does
        // not concatenate stale data past the new end.
        clearChunksFrom(key, chunks + 1);

        // A plain property would be ignored while the sequence is live, but
        // leaving one behind would resurface the moment the sequence is
        // cleared. Keep exactly one representation on disk.
        write(key, option, "");
    }

    /** Clears every representation of an option, leaving Mesa's default. */
    public static void clear(String option) {
        String key = WRITE_PREFIX + toPropertyKey(option);
        clearChunksFrom(key, 1);
        write(key, option, "");
    }

    /**
     * Writes one property, turning a rejected write into a log line.
     * {@code SystemProperties.set} throws on any failure, and a settings app
     * has no reason to crash over a property it cannot set.
     */
    private static void write(String key, String option, String value) {
        try {
            SystemProperties.set(key, value);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to set " + key + " for option " + option, e);
        }
    }

    /** Whether a property name fits within Mesa's key buffer. */
    private static boolean canWrite(String key, String option) {
        if (key.length() > MAX_NAME_LENGTH) {
            Log.w(TAG, "Refusing to set " + option + ": " + key + " is "
                    + key.length() + " bytes, over the " + MAX_NAME_LENGTH
                    + " byte property name limit");
            return false;
        }
        return true;
    }

    private static String chunkKey(String baseKey, int index) {
        return baseKey + String.format(Locale.US, ".%03d", index);
    }

    /**
     * Concatenates a {@code .001}, {@code .002}, ... sequence. Returns
     * {@code null} when the first index is unset, which is how Mesa decides to
     * fall back to the plain property.
     */
    private static String readChunks(String key) {
        StringBuilder value = new StringBuilder();
        for (int n = 1; n <= MAX_CHUNKS; n++) {
            String chunk = SystemProperties.get(chunkKey(key, n));
            if (TextUtils.isEmpty(chunk)) {
                break;
            }
            value.append(chunk);
        }
        return value.length() == 0 ? null : value.toString();
    }

    /**
     * Clears any set chunks starting at {@code startIndex}, probing one index
     * past an empty slot so a pre-existing hole cannot leave an orphan behind.
     */
    private static void clearChunksFrom(String key, int startIndex) {
        int last = startIndex - 1;
        for (int n = startIndex; n <= MAX_CHUNKS; n++) {
            if (TextUtils.isEmpty(SystemProperties.get(chunkKey(key, n)))) {
                if (n == MAX_CHUNKS
                        || TextUtils.isEmpty(SystemProperties.get(chunkKey(key, n + 1)))) {
                    break;
                }
            } else {
                last = n;
            }
        }
        for (int n = startIndex; n <= last; n++) {
            write(chunkKey(key, n), key, "");
        }
    }

    private static boolean isTruthy(String value) {
        String v = value.trim();
        return v.equals("1") || v.equalsIgnoreCase("y") || v.equalsIgnoreCase("yes")
                || v.equalsIgnoreCase("t") || v.equalsIgnoreCase("true")
                || v.equalsIgnoreCase("on");
    }
}
