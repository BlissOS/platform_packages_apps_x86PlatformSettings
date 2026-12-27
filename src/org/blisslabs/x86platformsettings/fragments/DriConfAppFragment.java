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
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;

import org.blisslabs.x86platformsettings.R;
import org.blisslabs.x86platformsettings.helpers.DriConfManager;
import org.blisslabs.x86platformsettings.helpers.DriConfPresets;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-app Mesa DRIConf rule editor.
 *
 * <p>Allows applying a one-tap mobile GPU spoof preset (filling OpenGL + Vulkan
 * spoof options together) as well as adding, editing, or deleting individual
 * Mesa {@code driconf} options via preset dropdowns or custom text values.
 */
public class DriConfAppFragment extends PreferenceFragmentCompat {

    private static final String ARG_EXECUTABLE = "executable";
    private static final String ARG_LABEL = "label";
    private static final String ARG_IS_GLOBAL = "is_global";
    private static final String KEY_OPT_PREFIX = "driconf_opt_";

    private String mExecutable;
    private String mLabel;
    private boolean mIsGlobal;

    private Preference mAppInfo;
    private Preference mApplyPreset;
    private PreferenceCategory mOptionsCategory;
    private Preference mAddOption;
    private Preference mRemoveApp;

    public static DriConfAppFragment newInstance(String executable, String label,
            boolean isGlobal) {
        DriConfAppFragment fragment = new DriConfAppFragment();
        Bundle args = new Bundle();
        args.putString(ARG_EXECUTABLE, executable);
        args.putString(ARG_LABEL, label);
        args.putBoolean(ARG_IS_GLOBAL, isGlobal);
        fragment.setArguments(args);
        return fragment;
    }

    private void ensureArgsLoaded() {
        Bundle args = getArguments();
        if (args != null) {
            mExecutable = args.getString(ARG_EXECUTABLE);
            mLabel = args.getString(ARG_LABEL);
            mIsGlobal = args.getBoolean(ARG_IS_GLOBAL, false);
        }
    }

    public CharSequence getActionBarTitle() {
        ensureArgsLoaded();
        if (!TextUtils.isEmpty(mLabel)) {
            return mLabel;
        }
        if (!TextUtils.isEmpty(mExecutable)) {
            return mExecutable;
        }
        return getString(R.string.menu_driconf_title);
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        ensureArgsLoaded();
        setPreferencesFromResource(R.xml.x86platform_driconf_app, rootKey);

        mAppInfo = findPreference("driconf_app_info");
        mApplyPreset = findPreference("driconf_apply_preset");
        mOptionsCategory = findPreference("driconf_options_category");
        mAddOption = findPreference("driconf_add_option");
        mRemoveApp = findPreference("driconf_remove_app");

        if (mIsGlobal) {
            mAppInfo.setTitle(R.string.driconf_global_rule_title);
            mAppInfo.setSummary(R.string.driconf_global_rule_info);
            mRemoveApp.setTitle(R.string.driconf_remove_global_title);
            mRemoveApp.setSummary(R.string.driconf_remove_global_summary);
        } else {
            mAppInfo.setTitle(!TextUtils.isEmpty(mLabel) ? mLabel : mExecutable);
            mAppInfo.setSummary(getString(R.string.driconf_app_info_summary, mExecutable));
        }

        mApplyPreset.setOnPreferenceClickListener(pref -> {
            showGpuPresetDialog();
            return true;
        });

        mAddOption.setOnPreferenceClickListener(pref -> {
            showOptionEditorDialog(null, null);
            return true;
        });

        mRemoveApp.setOnPreferenceClickListener(pref -> {
            confirmRemoveApp();
            return true;
        });

        refreshOptions();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshOptions();
    }

    private void refreshOptions() {
        Context ctx = getContext();
        if (!isAdded() || ctx == null || mOptionsCategory == null) {
            return;
        }

        List<Preference> toRemove = new ArrayList<>();
        for (int i = 0; i < mOptionsCategory.getPreferenceCount(); i++) {
            Preference p = mOptionsCategory.getPreference(i);
            if (p.getKey() != null && p.getKey().startsWith(KEY_OPT_PREFIX)) {
                toRemove.add(p);
            }
        }
        for (Preference p : toRemove) {
            mOptionsCategory.removePreference(p);
        }

        DriConfManager.DriConfConfig config = DriConfManager.load();
        Map<String, String> options = getTargetOptions(config, false);
        int order = 1;
        if (options != null) {
            for (Map.Entry<String, String> entry : options.entrySet()) {
                final String optName = entry.getKey();
                final String optValue = entry.getValue();

                Preference pref = new Preference(ctx);
                pref.setKey(KEY_OPT_PREFIX + optName);
                pref.setPersistent(false);
                pref.setOrder(order++);
                pref.setTitle(optName);
                pref.setSummary(optValue);
                pref.setOnPreferenceClickListener(p -> {
                    showOptionEditorDialog(optName, optValue);
                    return true;
                });
                mOptionsCategory.addPreference(pref);
            }
        }

        mRemoveApp.setEnabled(options != null && !options.isEmpty());
    }

