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

import android.text.TextUtils;

/**
 * Maps stored media choices onto the properties read by
 * {@code external/stagefright-plugins}, and resolves effective display values
 * following the HAL's own fallback chain (user override -> live property ->
 * legacy {@code init.sh} property -> compiled-in default).
 *
 * <p>Apply cadence:
 * <ul>
 *   <li>Thread count, fast mode, DRM-PRIME output, deinterlacing, pixel format,
 *       hardware acceleration, and FFmpeg log level are read when a codec
 *       component is created or opened, so they apply on the next stream.</li>
 *   <li>Component ranks are listed once and cached in {@code mediaserver}
 *       ({@code MediaCodecList} / {@code Codec2Client}), so changing a rank
 *       requires restarting {@code service media} ({@code mediaserver}).</li>
 * </ul>
 */
public final class MediaConfig {

    /** Thread count sentinel meaning "let FFmpeg choose automatically". */
    public static final int THREADS_AUTO = 0;

    private MediaConfig() {
    }

    /**
     * Pushes the c2.ffmpeg and c2.android properties the user explicitly set
     * into the live properties. Untouched keys are never published.
     */
    public static void apply() {
        PropStore.mirror(PropStore.FF_THREADS, LiveProps.FF_THREADS);
        PropStore.mirror(PropStore.FF_FAST, LiveProps.FF_FAST);
        PropStore.mirror(PropStore.FF_DRM_PRIME, LiveProps.FF_DRM_PRIME);
        PropStore.mirror(PropStore.FF_DEINTERLACE, LiveProps.FF_DEINTERLACE);
        PropStore.mirror(PropStore.FF_VAAPI_DEINTERLACE, LiveProps.FF_VAAPI_DEINTERLACE);
        PropStore.mirror(PropStore.FF_HWACCEL, LiveProps.FF_HWACCEL);
        PropStore.mirror(PropStore.FF_LOGLEVEL, LiveProps.FF_LOGLEVEL);
        PropStore.mirror(PropStore.FF_PIXEL_FORMAT, LiveProps.FF_PIXEL_FORMAT);

        applyRanks();

        PropStore.mirror(PropStore.C2_PREFER_RGB, LiveProps.C2_PREFER_RGB_FORMAT);
        PropStore.mirror(PropStore.C2_FORCE_RGB, LiveProps.C2_FORCE_RGB_FORMAT);
    }

    /**
     * Republishes rank overrides. {@code service.cpp} falls back from
     * {@code .rank.audio} / {@code .rank.video} to {@code .rank}, so leaving
     * unset per-media keys absent preserves inheritance.
     */
    private static void applyRanks() {
        PropStore.mirror(PropStore.FF_RANK, LiveProps.FF_RANK);
        PropStore.mirror(PropStore.FF_RANK_AUDIO, LiveProps.FF_RANK_AUDIO);
        PropStore.mirror(PropStore.FF_RANK_VIDEO, LiveProps.FF_RANK_VIDEO);
    }

    // ---- Effective display readers (stored -> live -> legacy -> default) ----

    public static boolean effectiveHwaccel() {
        String raw = firstNonEmpty(PropStore.FF_HWACCEL, LiveProps.FF_HWACCEL, null);
        return PropStore.parseBoolean(raw, LiveProps.DEFAULT_HWACCEL);
    }

    public static boolean effectiveDrmPrime() {
        String raw = firstNonEmpty(
                PropStore.FF_DRM_PRIME, LiveProps.FF_DRM_PRIME, LiveProps.FF_LEGACY_DRM_PRIME);
        return PropStore.parseBoolean(raw, LiveProps.DEFAULT_DRM_PRIME);
    }

    public static boolean effectiveFast() {
        String raw = firstNonEmpty(
                PropStore.FF_FAST, LiveProps.FF_FAST, LiveProps.FF_LEGACY_FAST);
        return PropStore.parseBoolean(raw, LiveProps.DEFAULT_FAST);
    }

    public static int effectiveThreads() {
        String raw = firstNonEmpty(
                PropStore.FF_THREADS, LiveProps.FF_THREADS, LiveProps.FF_LEGACY_THREADS);
        if (TextUtils.isEmpty(raw)) {
            return THREADS_AUTO;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return THREADS_AUTO;
        }
    }

