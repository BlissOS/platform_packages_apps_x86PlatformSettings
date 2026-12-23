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

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/**
 * Bridge to the pointer behaviour toggle that Blissify exposes and the
 * launcher intent for the Inputctl companion app.
 *
 * <p>The toggle writes {@code Settings.System.FORCE_MOUSE_AS_TOUCH}
 * ({@code "force_mouse_as_touch"}). {@code InputManagerService} watches the
 * key with a {@code ContentObserver} and pushes it into
 * {@code CursorInputMapper}, so the write applies immediately and persists
 * across reboots per user.
 */
public final class InputSettings {

    /** Mirrors {@code Settings.System.FORCE_MOUSE_AS_TOUCH}. */
    private static final String KEY_FORCE_MOUSE_AS_TOUCH = "force_mouse_as_touch";

    private InputSettings() {
    }

    public static String getKey() {
        return KEY_FORCE_MOUSE_AS_TOUCH;
    }

    public static boolean isForceMouseAsTouch(Context context) {
        ContentResolver resolver = context.getContentResolver();
        return Settings.System.getInt(resolver, KEY_FORCE_MOUSE_AS_TOUCH, 0) != 0;
    }

    public static void setForceMouseAsTouch(Context context, boolean enabled) {
        Settings.System.putInt(context.getContentResolver(),
                KEY_FORCE_MOUSE_AS_TOUCH, enabled ? 1 : 0);
    }

    /**
     * Whether the Inputctl companion app is present and its entry activity can
     * be resolved.
     */
    public static boolean isInputctlInstalled(Context context) {
        try {
            return context.getPackageManager()
                    .resolveActivity(inputctlIntent(), 0) != null;
        } catch (Exception e) {
            return false;
        }
    }

    /** Fully qualified names of companion apps this screen links to. */
    public static final class Packages {
        public static final String INPUTCTL = "org.blisslabs.inputctl";
        public static final String INPUTCTL_ACTIVITY =
                "org.blisslabs.inputctl.InputctlActivity";
        public static final String INPUTCTL_ACTION =
                "com.android.settings.action.EXTRA_SETTINGS";

        private Packages() {
        }
    }

    /**
     * Builds an explicit intent targeting Inputctl's main activity. Inputctl
     * declares only {@code com.android.settings.action.EXTRA_SETTINGS} (no
     * {@code MAIN}/{@code LAUNCHER} filter), so
     * {@code getLaunchIntentForPackage()} would return {@code null}.
     *
     * <p>{@link Intent#FLAG_ACTIVITY_NEW_TASK} is deliberately omitted: when
     * launched from an {@link android.app.Activity} embedded inside Settings'
     * two-pane {@code TaskFragment}, launching in the same task lets
     * {@code ActivityStarter} embed {@code InputctlActivity} directly in the
     * right pane instead of breaking out into a separate full-screen task.
     */
    public static Intent inputctlIntent() {
        return new Intent(Packages.INPUTCTL_ACTION)
                .setComponent(new ComponentName(
                        Packages.INPUTCTL, Packages.INPUTCTL_ACTIVITY));
    }
}
