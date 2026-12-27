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

import android.app.ActionBar;
import android.os.Bundle;
import android.view.MenuItem;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import org.blisslabs.x86platformsettings.fragments.C2AndroidFragment;
import org.blisslabs.x86platformsettings.fragments.C2FfmpegFragment;
import org.blisslabs.x86platformsettings.fragments.DriConfAppFragment;
import org.blisslabs.x86platformsettings.fragments.DriConfFragment;
import org.blisslabs.x86platformsettings.fragments.GalliumHudFragment;
import org.blisslabs.x86platformsettings.fragments.GraphicsFragment;
import org.blisslabs.x86platformsettings.fragments.InputsFragment;
import org.blisslabs.x86platformsettings.fragments.IptsTouchscreenFragment;
import org.blisslabs.x86platformsettings.fragments.MediaFragment;
import org.blisslabs.x86platformsettings.fragments.X86PlatformMainFragment;

/**
 * Hosts the preference hierarchy. Uses a plain {@code FragmentActivity} and
 * {@code PreferenceFragmentCompat} under {@code Theme.Settings} so the app
 * inherits the platform look of the Settings app rather than bringing its own
 * UI library along.
 */
public class MainActivity extends FragmentActivity
        implements PreferenceFragmentCompat.OnPreferenceStartFragmentCallback {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getSupportFragmentManager().addOnBackStackChangedListener(this::updateActionBar);

        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(android.R.id.content, new X86PlatformMainFragment())
                    .commit();
        }
        updateActionBar();
    }

    @Override
    public boolean onPreferenceStartFragment(PreferenceFragmentCompat caller, Preference pref) {
        final Bundle args = pref.getExtras();
        final Fragment fragment = getSupportFragmentManager().getFragmentFactory().instantiate(
                getClassLoader(),
                pref.getFragment());
        fragment.setArguments(args);
        fragment.setTargetFragment(caller, 0);

        getSupportFragmentManager().beginTransaction()
                .replace(android.R.id.content, fragment)
                .addToBackStack(null)
                .commit();
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            if (getSupportFragmentManager().getBackStackEntryCount() > 0) {
                getSupportFragmentManager().popBackStack();
            } else {
                finish();
            }
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void updateActionBar() {
        ActionBar actionBar = getActionBar();
        if (actionBar == null) {
            return;
        }
        actionBar.setDisplayHomeAsUpEnabled(true);

        Fragment current = getSupportFragmentManager().findFragmentById(android.R.id.content);
        if (current instanceof GraphicsFragment) {
            actionBar.setTitle(R.string.menu_graphics_title);
        } else if (current instanceof GalliumHudFragment) {
            actionBar.setTitle(R.string.menu_gallium_hud_title);
        } else if (current instanceof DriConfFragment) {
            actionBar.setTitle(R.string.menu_driconf_title);
        } else if (current instanceof DriConfAppFragment) {
            actionBar.setTitle(((DriConfAppFragment) current).getActionBarTitle());
        } else if (current instanceof InputsFragment) {
            actionBar.setTitle(R.string.menu_inputs_title);
        } else if (current instanceof IptsTouchscreenFragment) {
            actionBar.setTitle(R.string.menu_ipts_title);
        } else if (current instanceof MediaFragment) {
            actionBar.setTitle(R.string.menu_media_title);
        } else if (current instanceof C2FfmpegFragment) {
            actionBar.setTitle(R.string.menu_c2_ffmpeg_title);
        } else if (current instanceof C2AndroidFragment) {
            actionBar.setTitle(R.string.menu_c2_android_title);
        } else {
            actionBar.setTitle(R.string.app_name);
        }
    }
}
