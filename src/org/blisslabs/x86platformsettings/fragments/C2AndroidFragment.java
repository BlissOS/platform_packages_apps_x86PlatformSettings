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
import org.blisslabs.x86platformsettings.helpers.MediaConfig;

/**
 * RGB output format tuning for Android's {@code c2.android.*} software video
 * decoders.
 *
 * <p>Controls {@code media.c2.prefer_rgb_format} and
 * {@code media.c2.force_rgb_format} read by {@code CCodec::configure()} and
 * {@code Codec2InfoBuilder} in {@code frameworks/av/media/codec2/sfplugin/}.
 */
public class C2AndroidFragment extends PreferenceFragmentCompat {

    private ListPreference mRgbFormat;
    private SwitchPreference mForceRgb;
    private Preference mRestart;
    private Preference mReset;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.x86platform_c2_android, rootKey);

        mRgbFormat = findPreference("c2_rgb_format");
        mForceRgb = findPreference("c2_force_rgb");
        mRestart = findPreference("c2_restart_service");
        mReset = findPreference("c2_reset");

        restoreState();

        mRgbFormat.setOnPreferenceChangeListener((pref, value) -> {
            String format = (String) value;
            boolean force = MediaConfig.isC2RgbPixelFormat(format) && mForceRgb.isChecked();
            MediaConfig.setC2RgbConfig(format, force);
            updateForceSwitchUi(format, force);
            return true;
        });

        mForceRgb.setOnPreferenceChangeListener((pref, value) -> {
            boolean force = Boolean.TRUE.equals(value);
            String format = mRgbFormat.getValue();
            if (!MediaConfig.isC2RgbPixelFormat(format)) {
                return false;
            }
            MediaConfig.setC2RgbConfig(format, force);
            return true;
        });

        mRestart.setOnPreferenceClickListener(pref -> {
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

    /** Reads effective c2.android choices back into the widgets without persisting them. */
    private void restoreState() {
        String format = MediaConfig.effectiveC2RgbFormat();
        boolean force = MediaConfig.isC2RgbPixelFormat(format)
                && MediaConfig.effectiveC2ForceRgb();

        if (mRgbFormat.findIndexOfValue(format) >= 0) {
            mRgbFormat.setValue(format);
        }
        updateForceSwitchUi(format, force);
    }

    private void updateForceSwitchUi(String format, boolean force) {
        boolean isRgb = MediaConfig.isC2RgbPixelFormat(format);
        mForceRgb.setEnabled(isRgb);
        mForceRgb.setChecked(isRgb && force);
        mForceRgb.setSummary(isRgb
                ? R.string.c2_android_force_rgb_summary
                : R.string.c2_android_force_rgb_disabled_summary);
    }

    private void confirmReset() {
        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle(R.string.c2_android_reset_title)
                .setMessage(R.string.c2_android_reset_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.action_reset, (dialog, which) -> {
                    MediaConfig.resetC2Android();
                    restoreState();
                    Toast.makeText(requireContext(), R.string.c2_android_reset_done,
                            Toast.LENGTH_SHORT).show();
                })
                .show();
    }
}
