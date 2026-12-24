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

/**
 * The single place where live property names, their legacy boot/init.sh
 * fallbacks, and compiled-in defaults are recorded.
 *
 * <p>Mesa options are named by their environment-variable spelling because
 * {@link MesaOptions} translates them to {@code vendor.mesa.*} itself. The
 * c2.ffmpeg knobs are named by their exact property because
 * {@code external/stagefright-plugins} reads them verbatim.
 */
public final class LiveProps {

    // ---------------------------------------------------------------- Mesa --

    /**
     * The GalliumHUD config string, read by {@code hud_create()} in
     * {@code external/mesa/src/gallium/auxiliary/hud/hud_context.c}.
     */
    public static final String OPT_HUD = "GALLIUM_HUD";

    /**
     * Comma-separated Android package/process filter read by
     * {@code hud_matches_target_app()} in {@code hud_context.c}. When unset or
     * empty, GalliumHUD applies to every OpenGL ES process (global mode).
     */
    public static final String OPT_HUD_APP = "GALLIUM_HUD_APP";

    /** Seconds between HUD graph updates. Mesa parses this with {@code atof()}. */
    public static final String OPT_HUD_PERIOD = "GALLIUM_HUD_PERIOD";
    public static final float DEFAULT_PERIOD = 0.5f;

    /** Whether the HUD draws at all. */
    public static final String OPT_HUD_VISIBLE = "GALLIUM_HUD_VISIBLE";
    public static final boolean DEFAULT_VISIBLE = true;

    /** Background opacity as a percentage (0-100). Mesa divides by 100. */
    public static final String OPT_HUD_OPACITY = "GALLIUM_HUD_OPACITY";
    public static final int DEFAULT_OPACITY = 66;

    /** Integer scale factor, for high density displays. */
    public static final String OPT_HUD_SCALE = "GALLIUM_HUD_SCALE";
    public static final int DEFAULT_SCALE = 1;

    /**
     * Rotation in degrees. Mesa forces this back to 0 unless it is a multiple
     * of 90, so the UI only offers 0, 90, 180, and 270.
     */
    public static final String OPT_HUD_ROTATION = "GALLIUM_HUD_ROTATION";
    public static final int DEFAULT_ROTATION = 0;

    /** Every Mesa option this app drives, for the reset path. */
    public static final String[] MESA_OPTIONS = {
            OPT_HUD, OPT_HUD_APP, OPT_HUD_PERIOD, OPT_HUD_VISIBLE,
            OPT_HUD_OPACITY, OPT_HUD_SCALE, OPT_HUD_ROTATION,
    };

    // ------------------------------------------------------------- c2.ffmpeg --

    /**
     * Deinterlacing policy: {@code auto}, {@code software}, or {@code none}.
     * Read in {@code getDeinterlaceMode()} in
     * {@code external/stagefright-plugins/codec2/C2FFMPEGVideoDecodeComponent.cpp}.
     */
    public static final String FF_DEINTERLACE = "vendor.ffmpeg-codec2.deinterlace";
    public static final String FF_LEGACY_DEINTERLACE = "debug.ffmpeg-codec2.deinterlace";
    public static final String DEFAULT_DEINTERLACE = "auto";

    /**
     * Mode argument for the FFmpeg {@code deinterlace_vaapi} filter:
     * {@code default}, {@code bob}, {@code weave}, {@code motion_adaptive}, or
     * {@code motion_compensated}. Read in {@code deinterlaceFrame()} in
     * {@code C2FFMPEGVideoDecodeComponent.cpp}.
     */
    public static final String FF_VAAPI_DEINTERLACE = "vendor.ffmpeg-codec2.deinterlace.vaapi";
    public static final String FF_LEGACY_VAAPI_DEINTERLACE = "debug.ffmpeg-codec2.deinterlace.vaapi";
    public static final String DEFAULT_VAAPI_DEINTERLACE = "default";

    /**
     * Decoder thread count; 0 lets FFmpeg pick based on
     * {@code std::thread::hardware_concurrency()}. Read in
     * {@code C2FFMPEGVideoDecodeComponent.cpp} and
     * {@code C2FFMPEGVideoDecodeInterface.cpp}.
     */
    public static final String FF_THREADS = "vendor.ffmpeg-codec2.threads";
    public static final String FF_LEGACY_THREADS = "debug.ffmpeg-codec2.threads";
    public static final int DEFAULT_THREADS = 0;

    /**
     * Relaxes decoder error checking ({@code AV_CODEC_FLAG2_FAST}). Read in
     * {@code openDecoder()} in {@code C2FFMPEGVideoDecodeComponent.cpp}.
     */
    public static final String FF_FAST = "vendor.ffmpeg-codec2.fast";
    public static final String FF_LEGACY_FAST = "debug.ffmpeg-codec2.fast";
    public static final boolean DEFAULT_FAST = false;

    /**
     * Hands decoded VA-API surfaces to the framework as DRM-PRIME gralloc
     * buffers instead of downloading them to linear memory. Compiled-in default
     * is {@code true} in {@code initDecoder()} in
     * {@code C2FFMPEGVideoDecodeComponent.cpp}; {@code device/generic/common/init.sh}
     * may override it via {@link #FF_LEGACY_DRM_PRIME}.
     */
    public static final String FF_DRM_PRIME = "vendor.ffmpeg-codec2.hwaccel.drm";
    public static final String FF_LEGACY_DRM_PRIME = "debug.ffmpeg-codec2.hwaccel.drm";
    public static final boolean DEFAULT_DRM_PRIME = true;

