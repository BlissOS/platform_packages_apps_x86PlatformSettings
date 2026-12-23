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

package org.blisslabs.x86platformsettings;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import org.blisslabs.x86platformsettings.helpers.HudConfig;
import org.blisslabs.x86platformsettings.helpers.MediaConfig;

/**
 * Re-publishes the stored configuration after a reboot.
 *
 * <p>Live {@code vendor.*} and {@code media.*} properties do not survive a
 * reboot on their own. While {@code init.x86_platform.rc} mirrors plain scalar
 * keys, assembled options such as {@code GALLIUM_HUD} (with pane modifiers and
 * chunking), {@code GALLIUM_HUD_PERIOD} (ms to seconds), and starting
 * {@code mesa_overlay_daemon} for the CPU counter require Java logic.
 */
public class BootReceiver extends BroadcastReceiver {

    private static final String TAG = "X86PlatformBoot";

    @Override
    public void onReceive(Context context, Intent intent) {
        final String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)) {
            return;
        }

        try {
            HudConfig.apply(context);
            MediaConfig.apply();
        } catch (RuntimeException e) {
            Log.e(TAG, "Failed to reapply stored configuration", e);
        }
    }
}
