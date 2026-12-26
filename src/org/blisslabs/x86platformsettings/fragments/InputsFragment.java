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

import android.content.ActivityNotFoundException;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreference;

import org.blisslabs.x86platformsettings.R;
import org.blisslabs.x86platformsettings.helpers.InputSettings;
import org.blisslabs.x86platformsettings.helpers.IptsManager;

/**
 * Input controls: Inputctl launcher, conditional Surface IPTS/ITHC touchscreen
 * management, and the mouse click emulation toggle that Blissify also exposes.
 */
public class InputsFragment extends PreferenceFragmentCompat {

    private Preference mInputctl;
    private PreferenceCategory mTouchscreenCategory;
    private Preference mIptsTouchscreen;
    private SwitchPreference mForceClickAsTouch;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.x86platform_inputs, rootKey);

        mInputctl = findPreference("open_inputctl");
        mTouchscreenCategory = findPreference("inputs_touchscreen_category");
        mIptsTouchscreen = findPreference("menu_ipts_touchscreen");
        mForceClickAsTouch = findPreference("force_mouse_as_touch");

        mForceClickAsTouch.setOnPreferenceChangeListener((pref, value) -> {
            // InputManagerService watches this key, so the write is the whole apply.
            InputSettings.setForceMouseAsTouch(requireContext(), (Boolean) value);
            return true;
        });

        refreshState();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshState();
    }

    private void refreshState() {
        if (InputSettings.isInputctlInstalled(requireContext())) {
            mInputctl.setEnabled(true);
            mInputctl.setSummary(R.string.inputs_open_inputctl_summary);
            mInputctl.setOnPreferenceClickListener(pref -> {
                launchInputctl();
                return true;
            });
        } else {
            mInputctl.setEnabled(false);
            mInputctl.setSummary(R.string.inputctl_not_installed);
            mInputctl.setOnPreferenceClickListener(null);
        }

        refreshIptsEntry();

        mForceClickAsTouch.setChecked(InputSettings.isForceMouseAsTouch(requireContext()));
    }

    private void refreshIptsEntry() {
        if (mTouchscreenCategory == null || mIptsTouchscreen == null) {
            return;
        }
        if (!IptsManager.isServiceInstalled()) {
            mTouchscreenCategory.setVisible(false);
            return;
        }

        mTouchscreenCategory.setVisible(true);
        if (!IptsManager.hasHardware()) {
            mIptsTouchscreen.setEnabled(false);
            mIptsTouchscreen.setSummary(R.string.inputs_ipts_no_hardware);
            return;
        }

        mIptsTouchscreen.setEnabled(true);
        String driver = IptsManager.getDriver();
        String device = IptsManager.getPrimaryDevice();
        if (!TextUtils.isEmpty(driver) && !"none".equalsIgnoreCase(driver)
                && !TextUtils.isEmpty(device)) {
            mIptsTouchscreen.setSummary(getString(R.string.inputs_ipts_summary_detected,
                    driver, device));
        } else {
            mIptsTouchscreen.setSummary(R.string.menu_ipts_summary);
        }
    }

    private void launchInputctl() {
        try {
            requireActivity().startActivity(InputSettings.inputctlIntent());
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(requireContext(), R.string.inputctl_not_installed,
                    Toast.LENGTH_SHORT).show();
        }
    }
}