    /**
     * Codec2 component rank, read in {@code StoreImpl::listComponents()} in
     * {@code external/stagefright-plugins/codec2/service.cpp}.
     */
    public static final String FF_RANK = "vendor.ffmpeg-codec2.rank";
    public static final String FF_LEGACY_RANK = "debug.ffmpeg-codec2.rank";
    public static final String FF_RANK_AUDIO = "vendor.ffmpeg-codec2.rank.audio";
    public static final String FF_LEGACY_RANK_AUDIO = "debug.ffmpeg-codec2.rank.audio";
    public static final String FF_RANK_VIDEO = "vendor.ffmpeg-codec2.rank.video";
    public static final String FF_LEGACY_RANK_VIDEO = "debug.ffmpeg-codec2.rank.video";

    /**
     * Compiled-in default rank in {@code codec2/service.cpp}. Lower rank wins
     * selection (stock {@code c2.android.*} uses 1, legacy OMX uses 8 audio /
     * 512 video).
     */
    public static final int DEFAULT_RANK = 0x0;

    /**
     * Sentinel rank that removes the c2.ffmpeg store from selection entirely,
     * matching {@code RANK_DISABLED} in {@code codec2/service.cpp}.
     */
    public static final int RANK_DISABLED = 0xFFFFFFFF;

    /**
     * FFmpeg AV_LOG level, read in {@code initFFmpeg()} in
     * {@code external/stagefright-plugins/utils/ffmpeg_utils.cpp} on every
     * component initialisation (applies on the next stream).
     */
    public static final String FF_LOGLEVEL = "vendor.ffmpeg.loglevel";
    public static final String FF_LEGACY_LOGLEVEL = "debug.ffmpeg.loglevel";
    public static final String DEFAULT_LOGLEVEL = "info";

    /**
     * Master hardware acceleration switch, read in {@code ffmpeg_hwaccel_init()}
     * in {@code external/stagefright-plugins/utils/ffmpeg_hwaccel.c}.
     */
    public static final String FF_HWACCEL = "media.sf.hwaccel";
    public static final boolean DEFAULT_HWACCEL = false;

    /**
     * Output pixel format override, read in {@code getPixelFormatOverride()} in
     * {@code external/stagefright-plugins/codec2/C2FFMPEGVideoUtils.cpp}.
     * Falls back to {@link #FF_LEGACY_PIXEL_FORMAT} (set per GPU by
     * {@code device/generic/common/init.sh}) and then {@link #DEFAULT_PIXEL_FORMAT}.
     */
    public static final String FF_PIXEL_FORMAT = "vendor.ffmpeg-codec2.pixel_format";
    public static final String FF_LEGACY_PIXEL_FORMAT = "persist.ffmpeg-codec2.pixel_format";
    public static final String DEFAULT_PIXEL_FORMAT = "YUV_420";

    /** Every non-Mesa live c2.ffmpeg property this app drives, for the reset path. */
    public static final String[] MEDIA_PROPERTIES = {
            FF_DEINTERLACE, FF_VAAPI_DEINTERLACE, FF_THREADS, FF_FAST,
            FF_DRM_PRIME, FF_RANK, FF_RANK_AUDIO, FF_RANK_VIDEO, FF_LOGLEVEL,
            FF_HWACCEL, FF_PIXEL_FORMAT,
    };

    // ------------------------------------------------------------ c2.android --

    /**
     * Preferred RGB output format for non-tunneled {@code c2.android.*} video
     * decoders when an app does not request an explicit color format. Read by
     * {@code CCodec::configure()} and {@code Codec2InfoBuilder} in
     * {@code frameworks/av/media/codec2/sfplugin/}.
     */
    public static final String C2_PREFER_RGB_FORMAT = "media.c2.prefer_rgb_format";
    public static final String C2_LEGACY_PREFER_RGBA = "media.c2.prefer_rgba8888";

    /**
     * Forced RGB output format for non-tunneled {@code c2.android.*} video
     * decoders, overriding explicit client {@code KEY_COLOR_FORMAT} requests.
     * Takes precedence over {@link #C2_PREFER_RGB_FORMAT}.
     */
    public static final String C2_FORCE_RGB_FORMAT = "media.c2.force_rgb_format";
    public static final String C2_LEGACY_FORCE_RGBA = "media.c2.force_rgba8888";

    /** Default non-RGB value when no RGB output override is active. */
    public static final String DEFAULT_C2_RGB_FORMAT = "YUV_420";

    /** Every live c2.android property this app drives, for the reset path. */
    public static final String[] C2_ANDROID_PROPERTIES = {
            C2_PREFER_RGB_FORMAT, C2_FORCE_RGB_FORMAT,
    };

    /**
     * Properties whose change only takes effect after {@code mediaserver}
     * ({@code service media}) restarts and rebuilds {@code MediaCodecList}.
     */
    public static final String[] NEEDS_MEDIA_RESTART = {
            FF_RANK, FF_RANK_AUDIO, FF_RANK_VIDEO,
    };

    private LiveProps() {
    }

    /**
     * Clears every live c2.ffmpeg override written by this app so consumers
     * fall back to any {@code init.sh} baseline and then their compiled-in
     * defaults. Both {@code android::base::GetProperty()} and libcutils
     * {@code property_get()} treat an empty property the same as an unset one.
     */
    public static void clearAll() {
        for (String key : MEDIA_PROPERTIES) {
            PropStore.setLive(key, "");
        }
    }

    /** Clears every live c2.android RGB override written by this app. */
    public static void clearC2Android() {
        for (String key : C2_ANDROID_PROPERTIES) {
            PropStore.setLive(key, "");
        }
    }
}
