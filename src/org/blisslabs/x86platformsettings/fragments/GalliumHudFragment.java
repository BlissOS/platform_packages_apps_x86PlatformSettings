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
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.MultiSelectListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SeekBarPreference;
import androidx.preference.SwitchPreference;

import org.blisslabs.x86platformsettings.R;
import org.blisslabs.x86platformsettings.helpers.CpuReader;
import org.blisslabs.x86platformsettings.helpers.HudConfig;
import org.blisslabs.x86platformsettings.helpers.LiveProps;
import org.blisslabs.x86platformsettings.helpers.PropStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * GalliumHUD configuration.
 *
 * <p>The counters, layout, and pane geometry are combined into a single
 * {@code GALLIUM_HUD} option, while per-app targeting is published via
 * {@code GALLIUM_HUD_APP} and checked inside Mesa's {@code hud_create()}.
 * Changes take effect the next time a matching app creates an OpenGL ES
 * context.
 */
public class GalliumHudFragment extends PreferenceFragmentCompat {

    private static final long DAEMON_TOGGLE_GRACE_MS = 1500L;
    private static final long DAEMON_POLL_INTERVAL_MS = 1000L;

    private SwitchPreference mEnabled;
    private SwitchPreference mGlobal;
    private MultiSelectListPreference mTargetApps;
    private SwitchPreference mEnableDaemon;
    private Preference mDaemonStatus;

    private MultiSelectListPreference mMetrics;
    private ListPreference mLayout;
    private Preference mStatus;
    private ListPreference mPeriod;

    private SwitchPreference mVisible;
    private SeekBarPreference mOpacity;
    private SeekBarPreference mScale;
    private ListPreference mRotation;

    private EditTextPreference mPaneX;
    private EditTextPreference mPaneY;
    private EditTextPreference mPaneWidth;
    private EditTextPreference mPaneHeight;
    private EditTextPreference mPaneCeiling;
    private SwitchPreference mPaneDynamic;
    private Preference mPaneClear;
    private Preference mReset;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private ExecutorService mAppListExecutor;
    private boolean mAppListLoaded = false;
    private long mLastDaemonToggleTime = 0L;

