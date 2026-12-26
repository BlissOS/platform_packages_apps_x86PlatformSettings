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

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreference;

import org.blisslabs.x86platformsettings.IptsCalibrationActivity;
import org.blisslabs.x86platformsettings.R;
import org.blisslabs.x86platformsettings.helpers.IptsManager;

import java.util.List;

/**
 * Surface IPTS/ITHC touchscreen management screen.
 *
 * <p>Live hardware status, service control, driver options, and calibration
 * duration live here; tapping "Calibrate touchscreen" launches the dedicated
 * full-screen {@link IptsCalibrationActivity}.
 */
public class IptsTouchscreenFragment extends PreferenceFragmentCompat {

    private static final long SERVICE_TOGGLE_GRACE_MS = 1500L;
    private static final long STATUS_POLL_INTERVAL_MS = 1000L;
    private static final long CLEAR_POLL_INTERVAL_MS = 200L;
    private static final long CLEAR_TIMEOUT_MS = 4500L;

    private SwitchPreference mEnabled;
    private Preference mStatus;
    private Preference mDriver;
    private Preference mDevice;
    private Preference mRestart;
    private SwitchPreference mReloadOnResume;
    private Preference mCalibStatus;
    private ListPreference mCalibDuration;
    private Preference mCalibrate;
    private Preference mCalibClear;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private long mLastServiceToggleTime = 0L;
    private long mLastReloadToggleTime = 0L;

    private boolean mClearingCalibration = false;
    private long mClearStartMs = 0L;
    private long mCalibSeqBeforeClear = 0L;
    private AlertDialog mClearDialog;