    private LinkedHashMap<String, String> getTargetOptions(DriConfManager.DriConfConfig config,
            boolean createIfMissing) {
        if (mIsGlobal) {
            return config.globalOptions;
        }
        DriConfManager.AppRule rule = createIfMissing
                ? config.getOrCreateApp(mExecutable, mLabel)
                : config.getApp(mExecutable);
        return rule != null ? rule.options : null;
    }

    private void showGpuPresetDialog() {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        List<DriConfPresets.GpuPreset> presets = DriConfPresets.GPU_PRESETS;
        CharSequence[] items = new CharSequence[presets.size()];
        for (int i = 0; i < presets.size(); i++) {
            DriConfPresets.GpuPreset p = presets.get(i);
            items[i] = p.title + "\n" + p.subtitle;
        }

        new AlertDialog.Builder(ctx)
                .setTitle(R.string.driconf_apply_preset_title)
                .setItems(items, (dialog, which) -> {
                    DriConfPresets.GpuPreset picked = presets.get(which);
                    DriConfManager.DriConfConfig config = DriConfManager.load();
                    LinkedHashMap<String, String> target = getTargetOptions(config, true);
                    target.putAll(picked.toOptions());
                    if (DriConfManager.save(config)) {
                        Toast.makeText(ctx,
                                getString(R.string.driconf_preset_applied, picked.title),
                                Toast.LENGTH_SHORT).show();
                        refreshOptions();
                    } else {
                        Toast.makeText(ctx, R.string.driconf_save_failed,
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showOptionEditorDialog(final String existingName, final String existingValue) {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        final boolean editing = !TextUtils.isEmpty(existingName);

        View view = LayoutInflater.from(ctx).inflate(R.layout.dialog_driconf_option, null);
        Spinner optionSpinner = view.findViewById(R.id.driconf_option_spinner);
        EditText customNameInput = view.findViewById(R.id.driconf_custom_name);
        TextView optionHint = view.findViewById(R.id.driconf_option_hint);
        View presetValueGroup = view.findViewById(R.id.driconf_preset_value_group);
        Spinner valueSpinner = view.findViewById(R.id.driconf_value_spinner);
        EditText valueInput = view.findViewById(R.id.driconf_option_value);

        List<DriConfPresets.OptionSpec> specs = DriConfPresets.OPTION_SPECS;
        final int customOptionIdx = specs.size();

        List<String> optionLabels = new ArrayList<>(specs.size() + 1);
        for (DriConfPresets.OptionSpec spec : specs) {
            optionLabels.add(spec.displayLabel);
        }
        optionLabels.add(getString(R.string.driconf_custom_option));

        ArrayAdapter<String> optionAdapter = new ArrayAdapter<>(
                ctx, android.R.layout.simple_spinner_item, optionLabels);
        optionAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        optionSpinner.setAdapter(optionAdapter);

        // Track active preset values for the currently chosen option.
        final List<DriConfPresets.ValueChoice> activeValuePresets = new ArrayList<>();
        final boolean[] suppressValueSpinnerChange = {false};
        final String[] lastAutoFilledValue = {null};

        Runnable syncValueSpinnerToText = () -> {
            String currentVal = valueInput.getText().toString();
            int matchIdx = 0; // index 0 = "Custom value"
            for (int i = 0; i < activeValuePresets.size(); i++) {
                if (activeValuePresets.get(i).value.equals(currentVal)) {
                    matchIdx = i + 1;
                    break;
                }
            }
            suppressValueSpinnerChange[0] = true;
            valueSpinner.setSelection(matchIdx, false);
            suppressValueSpinnerChange[0] = false;
        };

        AdapterView.OnItemSelectedListener onOptionSelected =
                new AdapterView.OnItemSelectedListener() {
                    private boolean mInitialSelection = true;

                    @Override
                    public void onItemSelected(AdapterView<?> parent, View v, int position,
                            long id) {
                        boolean isCustom = position == customOptionIdx;
                        customNameInput.setVisibility(isCustom ? View.VISIBLE : View.GONE);

                        String curText = valueInput.getText().toString();
                        boolean canAutoFill = !editing
                                && (TextUtils.isEmpty(curText)
                                        || TextUtils.equals(curText, lastAutoFilledValue[0]));

                        activeValuePresets.clear();
                        if (isCustom) {
                            optionHint.setText(R.string.driconf_custom_option_hint);
                            presetValueGroup.setVisibility(View.GONE);
                            if (canAutoFill) {
                                valueInput.setText("");
                                lastAutoFilledValue[0] = null;
                            }
                        } else {
                            DriConfPresets.OptionSpec spec = specs.get(position);
                            optionHint.setText(spec.hint);
                            if (spec.presets.isEmpty()) {
                                presetValueGroup.setVisibility(View.GONE);
                                if (canAutoFill) {
                                    valueInput.setText("");
                                    lastAutoFilledValue[0] = null;
                                }
                            } else {
                                activeValuePresets.addAll(spec.presets);
                                List<String> valueLabels =
                                        new ArrayList<>(activeValuePresets.size() + 1);
                                valueLabels.add(getString(R.string.driconf_custom_value));
                                for (DriConfPresets.ValueChoice vc : activeValuePresets) {
                                    valueLabels.add(vc.label);
                                }
                                ArrayAdapter<String> valAdapter = new ArrayAdapter<>(
                                        ctx, android.R.layout.simple_spinner_item, valueLabels);
                                valAdapter.setDropDownViewResource(
                                        android.R.layout.simple_spinner_dropdown_item);
                                suppressValueSpinnerChange[0] = true;
                                valueSpinner.setAdapter(valAdapter);
                                suppressValueSpinnerChange[0] = false;
                                presetValueGroup.setVisibility(View.VISIBLE);

                                if (mInitialSelection && editing) {
                                    syncValueSpinnerToText.run();
                                } else if (canAutoFill) {
                                    String firstVal = activeValuePresets.get(0).value;
                                    valueInput.setText(firstVal);
                                    lastAutoFilledValue[0] = firstVal;
                                    suppressValueSpinnerChange[0] = true;
                                    valueSpinner.setSelection(1, false);
                                    suppressValueSpinnerChange[0] = false;
                                } else {
                                    syncValueSpinnerToText.run();
                                }
                            }
                        }
                        mInitialSelection = false;
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {}
                };

        valueSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (suppressValueSpinnerChange[0]) {
                    return;
                }
                if (position > 0 && position <= activeValuePresets.size()) {
                    String val = activeValuePresets.get(position - 1).value;
                    valueInput.setText(val);
                    valueInput.setSelection(val.length());
                    lastAutoFilledValue[0] = val;
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        optionSpinner.setOnItemSelectedListener(onOptionSelected);

        // Pre-populate state before showing the dialog.
        if (editing) {
            valueInput.setText(existingValue != null ? existingValue : "");
            int foundIdx = -1;
            for (int i = 0; i < specs.size(); i++) {
                if (specs.get(i).name.equals(existingName)) {
                    foundIdx = i;
                    break;
                }
            }
            if (foundIdx >= 0) {
                optionSpinner.setSelection(foundIdx);
            } else {
                optionSpinner.setSelection(customOptionIdx);
                customNameInput.setText(existingName);
            }
        } else {
            optionSpinner.setSelection(0);
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(ctx)
                .setTitle(editing ? R.string.driconf_edit_option_title
                        : R.string.driconf_add_option_title)
                .setView(view)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.driconf_save, null);

        if (editing) {
            builder.setNeutralButton(R.string.driconf_delete, (d, which) -> {
                DriConfManager.DriConfConfig config = DriConfManager.load();
                LinkedHashMap<String, String> target = getTargetOptions(config, false);
                if (target != null) {
                    target.remove(existingName);
                    if (DriConfManager.save(config)) {
                        refreshOptions();
                    } else {
                        Toast.makeText(ctx, R.string.driconf_save_failed,
                                Toast.LENGTH_LONG).show();
                    }
                }
            });
        }

        AlertDialog dialog = builder.create();
        dialog.show();

        Button saveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        saveBtn.setOnClickListener(v -> {
            int sel = optionSpinner.getSelectedItemPosition();
            String optName = (sel == customOptionIdx)
                    ? customNameInput.getText().toString().trim()
                    : specs.get(sel).name;
            String optValue = valueInput.getText().toString().trim();

            if (!DriConfManager.isValidOptionName(optName)) {
                customNameInput.setError(getString(R.string.driconf_invalid_option_name));
                return;
            }
            if (TextUtils.isEmpty(optValue)) {
                valueInput.setError(getString(R.string.driconf_empty_option_value));
                return;
            }

            DriConfManager.DriConfConfig config = DriConfManager.load();
            LinkedHashMap<String, String> target = getTargetOptions(config, true);
            if (editing && !existingName.equals(optName)) {
                target.remove(existingName);
            }
            target.put(optName, optValue);

            if (DriConfManager.save(config)) {
                dialog.dismiss();
                refreshOptions();
            } else {
                Toast.makeText(ctx, R.string.driconf_save_failed, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void confirmRemoveApp() {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        new AlertDialog.Builder(ctx)
                .setTitle(mIsGlobal ? R.string.driconf_remove_global_title
                        : R.string.driconf_remove_app_title)
                .setMessage(mIsGlobal ? getString(R.string.driconf_remove_global_confirm)
                        : getString(R.string.driconf_remove_app_confirm, getActionBarTitle()))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.driconf_delete, (d, which) -> {
                    DriConfManager.DriConfConfig config = DriConfManager.load();
                    if (mIsGlobal) {
                        config.globalOptions.clear();
                    } else {
                        config.removeApp(mExecutable);
                    }
                    if (DriConfManager.save(config)) {
                        Toast.makeText(ctx, R.string.driconf_app_removed,
                                Toast.LENGTH_SHORT).show();
                        requireActivity().getSupportFragmentManager().popBackStack();
                    } else {
                        Toast.makeText(ctx, R.string.driconf_save_failed,
                                Toast.LENGTH_LONG).show();
                    }
                })
                .show();
    }
}
