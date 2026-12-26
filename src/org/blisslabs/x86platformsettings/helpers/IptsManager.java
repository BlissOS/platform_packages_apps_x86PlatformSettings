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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Bridge to the Surface IPTS/ITHC touchscreen services ({@code iptsd-runner}
 * and {@code iptsd-calibrate}) defined in {@code external/iptsd/android/}.
 *
 * <p>All hardware probing and {@code /data/vendor/iptsd.d/} file writes stay
 * strictly inside the vendor {@code iptsd} domain for Treble SELinux
 * compliance; this helper reads {@code init.svc.*} and {@code vendor.iptsd.*},
 * controls services via {@code ctl.*}, and writes the reload-on-resume setting
 * through {@code persist.vendor.x86.iptsd_reload_resume} (mirrored by
 * {@code init.x86_platform.rc} to {@code persist.vendor.iptsd.reload_on_resume}).
 */
public final class IptsManager {

    public static final String SERVICE_RUNNER = "iptsd-runner";
    public static final String SERVICE_CALIBRATE = "iptsd-calibrate";
    public static final String SERVICE_APPLY_0 = "iptsd-calib-apply-0";
    public static final String SERVICE_APPLY_2 = "iptsd-calib-apply-2";
    public static final String SERVICE_APPLY_10 = "iptsd-calib-apply-10";
    public static final String SERVICE_CLEAR = "iptsd-calib-clear";

    public static final String STATUS_RUNNING = "running";
    public static final String STATUS_RESTARTING = "restarting";
    public static final String STATUS_STOPPED = "stopped";

    public static final String PROP_DRIVER = "vendor.iptsd.driver";
    public static final String PROP_DEVICE = "vendor.iptsd.device";
    public static final String PROP_DEVICES = "vendor.iptsd.devices";
    public static final String PROP_ACTIVE = "vendor.iptsd.active";
    public static final String PROP_RELOAD_ON_RESUME = "persist.vendor.iptsd.reload_on_resume";
    public static final String PROP_RELOAD_ON_RESUME_STORE =
            "persist.vendor.x86.iptsd_reload_resume";
    public static final String PROP_CALIB_TIMEOUT_STORE =
            "persist.vendor.x86.iptsd_calib_timeout";
    public static final String PROP_CALIB_STOP_STORE =
            "persist.vendor.x86.iptsd_calib_stop";

    public static final String PROP_CALIB_SEQ = "vendor.iptsd.calib.seq";
    public static final String PROP_CALIB_STATE = "vendor.iptsd.calib.state";
    public static final String PROP_CALIB_LIVE = "vendor.iptsd.calib.live";
    public static final String PROP_CALIB_DEVICE = "vendor.iptsd.calib.device";
    public static final String PROP_CALIB_INSTALLED = "vendor.iptsd.calib.installed";
    public static final String PROP_CALIB_SUMMARY = "vendor.iptsd.calib.summary";

    public static final String PROFILE_0MM = "0mm";
    public static final String PROFILE_2MM = "2mm";
    public static final String PROFILE_10MM = "10mm";

    public static final double SLACK_0MM = 0.0;
    public static final double SLACK_2MM = 0.1;
    public static final double SLACK_10MM = 0.5;

    /** Bounds and default for hands-free touch calibration sampling duration in seconds. */
    public static final int MIN_CALIBRATION_SECONDS = 10;
    public static final int MAX_CALIBRATION_SECONDS = 60;
    public static final int DEFAULT_CALIBRATION_SECONDS = 20;

    private IptsManager() {
    }

    /**
     * Whether {@code iptsd-runner} is declared in the build's init scripts.
     * Android init populates {@code init.svc.<service>} for every declared
     * service even while stopped, so an empty value means this is a
     * non-Surface build without {@code iptsd-runner}.
     */
    public static boolean isServiceInstalled() {
        return !TextUtils.isEmpty(PropStore.getLive("init.svc." + SERVICE_RUNNER));
    }

    /** Returns init's reported state for {@code iptsd-runner}. */
    public static String getRunnerStatus() {
        return PropStore.get("init.svc." + SERVICE_RUNNER, STATUS_STOPPED);
    }

    public static boolean isRunnerRunning() {
        return STATUS_RUNNING.equals(getRunnerStatus());
    }

    public static boolean isServiceRunning(String service) {
        return STATUS_RUNNING.equals(PropStore.get("init.svc." + service, STATUS_STOPPED));
    }

    public static boolean startRunner() {
        return PropStore.setLive("ctl.start", SERVICE_RUNNER);
    }

    public static boolean stopRunner() {
        return PropStore.setLive("ctl.stop", SERVICE_RUNNER);
    }

    public static boolean restartRunner() {
        return PropStore.setLive("ctl.restart", SERVICE_RUNNER);
    }