    private final Runnable mDaemonStatusPoller = new Runnable() {
        @Override
        public void run() {
            updateDaemonStatus();
            mHandler.postDelayed(this, DAEMON_POLL_INTERVAL_MS);
        }
    };

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.x86platform_gallium_hud, rootKey);

        mEnabled = findPreference("hud_enabled");
        mGlobal = findPreference("hud_global");
        mTargetApps = findPreference("hud_target_apps");
        mEnableDaemon = findPreference("enable_daemon");
        mDaemonStatus = findPreference("daemon_status");

        mMetrics = findPreference("hud_metrics");
        mLayout = findPreference("hud_layout");
        mStatus = findPreference("hud_status");
        mPeriod = findPreference("hud_period");

        mVisible = findPreference("hud_visible");
        mOpacity = findPreference("hud_opacity");
        mScale = findPreference("hud_scale");
        mRotation = findPreference("hud_rotation");

        mPaneX = findPreference("hud_x");
        mPaneY = findPreference("hud_y");
        mPaneWidth = findPreference("hud_width");
        mPaneHeight = findPreference("hud_height");
        mPaneCeiling = findPreference("hud_ceiling");
        mPaneDynamic = findPreference("hud_dyn");
        mPaneClear = findPreference("hud_pane_clear");
        mReset = findPreference("hud_reset");

        bindNumericEditText(mPaneX);
        bindNumericEditText(mPaneY);
        bindNumericEditText(mPaneWidth);
        bindNumericEditText(mPaneHeight);
        bindNumericEditText(mPaneCeiling);

        restoreState();
        populateAppListAsync();

        mEnabled.setOnPreferenceChangeListener((pref, value) -> {
            boolean enabled = Boolean.TRUE.equals(value);
            PropStore.setBoolean(PropStore.HUD_ENABLED, enabled);
            applyHudAndRefreshDaemon();
            updateStatus();
            return true;
        });

        mGlobal.setOnPreferenceChangeListener((pref, value) -> {
            boolean global = Boolean.TRUE.equals(value);
            HudConfig.setGlobalMode(global);
            applyHudAndRefreshDaemon();
            updateTargetAppUi();
            updateStatus();
            return true;
        });

        mTargetApps.setOnPreferenceChangeListener((pref, value) -> {
            @SuppressWarnings("unchecked")
            Set<String> selected = (Set<String>) value;
            HudConfig.setTargetApps(requireContext(), selected);
            applyHudAndRefreshDaemon();
            updateTargetAppUi();
            updateStatus();
            return true;
        });

        mEnableDaemon.setOnPreferenceChangeListener((pref, value) -> {
            boolean enabled = Boolean.TRUE.equals(value);
            if (!enabled
                    && HudConfig.isEffectivelyActive(requireContext())
                    && HudConfig.selectedMetrics().contains(HudConfig.METRIC_CPU)) {
                Toast.makeText(requireContext(),
                        R.string.hud_daemon_disable_cpu_warning,
                        Toast.LENGTH_LONG).show();
                return false;
            }
            mLastDaemonToggleTime = SystemClock.elapsedRealtime();
            if (enabled) {
                CpuReader.start();
            } else {
                CpuReader.stop();
            }
            return true;
        });

        mMetrics.setOnPreferenceChangeListener((pref, value) -> {
            @SuppressWarnings("unchecked")
            Set<String> selected = (Set<String>) value;
            HudConfig.setSelectedMetrics(selected);
            applyHudAndRefreshDaemon();
            updateStatus();
            return true;
        });

        mLayout.setOnPreferenceChangeListener((pref, value) -> {
            HudConfig.setSelectedLayout((String) value);
            HudConfig.apply(requireContext());
            updateStatus();
            return true;
        });

        mPeriod.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.setInt(PropStore.HUD_PERIOD, Integer.parseInt((String) value));
            HudConfig.apply(requireContext());
            updateStatus();
            return true;
        });

        mVisible.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.setBoolean(PropStore.HUD_VISIBLE, Boolean.TRUE.equals(value));
            HudConfig.apply(requireContext());
            updateStatus();
            return true;
        });

        mOpacity.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.setInt(PropStore.HUD_OPACITY, (Integer) value);
            HudConfig.apply(requireContext());
            updateStatus();
            return true;
        });

        mScale.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.setInt(PropStore.HUD_SCALE, (Integer) value);
            HudConfig.apply(requireContext());
            updateStatus();
            return true;
        });

        mRotation.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.setInt(PropStore.HUD_ROTATION, Integer.parseInt((String) value));
            HudConfig.apply(requireContext());
            updateStatus();
            return true;
        });

        mPaneX.setOnPreferenceChangeListener((pref, value) ->
                storePaneValue(mPaneX, PropStore.HUD_X, HudConfig.DEFAULT_X, value));
        mPaneY.setOnPreferenceChangeListener((pref, value) ->
                storePaneValue(mPaneY, PropStore.HUD_Y, HudConfig.DEFAULT_Y, value));
        mPaneWidth.setOnPreferenceChangeListener((pref, value) ->
                storePaneValue(mPaneWidth, PropStore.HUD_WIDTH, HudConfig.DEFAULT_WIDTH, value));
        mPaneHeight.setOnPreferenceChangeListener((pref, value) ->
                storePaneValue(mPaneHeight, PropStore.HUD_HEIGHT, HudConfig.DEFAULT_HEIGHT, value));
        mPaneCeiling.setOnPreferenceChangeListener((pref, value) ->
                storePaneValue(mPaneCeiling, PropStore.HUD_CEILING, HudConfig.DEFAULT_CEILING, value));
        mPaneDynamic.setOnPreferenceChangeListener((pref, value) -> {
            PropStore.setBoolean(PropStore.HUD_DYNAMIC, Boolean.TRUE.equals(value));
            HudConfig.apply(requireContext());
            updateStatus();
            return true;
        });

        mPaneClear.setOnPreferenceClickListener(pref -> {
            clearPaneGeometry();
            return true;
        });

        mReset.setOnPreferenceClickListener(pref -> {
            confirmReset();
            return true;
        });
    }

    private void applyHudAndRefreshDaemon() {
        Context ctx = requireContext();
        boolean wasRunning = CpuReader.isRunning();
        boolean needsCpuDaemon = HudConfig.isEffectivelyActive(ctx)
                && HudConfig.selectedMetrics().contains(HudConfig.METRIC_CPU);
        HudConfig.apply(ctx);
        if (!wasRunning && needsCpuDaemon) {
            mLastDaemonToggleTime = SystemClock.elapsedRealtime();
            if (mEnableDaemon != null) {
                mEnableDaemon.setChecked(true);
            }
            Toast.makeText(ctx, R.string.hud_daemon_starting_for_cpu,
                    Toast.LENGTH_SHORT).show();
        }
    }

    private static void bindNumericEditText(EditTextPreference preference) {
        preference.setOnBindEditTextListener(editText -> {
            editText.setInputType(InputType.TYPE_CLASS_NUMBER);
            editText.setSelection(editText.getText().length());
        });
    }

    /**
     * Stores a pane geometry field, or clears it back to Mesa's default when
     * emptied.
     *
     * <p>Returns {@code false} after explicitly updating the preference text so
     * {@code EditTextPreference} does not overwrite the canonical display value
     * with raw/blank text.
     */
    private boolean storePaneValue(EditTextPreference preference, String key,
            int fallback, Object value) {
        String text = value == null ? "" : value.toString().trim();
        if (text.isEmpty()) {
            PropStore.set(key, "");
            preference.setText(Integer.toString(fallback));
            HudConfig.apply(requireContext());
            updatePaneSummaries();
            updateStatus();
            return false;
        }
        try {
            int parsed = Integer.parseInt(text);
            if (parsed < 0) {
                throw new NumberFormatException("negative");
            }
            PropStore.setInt(key, parsed);
            preference.setText(Integer.toString(parsed));
        } catch (NumberFormatException e) {
            Toast.makeText(requireContext(), R.string.hud_pane_invalid,
                    Toast.LENGTH_SHORT).show();
            return false;
        }
        HudConfig.apply(requireContext());
        updatePaneSummaries();
        updateStatus();
        return false;
    }

    /** Drops every pane modifier so Mesa picks placement and sizing again. */
    private void clearPaneGeometry() {
        for (String key : new String[]{
                PropStore.HUD_X, PropStore.HUD_Y, PropStore.HUD_WIDTH,
                PropStore.HUD_HEIGHT, PropStore.HUD_CEILING,
                PropStore.HUD_DYNAMIC}) {
            PropStore.set(key, "");
        }
        HudConfig.apply(requireContext());
        restoreState();
        updateStatus();
    }

    @Override
    public void onResume() {
        super.onResume();
        restoreState();
        updateStatus();
        mHandler.post(mDaemonStatusPoller);
    }

    @Override
    public void onPause() {
        mHandler.removeCallbacks(mDaemonStatusPoller);
        HudConfig.apply(requireContext());
        super.onPause();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        mHandler.removeCallbacks(mDaemonStatusPoller);
        if (mAppListExecutor != null) {
            mAppListExecutor.shutdownNow();
            mAppListExecutor = null;
        }
    }

    /** Reads the stored choices back into the widgets. */
    private void restoreState() {
        Context ctx = requireContext();
        mEnabled.setChecked(PropStore.getBoolean(PropStore.HUD_ENABLED, false));
        mGlobal.setChecked(HudConfig.isGlobalMode());
        mTargetApps.setValues(HudConfig.getTargetApps(ctx));

        mMetrics.setValues(HudConfig.selectedMetrics());
        mLayout.setValue(HudConfig.selectedLayout());

        mPeriod.setValue(Integer.toString(PropStore
                .getInt(PropStore.HUD_PERIOD, HudConfig.DEFAULT_PERIOD_MS)));
        if (mPeriod.getValue() == null) {
            mPeriod.setValue(Integer.toString(HudConfig.DEFAULT_PERIOD_MS));
        }

        mVisible.setChecked(PropStore
                .getBoolean(PropStore.HUD_VISIBLE, LiveProps.DEFAULT_VISIBLE));
        mOpacity.setValue(PropStore
                .getInt(PropStore.HUD_OPACITY, LiveProps.DEFAULT_OPACITY));
        mScale.setValue(PropStore
                .getInt(PropStore.HUD_SCALE, LiveProps.DEFAULT_SCALE));
        mRotation.setValue(Integer.toString(HudConfig.snapRotation(PropStore
                .getInt(PropStore.HUD_ROTATION, LiveProps.DEFAULT_ROTATION))));

        setPaneText(mPaneX, PropStore.HUD_X, HudConfig.DEFAULT_X);
        setPaneText(mPaneY, PropStore.HUD_Y, HudConfig.DEFAULT_Y);
        setPaneText(mPaneWidth, PropStore.HUD_WIDTH, HudConfig.DEFAULT_WIDTH);
        setPaneText(mPaneHeight, PropStore.HUD_HEIGHT, HudConfig.DEFAULT_HEIGHT);
        setPaneText(mPaneCeiling, PropStore.HUD_CEILING, HudConfig.DEFAULT_CEILING);
        mPaneDynamic.setChecked(PropStore.getBoolean(PropStore.HUD_DYNAMIC, false));

        updateTargetAppUi();
        updatePaneSummaries();
        updateDaemonStatus();
    }

    private void updateTargetAppUi() {
        Context ctx = getContext();
        if (ctx == null || mTargetApps == null) {
            return;
        }
        if (HudConfig.isGlobalMode()) {
            mTargetApps.setEnabled(false);
            mTargetApps.setSummary(R.string.hud_target_apps_global_summary);
            return;
        }

        mTargetApps.setEnabled(mAppListLoaded);
        Set<String> targets = HudConfig.getTargetApps(ctx);
        if (!mAppListLoaded && targets.isEmpty()) {
            mTargetApps.setSummary(R.string.hud_target_apps_loading);
        } else if (targets.isEmpty()) {
            mTargetApps.setSummary(R.string.hud_target_apps_not_set);
        } else {
            int count = targets.size();
            mTargetApps.setSummary(ctx.getResources().getQuantityString(
                    R.plurals.hud_apps_selected, count, count));
        }
    }

    private void populateAppListAsync() {
        Context ctx = getContext();
        if (ctx == null || mTargetApps == null) {
            return;
        }
        mAppListLoaded = false;
        updateTargetAppUi();

        final Context appContext = ctx.getApplicationContext();
        mAppListExecutor = Executors.newSingleThreadExecutor();
        mAppListExecutor.execute(() -> {
            PackageManager pm = appContext.getPackageManager();
            Intent launcherIntent = new Intent(Intent.ACTION_MAIN);
            launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(launcherIntent, 0);

            Map<String, String> uniqueApps = new HashMap<>();
            for (ResolveInfo info : resolved) {
                if (info.activityInfo == null) {
                    continue;
                }
                String pkg = info.activityInfo.packageName;
                if (!uniqueApps.containsKey(pkg)) {
                    CharSequence label = info.loadLabel(pm);
                    uniqueApps.put(pkg, label != null ? label.toString() : pkg);
                }
            }

            List<AppEntry> apps = new ArrayList<>(uniqueApps.size());
            for (Map.Entry<String, String> entry : uniqueApps.entrySet()) {
                apps.add(new AppEntry(entry.getValue(), entry.getKey()));
            }
            Collections.sort(apps, (o1, o2) -> o1.label.compareToIgnoreCase(o2.label));

            CharSequence[] entries = new CharSequence[apps.size()];
            CharSequence[] entryValues = new CharSequence[apps.size()];
            for (int i = 0; i < apps.size(); i++) {
                entries[i] = apps.get(i).label;
                entryValues[i] = apps.get(i).packageName;
            }

            mHandler.post(() -> {
                Context currentCtx = getContext();
                if (!isAdded() || currentCtx == null || mTargetApps == null) {
                    return;
                }
                mTargetApps.setEntries(entries);
                mTargetApps.setEntryValues(entryValues);
                mAppListLoaded = true;

                // Prune uninstalled packages so the selected count and live
                // GALLIUM_HUD_APP filter stay accurate.
                Set<String> saved = HudConfig.getTargetApps(currentCtx);
                Set<String> valid = new HashSet<>();
                for (String pkg : saved) {
                    if (uniqueApps.containsKey(pkg)) {
                        valid.add(pkg);
                    }
                }
                if (valid.size() != saved.size()) {
                    HudConfig.setTargetApps(currentCtx, valid);
                    mTargetApps.setValues(valid);
                    HudConfig.apply(currentCtx);
                } else {
                    mTargetApps.setValues(saved);
                }

                updateTargetAppUi();
                updateStatus();
            });
        });
    }

    private void updateDaemonStatus() {
        Context ctx = getContext();
        if (!isAdded() || ctx == null || mDaemonStatus == null) {
            return;
        }
        String status = CpuReader.getStatus();
        boolean isRunning = CpuReader.STATUS_RUNNING.equals(status);
        if (isRunning) {
            mDaemonStatus.setSummary(R.string.daemon_status_running);
        } else if (CpuReader.STATUS_RESTARTING.equals(status)) {
            mDaemonStatus.setSummary(R.string.daemon_status_restarting);
        } else {
            mDaemonStatus.setSummary(R.string.daemon_status_stopped);
        }

        long elapsedSinceToggle = SystemClock.elapsedRealtime() - mLastDaemonToggleTime;
        if (mEnableDaemon != null
                && (mLastDaemonToggleTime == 0L || elapsedSinceToggle > DAEMON_TOGGLE_GRACE_MS)
                && mEnableDaemon.isChecked() != isRunning) {
            mEnableDaemon.setChecked(isRunning);
        }
    }

    private void setPaneText(EditTextPreference preference, String key, int fallback) {
        preference.setText(Integer.toString(PropStore.getInt(key, fallback)));
    }

    private void updatePaneSummaries() {
        updatePanePxSummary(mPaneX, PropStore.HUD_X, HudConfig.DEFAULT_X,
                0, R.string.hud_x_summary);
        updatePanePxSummary(mPaneY, PropStore.HUD_Y, HudConfig.DEFAULT_Y,
                0, R.string.hud_y_summary);
        updatePanePxSummary(mPaneWidth, PropStore.HUD_WIDTH, HudConfig.DEFAULT_WIDTH,
                HudConfig.MIN_WIDTH, R.string.hud_width_summary);
        updatePanePxSummary(mPaneHeight, PropStore.HUD_HEIGHT, HudConfig.DEFAULT_HEIGHT,
                HudConfig.MIN_HEIGHT, R.string.hud_height_summary);

        if (PropStore.has(PropStore.HUD_CEILING)) {
            int ceiling = PropStore.getInt(PropStore.HUD_CEILING, HudConfig.DEFAULT_CEILING);
            if (ceiling > 0) {
                mPaneCeiling.setSummary(getString(R.string.hud_ceiling_custom, ceiling));
            } else {
                mPaneCeiling.setSummary(R.string.hud_ceiling_summary);
            }
        } else {
            mPaneCeiling.setSummary(R.string.hud_ceiling_summary);
        }
    }

    private void updatePanePxSummary(EditTextPreference preference, String key,
            int defaultVal, int minVal, int defaultSummaryRes) {
        if (PropStore.has(key)) {
            int val = Math.max(minVal, PropStore.getInt(key, defaultVal));
            preference.setSummary(getString(R.string.hud_pane_px_custom, val, defaultVal));
        } else {
            preference.setSummary(defaultSummaryRes);
        }
    }

    /**
     * Shows what {@code GALLIUM_HUD} currently resolves to and whether per-app
     * or global targeting is active.
     */
    private void updateStatus() {
        Context ctx = getContext();
        if (ctx == null || mStatus == null) {
            return;
        }
        boolean enabled = PropStore.getBoolean(PropStore.HUD_ENABLED, false);
        if (!enabled) {
            mStatus.setSummary(R.string.hud_status_off);
            return;
        }
        String value = HudConfig.build();
        if (TextUtils.isEmpty(value)) {
            mStatus.setSummary(R.string.hud_status_no_metrics);
            return;
        }
        if (HudConfig.isGlobalMode()) {
            mStatus.setSummary(getString(R.string.hud_status_on_global, value));
            return;
        }
        Set<String> targets = HudConfig.getTargetApps(ctx);
        if (targets.isEmpty()) {
            mStatus.setSummary(R.string.hud_status_no_apps);
            return;
        }
        int count = targets.size();
        mStatus.setSummary(ctx.getResources().getQuantityString(
                R.plurals.hud_status_on_apps, count, count, value));
    }

    private void confirmReset() {
        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle(R.string.hud_reset_title)
                .setMessage(R.string.hud_reset_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.action_reset, (dialog, which) -> {
                    HudConfig.reset(requireContext());
                    restoreState();
                    updateStatus();
                    Toast.makeText(requireContext(), R.string.hud_reset_done,
                            Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private static final class AppEntry {
        final String label;
        final String packageName;

        AppEntry(String label, String packageName) {
            this.label = label;
            this.packageName = packageName;
        }
    }
}