    private final Runnable mStatusPoller = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            mHandler.postDelayed(this, STATUS_POLL_INTERVAL_MS);
        }
    };

    private final Runnable mClearPoller = this::stepClearCalibration;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.x86platform_ipts, rootKey);

        mEnabled = findPreference("ipts_enabled");
        mStatus = findPreference("ipts_status");
        mDriver = findPreference("ipts_driver");
        mDevice = findPreference("ipts_device");
        mRestart = findPreference("ipts_restart");
        mReloadOnResume = findPreference("ipts_reload_resume");
        mCalibStatus = findPreference("ipts_calib_status");
        mCalibDuration = findPreference("ipts_calib_duration");
        mCalibrate = findPreference("ipts_calibrate");
        mCalibClear = findPreference("ipts_calib_clear");

        mEnabled.setOnPreferenceChangeListener((pref, value) -> {
            if (mClearingCalibration) {
                return false;
            }
            boolean enable = Boolean.TRUE.equals(value);
            mLastServiceToggleTime = SystemClock.elapsedRealtime();
            boolean ok = enable ? IptsManager.startRunner() : IptsManager.stopRunner();
            if (!ok) {
                Toast.makeText(requireContext(), R.string.ipts_service_action_failed,
                        Toast.LENGTH_SHORT).show();
                return false;
            }
            return true;
        });

        mRestart.setOnPreferenceClickListener(pref -> {
            if (mClearingCalibration) {
                return true;
            }
            mLastServiceToggleTime = SystemClock.elapsedRealtime();
            if (IptsManager.restartRunner()) {
                Toast.makeText(requireContext(), R.string.ipts_restart_done,
                        Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(requireContext(), R.string.ipts_service_action_failed,
                        Toast.LENGTH_SHORT).show();
            }
            return true;
        });

        mReloadOnResume.setOnPreferenceChangeListener((pref, value) -> {
            boolean enabled = Boolean.TRUE.equals(value);
            mLastReloadToggleTime = SystemClock.elapsedRealtime();
            if (!IptsManager.setReloadOnResume(enabled)) {
                Toast.makeText(requireContext(), R.string.ipts_service_action_failed,
                        Toast.LENGTH_SHORT).show();
                return false;
            }
            return true;
        });

        mCalibDuration.setOnPreferenceChangeListener((pref, value) -> {
            try {
                int seconds = Integer.parseInt(String.valueOf(value));
                if (!IptsManager.setCalibrationDuration(seconds)) {
                    Toast.makeText(requireContext(), R.string.ipts_service_action_failed,
                            Toast.LENGTH_SHORT).show();
                    return false;
                }
                return true;
            } catch (NumberFormatException e) {
                return false;
            }
        });

        mCalibrate.setOnPreferenceClickListener(pref -> {
            if (!mClearingCalibration) {
                launchCalibrationScreen();
            }
            return true;
        });

        mCalibClear.setOnPreferenceClickListener(pref -> {
            if (!mClearingCalibration) {
                confirmClearCalibration();
            }
            return true;
        });

        refreshStatus();
    }

    @Override
    public void onResume() {
        super.onResume();
        mHandler.post(mStatusPoller);
    }

    @Override
    public void onPause() {
        mHandler.removeCallbacks(mStatusPoller);
        super.onPause();
    }

    @Override
    public void onDestroy() {
        mHandler.removeCallbacks(mStatusPoller);
        mHandler.removeCallbacks(mClearPoller);
        dismissClearDialog();
        super.onDestroy();
    }

    private void refreshStatus() {
        Context ctx = getContext();
        if (!isAdded() || ctx == null) {
            return;
        }

        String status = IptsManager.getRunnerStatus();
        boolean running = IptsManager.STATUS_RUNNING.equals(status);
        int activeCount = IptsManager.getActiveCount();

        if (running) {
            if (activeCount > 0) {
                mStatus.setSummary(ctx.getResources().getQuantityString(
                        R.plurals.ipts_status_running_devices, activeCount, activeCount));
            } else {
                mStatus.setSummary(R.string.ipts_status_running_waiting);
            }
        } else if (IptsManager.STATUS_RESTARTING.equals(status)) {
            mStatus.setSummary(R.string.daemon_status_restarting);
        } else {
            mStatus.setSummary(R.string.daemon_status_stopped);
        }

        long elapsed = SystemClock.elapsedRealtime() - mLastServiceToggleTime;
        if (!mClearingCalibration
                && (mLastServiceToggleTime == 0L || elapsed > SERVICE_TOGGLE_GRACE_MS)
                && mEnabled.isChecked() != running) {
            mEnabled.setChecked(running);
        }

        mDriver.setSummary(formatDriverSummary(IptsManager.getDriver()));

        List<IptsManager.DeviceEntry> devices = IptsManager.getDevices();
        if (devices.isEmpty()) {
            mDevice.setSummary(R.string.ipts_device_none);
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < devices.size(); i++) {
                if (i > 0) {
                    sb.append('\n');
                }
                sb.append(devices.get(i).formatDisplay());
            }
            mDevice.setSummary(sb.toString());
        }

        long reloadElapsed = SystemClock.elapsedRealtime() - mLastReloadToggleTime;
        if (mLastReloadToggleTime == 0L || reloadElapsed > SERVICE_TOGGLE_GRACE_MS) {
            boolean reloadOnResume = IptsManager.isReloadOnResume();
            if (mReloadOnResume.isChecked() != reloadOnResume) {
                mReloadOnResume.setChecked(reloadOnResume);
            }
        }

        String durationVal = Integer.toString(IptsManager.getCalibrationDuration());
        if (!TextUtils.equals(mCalibDuration.getValue(), durationVal)) {
            mCalibDuration.setValue(durationVal);
        }

        String installed = IptsManager.getInstalledCalibration();
        String summary = IptsManager.getInstalledCalibrationSummary();
        if (TextUtils.isEmpty(installed)) {
            mCalibStatus.setSummary(R.string.ipts_calib_status_preset);
            mCalibClear.setEnabled(false);
        } else if (!TextUtils.isEmpty(summary)) {
            mCalibStatus.setSummary(installed + "\n" + summary);
            mCalibClear.setEnabled(!mClearingCalibration);
        } else {
            mCalibStatus.setSummary(installed);
            mCalibClear.setEnabled(!mClearingCalibration);
        }

        boolean canCalibrate = !mClearingCalibration
                && !TextUtils.isEmpty(IptsManager.getPrimaryDevice());
        mCalibrate.setEnabled(canCalibrate);
        if (TextUtils.isEmpty(IptsManager.getPrimaryDevice())) {
            mCalibrate.setSummary(R.string.ipts_calibrate_no_device);
        } else {
            mCalibrate.setSummary(R.string.ipts_calibrate_summary);
        }
    }

    private String formatDriverSummary(String driver) {
        if ("ipts,ithc".equalsIgnoreCase(driver)) {
            return getString(R.string.ipts_driver_both);
        }
        if ("ipts".equalsIgnoreCase(driver)) {
            return getString(R.string.ipts_driver_ipts);
        }
        if ("ithc".equalsIgnoreCase(driver)) {
            return getString(R.string.ipts_driver_ithc);
        }
        return getString(R.string.ipts_driver_none);
    }

    private void launchCalibrationScreen() {
        int duration = IptsManager.getCalibrationDuration();
        IptsManager.setCalibrationDuration(duration);

        Intent intent = new Intent(requireContext(), IptsCalibrationActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra(IptsCalibrationActivity.EXTRA_DURATION_SECONDS, duration);
        startActivity(intent);
    }

    private void confirmClearCalibration() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ipts_calib_clear_title)
                .setMessage(R.string.ipts_calib_clear_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.action_reset, (dialog, which) -> startClearCalibration())
                .show();
    }

    private void startClearCalibration() {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        mClearingCalibration = true;
        mClearStartMs = SystemClock.elapsedRealtime();
        mCalibSeqBeforeClear = IptsManager.getCalibSeq();

        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle(R.string.ipts_calibration_title)
                .setMessage(R.string.ipts_calib_clearing)
                .setCancelable(false)
                .create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        mClearDialog = dialog;

        if (!IptsManager.startClearCalibration()) {
            mClearingCalibration = false;
            dismissClearDialog();
            Toast.makeText(ctx, R.string.ipts_calib_apply_failed, Toast.LENGTH_LONG).show();
            return;
        }
        mHandler.postDelayed(mClearPoller, CLEAR_POLL_INTERVAL_MS);
    }

    private void stepClearCalibration() {
        Context ctx = getContext();
        if (!isAdded() || ctx == null) {
            return;
        }
        long elapsed = SystemClock.elapsedRealtime() - mClearStartMs;
        boolean seqUpdated = IptsManager.getCalibSeq() > mCalibSeqBeforeClear;
        boolean finished = (seqUpdated && !IptsManager.isServiceRunning(IptsManager.SERVICE_CLEAR))
                || elapsed >= CLEAR_TIMEOUT_MS;
        if (finished) {
            mClearingCalibration = false;
            dismissClearDialog();
            if (!seqUpdated) {
                Toast.makeText(ctx, R.string.ipts_calib_apply_failed, Toast.LENGTH_LONG).show();
            } else {
                mLastServiceToggleTime = SystemClock.elapsedRealtime();
                IptsManager.restartRunner();
                Toast.makeText(ctx, R.string.ipts_calib_cleared, Toast.LENGTH_SHORT).show();
            }
            refreshStatus();
            return;
        }
        mHandler.postDelayed(mClearPoller, CLEAR_POLL_INTERVAL_MS);
    }

    private void dismissClearDialog() {
        if (mClearDialog != null) {
            if (mClearDialog.isShowing()) {
                mClearDialog.dismiss();
            }
            mClearDialog = null;
        }
    }
}