    public static String effectiveDeinterlace() {
        String raw = firstNonEmpty(
                PropStore.FF_DEINTERLACE, LiveProps.FF_DEINTERLACE,
                LiveProps.FF_LEGACY_DEINTERLACE);
        return TextUtils.isEmpty(raw) ? LiveProps.DEFAULT_DEINTERLACE : raw;
    }

    public static String effectiveVaapiDeinterlace() {
        String raw = firstNonEmpty(
                PropStore.FF_VAAPI_DEINTERLACE, LiveProps.FF_VAAPI_DEINTERLACE,
                LiveProps.FF_LEGACY_VAAPI_DEINTERLACE);
        return TextUtils.isEmpty(raw) ? LiveProps.DEFAULT_VAAPI_DEINTERLACE : raw;
    }

    public static String effectivePixelFormat() {
        String raw = firstNonEmpty(
                PropStore.FF_PIXEL_FORMAT, LiveProps.FF_PIXEL_FORMAT,
                LiveProps.FF_LEGACY_PIXEL_FORMAT);
        return TextUtils.isEmpty(raw) ? LiveProps.DEFAULT_PIXEL_FORMAT : raw;
    }

    public static String effectiveLoglevel() {
        String raw = firstNonEmpty(
                PropStore.FF_LOGLEVEL, LiveProps.FF_LOGLEVEL, LiveProps.FF_LEGACY_LOGLEVEL);
        return TextUtils.isEmpty(raw) ? LiveProps.DEFAULT_LOGLEVEL : raw;
    }

    public static int effectiveRank() {
        String raw = firstNonEmpty(
                PropStore.FF_RANK, LiveProps.FF_RANK, LiveProps.FF_LEGACY_RANK);
        return PropStore.parseUnsignedInt(raw, LiveProps.DEFAULT_RANK);
    }

    public static int effectiveRankAudio() {
        String raw = firstNonEmpty(
                PropStore.FF_RANK_AUDIO, LiveProps.FF_RANK_AUDIO, LiveProps.FF_LEGACY_RANK_AUDIO);
        return PropStore.parseUnsignedInt(raw, effectiveRank());
    }

    public static int effectiveRankVideo() {
        String raw = firstNonEmpty(
                PropStore.FF_RANK_VIDEO, LiveProps.FF_RANK_VIDEO, LiveProps.FF_LEGACY_RANK_VIDEO);
        return PropStore.parseUnsignedInt(raw, effectiveRank());
    }

    // ---- c2.android RGB output helpers (CCodec.cpp precedence) ----