    public static boolean startCalibrate() {
        return PropStore.setLive("ctl.start", SERVICE_CALIBRATE);
    }

    public static boolean stopCalibrate() {
        return PropStore.setLive("ctl.stop", SERVICE_CALIBRATE);
    }

    /**
     * Signals the running {@code iptsd-calibrate} instance (identified by its
     * monotonic {@code vendor.iptsd.calib.seq}) to stop gracefully via SIGTERM
     * so {@code Calibrate::on_stop()} writes staged configs. Android init's
     * {@code ctl.stop} sends SIGKILL and must only be used as a fallback.
     */
    public static boolean requestGracefulStopCalibrate(long seq) {
        if (seq <= 0L) {
            return false;
        }
        return PropStore.setLive(PROP_CALIB_STOP_STORE, Long.toString(seq));
    }

    /** Starts the oneshot vendor helper that installs the chosen staged profile. */
    public static String applyProfileService(String profile) {
        if (PROFILE_0MM.equals(profile)) {
            return SERVICE_APPLY_0;
        }
        if (PROFILE_10MM.equals(profile)) {
            return SERVICE_APPLY_10;
        }
        return SERVICE_APPLY_2;
    }

    public static boolean startApplyProfile(String profile) {
        return PropStore.setLive("ctl.start", applyProfileService(profile));
    }

    public static boolean startClearCalibration() {
        return PropStore.setLive("ctl.start", SERVICE_CLEAR);
    }

    /** Returns the kernel driver string published by {@code iptsd-runner}. */
    public static String getDriver() {
        return PropStore.get(PROP_DRIVER, "none");
    }

    /** Returns the primary IPTS hidraw path (e.g. {@code /dev/hidraw0}), or null. */
    public static String getPrimaryDevice() {
        return PropStore.getLive(PROP_DEVICE);
    }

    /** Returns the number of active {@code iptsd} child instances. */
    public static int getActiveCount() {
        return Math.max(0, PropStore.getInt(PROP_ACTIVE, 0));
    }

    /**
     * Parses {@code vendor.iptsd.devices} entries of the form
     * {@code /dev/hidrawN:touchscreen:045E:09AF}.
     */
    public static List<DeviceEntry> getDevices() {
        List<DeviceEntry> out = new ArrayList<>();
        String raw = PropStore.getLive(PROP_DEVICES);
        if (!TextUtils.isEmpty(raw)) {
            for (String item : raw.split(",")) {
                String trimmed = item.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                String[] parts = trimmed.split(":");
                String path = parts[0].trim();
                if (path.isEmpty()) {
                    continue;
                }
                String type = parts.length > 1 ? parts[1].trim() : "";
                String vid = parts.length > 2 ? parts[2].trim() : "";
                String pid = parts.length > 3 ? parts[3].trim() : "";
                out.add(new DeviceEntry(path, type, vid, pid));
            }
        }
        if (out.isEmpty()) {
            String primary = getPrimaryDevice();
            if (!TextUtils.isEmpty(primary)) {
                out.add(new DeviceEntry(primary, "", "", ""));
            }
        }
        return out;
    }

    /**
     * Whether IPTS or ITHC hardware/driver support was detected on this
     * machine. Returns {@code false} when a Surface build is booted on
     * non-Surface hardware.
     */
    public static boolean hasHardware() {
        String driver = getDriver();
        if (!TextUtils.isEmpty(driver) && !"none".equalsIgnoreCase(driver)) {
            return true;
        }
        return !getDevices().isEmpty() || !TextUtils.isEmpty(getPrimaryDevice());
    }

    public static boolean isReloadOnResume() {
        String live = PropStore.getLive(PROP_RELOAD_ON_RESUME);
        if (!TextUtils.isEmpty(live)) {
            return "1".equals(live) || "true".equalsIgnoreCase(live);
        }
        return PropStore.getBoolean(PROP_RELOAD_ON_RESUME_STORE, false);
    }

    public static boolean setReloadOnResume(boolean enabled) {
        return PropStore.setLive(PROP_RELOAD_ON_RESUME_STORE, enabled ? "1" : "0");
    }

    /** Returns the user-selected touch calibration sampling duration in seconds. */
    public static int getCalibrationDuration() {
        int val = PropStore.getInt(PROP_CALIB_TIMEOUT_STORE, DEFAULT_CALIBRATION_SECONDS);
        if (val < MIN_CALIBRATION_SECONDS || val > MAX_CALIBRATION_SECONDS) {
            return DEFAULT_CALIBRATION_SECONDS;
        }
        return val;
    }

    /**
     * Persists the calibration duration in {@code persist.vendor.x86.iptsd_calib_timeout},
     * which {@code init.x86_platform.rc} mirrors to {@code vendor.iptsd.calib.timeout}.
     */
    public static boolean setCalibrationDuration(int seconds) {
        int clamped = Math.max(MIN_CALIBRATION_SECONDS, Math.min(MAX_CALIBRATION_SECONDS, seconds));
        return PropStore.setLive(PROP_CALIB_TIMEOUT_STORE, Integer.toString(clamped));
    }

