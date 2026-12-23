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

package org.blisslabs.x86platformsettings.fragments;

import android.os.Bundle;
import android.widget.Toast;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreference;

import org.blisslabs.x86platformsettings.R;
import org.blisslabs.x86platformsettings.helpers.LiveProps;
import org.blisslabs.x86platformsettings.helpers.MediaConfig;
import org.blisslabs.x86platformsettings.helpers.PropStore;

/**
 * Decoder tuning for the {@code c2.ffmpeg} component store.
 *
 * <p>Each control maps to a property read by {@code external/stagefright-plugins}.
 * Most options apply on the next stream; component ranks are cached by
 * {@code mediaserver} and take effect after restarting it.
 */
public class C2FfmpegFragment extends PreferenceFragmentCompat {

    private SwitchPreference mHwaccel;
    private SwitchPreference mDrmPrime;
    private SwitchPreference mFast;
    private ListPreference mThreads;
    private ListPreference mDeinterlace;
    private ListPreference mVaapiDeinterlace;
    private ListPreference mPixelFormat;
    private ListPreference mLoglevel;
    private ListPreference mRank;
    private ListPreference mRankAudio;
    private ListPreference mRankVideo;
    private Preference mRestart;
    private Preference mReset;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.x86platform_c2_ffmpeg, rootKey);

        mHwaccel = findPreference("ff_hwaccel");
        mDrmPrime = findPreference("ff_drm_prime");
        mFast = findPreference("ff_fast");
        mThreads = findPreference("ff_threads");
        mDeinterlace = findPreference("ff_deinterlace");
        mVaapiDeinterlace = findPreference("ff_vaapi_deinterlace");
        mPixelFormat = findPreference("ff_pixel_format");
        mLoglevel = findPreference("ff_loglevel");
        mRank = findPreference("ff_rank");
        mRankAudio = findPreference("ff_rank_audio");
        mRankVideo = findPreference("ff_rank_video");
        mRestart = findPreference("ff_restart_service");
        mReset = findPreference("ff_reset");

        restoreState();

        mHwaccel.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.setBoolean(PropStore.FF_HWACCEL, (Boolean) value);
            return true;
        });
        mDrmPrime.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.setBoolean(PropStore.FF_DRM_PRIME, (Boolean) value);
            return true;
        });
        mFast.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.setBoolean(PropStore.FF_FAST, (Boolean) value);
            return true;
        });
        mThreads.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.setInt(PropStore.FF_THREADS, Integer.parseInt((String) value));
            return true;
        });
        mDeinterlace.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.set(PropStore.FF_DEINTERLACE, (String) value);
            return true;
        });
        mVaapiDeinterlace.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.set(PropStore.FF_VAAPI_DEINTERLACE, (String) value);
            return true;
        });
        mPixelFormat.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.set(PropStore.FF_PIXEL_FORMAT, (String) value);
            PropStore.setLive(LiveProps.FF_PIXEL_FORMAT, (String) value);
            return true;
        });
        mLoglevel.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.set(PropStore.FF_LOGLEVEL, (String) value);
            return true;
        });
        mRank.setOnPreferenceChangeListener((pref, value) -> {
            int parsed = PropStore.parseUnsignedInt((String) value, LiveProps.DEFAULT_RANK);
            PropStore.setUnsignedInt(PropStore.FF_RANK, parsed);
            // Refresh audio/video rows that inherit the shared rank.
            if (!PropStore.has(PropStore.FF_RANK_AUDIO)) {
                setValue(mRankAudio, Integer.toUnsignedString(MediaConfig.effectiveRankAudio()));
            }
            if (!PropStore.has(PropStore.FF_RANK_VIDEO)) {
                setValue(mRankVideo, Integer.toUnsignedString(MediaConfig.effectiveRankVideo()));
            }
            showRankRestartHint();
            return true;
        });
        mRankAudio.setOnPreferenceChangeListener((pref, value) -> {
            int parsed = PropStore.parseUnsignedInt((String) value, LiveProps.DEFAULT_RANK);
            PropStore.setUnsignedInt(PropStore.FF_RANK_AUDIO, parsed);
            showRankRestartHint();
            return true;
        });
        mRankVideo.setOnPreferenceChangeListener((pref, value) -> {
            int parsed = PropStore.parseUnsignedInt((String) value, LiveProps.DEFAULT_RANK);
            PropStore.setUnsignedInt(PropStore.FF_RANK_VIDEO, parsed);
            showRankRestartHint();
            return true;
        });

        mRestart.setOnPreferenceClickListener(pref -> {
            // Publish any pending choices before restarting mediaserver so the
            // new MediaCodecList reads the updated ranks immediately.
            MediaConfig.apply();
            if (MediaConfig.restartCodecService()) {
                Toast.makeText(requireContext(), R.string.media_restart_done,
                        Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(requireContext(), R.string.media_restart_failed,
                        Toast.LENGTH_LONG).show();
            }
            return true;
        });

        mReset.setOnPreferenceClickListener(pref -> {
            confirmReset();
            return true;
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        restoreState();
    }

    @Override
    public void onPause() {
        MediaConfig.apply();
        super.onPause();
    }

    private void showRankRestartHint() {
        Toast.makeText(requireContext(), R.string.media_restart_hint,
                Toast.LENGTH_LONG).show();
    }

    /** Reads effective choices back into the widgets without persisting them. */
    private void restoreState() {
        mHwaccel.setChecked(MediaConfig.effectiveHwaccel());
        mDrmPrime.setChecked(MediaConfig.effectiveDrmPrime());
        mFast.setChecked(MediaConfig.effectiveFast());

        setValue(mThreads, Integer.toString(MediaConfig.effectiveThreads()));
        setValue(mDeinterlace, MediaConfig.effectiveDeinterlace());
        setValue(mVaapiDeinterlace, MediaConfig.effectiveVaapiDeinterlace());
        setValue(mPixelFormat, MediaConfig.effectivePixelFormat());
        setValue(mLoglevel, MediaConfig.effectiveLoglevel());
        setValue(mRank, Integer.toUnsignedString(MediaConfig.effectiveRank()));
        setValue(mRankAudio, Integer.toUnsignedString(MediaConfig.effectiveRankAudio()));
        setValue(mRankVideo, Integer.toUnsignedString(MediaConfig.effectiveRankVideo()));
    }

    private void setValue(ListPreference preference, String value) {
        if (value != null && preference.findIndexOfValue(value) >= 0) {
            preference.setValue(value);
        }
    }

    private void confirmReset() {
        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle(R.string.media_reset_title)
                .setMessage(R.string.media_reset_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.action_reset, (dialog, which) -> {
                    for (String key : PropStore.MEDIA_KEYS) {
                        PropStore.set(key, "");
                    }
                    LiveProps.clearAll();
                    restoreState();
                    Toast.makeText(requireContext(), R.string.media_reset_done,
                            Toast.LENGTH_SHORT).show();
                })
                .show();
    }
}