    /**
     * Normalises a {@code media.c2.*_rgb_format} value to its canonical entry
     * spelling, or {@code null} when unset/unrecognised.
     */
    public static String normalizeC2RgbFormat(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return null;
        }
        String v = raw.trim();
        if ("RGBA_8888".equalsIgnoreCase(v)) {
            return "RGBA_8888";
        }
        if ("RGBX_8888".equalsIgnoreCase(v)) {
            return "RGBX_8888";
        }
        if ("BGRA_8888".equalsIgnoreCase(v)) {
            return "BGRA_8888";
        }
        if ("RGB_565".equalsIgnoreCase(v)) {
            return "RGB_565";
        }
        if ("YUV_420".equalsIgnoreCase(v) || "none".equalsIgnoreCase(v)
                || "false".equalsIgnoreCase(v) || "0".equals(v)) {
            return LiveProps.DEFAULT_C2_RGB_FORMAT;
        }
        return null;
    }

    /** Whether {@code format} selects one of the active RGB output formats. */
    public static boolean isC2RgbPixelFormat(String format) {
        String normalized = normalizeC2RgbFormat(format);
        return normalized != null && !LiveProps.DEFAULT_C2_RGB_FORMAT.equals(normalized);
    }

    /**
     * Resolves the effective {@code c2.android} output pixel format following
     * {@code CCodec::configure()} precedence:
     * {@code force_rgb_format > force_rgba8888 > prefer_rgb_format > prefer_rgba8888}.
     */
    public static String effectiveC2RgbFormat() {
        String forceRaw = firstNonEmpty(
                PropStore.C2_FORCE_RGB, LiveProps.C2_FORCE_RGB_FORMAT, null);
        if (!TextUtils.isEmpty(forceRaw)) {
            String normalized = normalizeC2RgbFormat(forceRaw);
            if (isC2RgbPixelFormat(normalized)) {
                return normalized;
            }
        } else if (PropStore.getBoolean(LiveProps.C2_LEGACY_FORCE_RGBA, false)) {
            return "RGBA_8888";
        }

        String preferRaw = firstNonEmpty(
                PropStore.C2_PREFER_RGB, LiveProps.C2_PREFER_RGB_FORMAT, null);
        if (!TextUtils.isEmpty(preferRaw)) {
            String normalized = normalizeC2RgbFormat(preferRaw);
            return normalized != null ? normalized : LiveProps.DEFAULT_C2_RGB_FORMAT;
        }
        if (PropStore.getBoolean(LiveProps.C2_LEGACY_PREFER_RGBA, false)) {
            return "RGBA_8888";
        }

        return LiveProps.DEFAULT_C2_RGB_FORMAT;
    }

    /**
     * Whether {@code c2.android} is currently forcing its RGB output format
     * over explicit client {@code KEY_COLOR_FORMAT} requests.
     */
    public static boolean effectiveC2ForceRgb() {
        String forceRaw = firstNonEmpty(
                PropStore.C2_FORCE_RGB, LiveProps.C2_FORCE_RGB_FORMAT, null);
        if (!TextUtils.isEmpty(forceRaw)) {
            return isC2RgbPixelFormat(forceRaw);
        }
        return PropStore.getBoolean(LiveProps.C2_LEGACY_FORCE_RGBA, false);
    }

    /**
     * Persists and immediately publishes the unified {@code c2.android} RGB
     * output format and force-override mode.
     */
    public static void setC2RgbConfig(String format, boolean force) {
        String normalized = normalizeC2RgbFormat(format);
        if (!isC2RgbPixelFormat(normalized)) {
            // Write "YUV_420" explicitly so it overrides init.sh's per-GPU
            // media.c2.prefer_rgb_format and any legacy prefer_rgba8888 flag.
            PropStore.set(PropStore.C2_PREFER_RGB, LiveProps.DEFAULT_C2_RGB_FORMAT);
            PropStore.set(PropStore.C2_FORCE_RGB, "");
            PropStore.setLive(LiveProps.C2_PREFER_RGB_FORMAT, LiveProps.DEFAULT_C2_RGB_FORMAT);
            PropStore.setLive(LiveProps.C2_FORCE_RGB_FORMAT, "");
        } else if (force) {
            PropStore.set(PropStore.C2_FORCE_RGB, normalized);
            PropStore.set(PropStore.C2_PREFER_RGB, "");
            PropStore.setLive(LiveProps.C2_FORCE_RGB_FORMAT, normalized);
            PropStore.setLive(LiveProps.C2_PREFER_RGB_FORMAT, "");
        } else {
            PropStore.set(PropStore.C2_PREFER_RGB, normalized);
            PropStore.set(PropStore.C2_FORCE_RGB, "");
            PropStore.setLive(LiveProps.C2_PREFER_RGB_FORMAT, normalized);
            PropStore.setLive(LiveProps.C2_FORCE_RGB_FORMAT, "");
        }
    }

    /** Clears all stored and live {@code c2.android} RGB output overrides. */
    public static void resetC2Android() {
        for (String key : PropStore.C2_ANDROID_KEYS) {
            PropStore.set(key, "");
        }
        LiveProps.clearC2Android();
    }

    private static String firstNonEmpty(String storedKey, String liveKey, String legacyKey) {
        String value = PropStore.getLive(storedKey);
        if (!TextUtils.isEmpty(value)) {
            return value;
        }
        value = PropStore.getLive(liveKey);
        if (!TextUtils.isEmpty(value)) {
            return value;
        }
        if (legacyKey != null) {
            value = PropStore.getLive(legacyKey);
            if (!TextUtils.isEmpty(value)) {
                return value;
            }
        }
        return null;
    }

    /**
     * Restarts {@code mediaserver} ({@code service media} in
     * {@code frameworks/av/media/mediaserver/mediaserver.rc}) so it rebuilds
     * {@code MediaCodecList} with the updated c2.ffmpeg ranks.
     *
     * @return true if the {@code ctl.restart} property write succeeded.
     */
    public static boolean restartCodecService() {
        return restartService("media");
    }

    /** Restarts an init service through {@code ctl.restart}. */
    public static boolean restartService(String service) {
        return PropStore.setLive("ctl.restart", service);
    }

    /** Whether a live property requires restarting {@code mediaserver}. */
    public static boolean needsRestart(String property) {
        for (String key : LiveProps.NEEDS_MEDIA_RESTART) {
            if (key.equals(property)) {
                return true;
            }
        }
        return false;
    }
}
