/*
 * Copyright (C) 2026 BlissLabs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.blisslabs.x86platformsettings.helpers;

/**
 * Manages the {@code mesa_overlay_daemon} service that serves aggregate
 * {@code /proc/stat} CPU times to apps over {@code @mesa_overlay_stat}.
 *
 * <p>On Android no app domain may read {@code /proc/stat} directly. The daemon
 * is declared once by MesaOverlay and shared between MesaOverlay's Vulkan
 * overlay and GalliumHUD's {@code cpu} counter.
 */
public final class CpuReader {

    /** Matches the service in MesaOverlay's init rc. */
    public static final String SERVICE = "mesa_overlay_daemon";

    public static final String STATUS_RUNNING = "running";
    public static final String STATUS_RESTARTING = "restarting";
    public static final String STATUS_STOPPED = "stopped";

    private CpuReader() {
    }

    /**
     * Starts the daemon if it is not already running.
     *
     * @return true if the daemon is running or the start request succeeded.
     */
    public static boolean ensureRunning() {
        if (isRunning()) {
            return true;
        }
        return start();
    }

    /** Requests init to start {@code mesa_overlay_daemon}. */
    public static boolean start() {
        return setCtl("ctl.start");
    }

    /** Requests init to stop {@code mesa_overlay_daemon}. */
    public static boolean stop() {
        return setCtl("ctl.stop");
    }

    /** Returns init's reported state ({@code running}, {@code restarting}, or {@code stopped}). */
    public static String getStatus() {
        return PropStore.get("init.svc." + SERVICE, STATUS_STOPPED);
    }

    /** Whether init reports the service as running. */
    public static boolean isRunning() {
        return STATUS_RUNNING.equals(getStatus());
    }

    private static boolean setCtl(String action) {
        return PropStore.setLive(action, SERVICE);
    }
}