    /**
     * Monotonic sequence number bumped by {@code iptsd-calibrate} on every run
     * (after resetting state/live on sampling start, or after finishing apply/clear).
     */
    public static long getCalibSeq() {
        String raw = PropStore.getLive(PROP_CALIB_SEQ);
        if (TextUtils.isEmpty(raw)) {
            return 0L;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    public static String getCalibState() {
        return PropStore.get(PROP_CALIB_STATE, "idle");
    }

    /** Returns installed calibration filename (e.g. {@code 91-calibration-045E-09AF.conf}), or null. */
    public static String getInstalledCalibration() {
        String installed = PropStore.getLive(PROP_CALIB_INSTALLED);
        if (TextUtils.isEmpty(installed) || "none".equalsIgnoreCase(installed)) {
            return null;
        }
        return installed;
    }

    public static String getInstalledCalibrationSummary() {
        return PropStore.getLive(PROP_CALIB_SUMMARY);
    }

    /** Parses {@code vendor.iptsd.calib.live}, or returns {@code null} if unavailable. */
    public static CalibStats getLiveCalibStats() {
        String raw = PropStore.getLive(PROP_CALIB_LIVE);
        if (TextUtils.isEmpty(raw)) {
            return null;
        }
        String[] parts = raw.split(",");
        if (parts.length < 7) {
            return null;
        }
        try {
            int samples = Integer.parseInt(parts[0].trim());
            double sizeAvg = Double.parseDouble(parts[1].trim());
            double sizeMin = Double.parseDouble(parts[2].trim());
            double sizeMax = Double.parseDouble(parts[3].trim());
            double aspectAvg = Double.parseDouble(parts[4].trim());
            double aspectMin = Double.parseDouble(parts[5].trim());
            double aspectMax = Double.parseDouble(parts[6].trim());
            return new CalibStats(samples, sizeAvg, sizeMin, sizeMax,
                    aspectAvg, aspectMin, aspectMax);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static final class DeviceEntry {
        public final String path;
        public final String type;
        public final String vendorId;
        public final String productId;

        public DeviceEntry(String path, String type, String vendorId, String productId) {
            this.path = path;
            this.type = type;
            this.vendorId = vendorId;
            this.productId = productId;
        }

        public String formatDisplay() {
            StringBuilder sb = new StringBuilder(path);
            boolean hasType = !TextUtils.isEmpty(type);
            boolean hasIds = !TextUtils.isEmpty(vendorId) && !TextUtils.isEmpty(productId);
            if (hasType || hasIds) {
                sb.append(" (");
                if (hasType) {
                    sb.append(Character.toUpperCase(type.charAt(0)))
                            .append(type.substring(1));
                }
                if (hasType && hasIds) {
                    sb.append(" · ");
                }
                if (hasIds) {
                    sb.append(vendorId).append(':').append(productId);
                }
                sb.append(')');
            }
            return sb.toString();
        }
    }

    public static final class CalibStats {
        public final int samples;
        public final double sizeAvg;
        public final double sizeMin;
        public final double sizeMax;
        public final double aspectAvg;
        public final double aspectMin;
        public final double aspectMax;

        public CalibStats(int samples, double sizeAvg, double sizeMin, double sizeMax,
                double aspectAvg, double aspectMin, double aspectMax) {
            this.samples = samples;
            this.sizeAvg = sizeAvg;
            this.sizeMin = sizeMin;
            this.sizeMax = sizeMax;
            this.aspectAvg = aspectAvg;
            this.aspectMin = aspectMin;
            this.aspectMax = aspectMax;
        }

        /**
         * Formats the exact {@code SizeMin..SizeMax} and
         * {@code AspectMin..AspectMax} bounds that {@code iptsd-calibrate}
         * writes for a given slack value ({@code 0.0}, {@code 0.1}, {@code 0.5}).
         */
        public String formatBoundsForSlack(double slack) {
            double sMin = sizeMin;
            double sMax = sizeMax;
            double aMin = aspectMin;
            double aMax = aspectMax;
            if (slack > 0.0) {
                sMin = Math.floor(Math.max(sMin - slack, 0.0) * 10.0) / 10.0;
                sMax = Math.ceil((sMax + slack) * 10.0) / 10.0;
                aMin = Math.floor(Math.max(aMin, 1.0) * 10.0) / 10.0;
                aMax = Math.ceil(aMax * 10.0) / 10.0;
            }
            return String.format(Locale.US,
                    "Size %.2f–%.2f · Aspect %.2f–%.2f", sMin, sMax, aMin, aMax);
        }
    }
}
