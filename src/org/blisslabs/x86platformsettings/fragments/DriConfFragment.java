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

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;

import org.blisslabs.x86platformsettings.R;
import org.blisslabs.x86platformsettings.helpers.DriConfManager;
import org.blisslabs.x86platformsettings.helpers.DriConfPresets;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Graphics -> DRIConf screen.
 *
 * <p>Manages the single user-owned Mesa configuration file at
 * {@code /data/misc/mesa/drirc}: lists configured apps, provides an installed
 * app picker (plus custom package entry), and supports XML import/export.
 */
public class DriConfFragment extends PreferenceFragmentCompat {

    private static final int REQ_IMPORT_DRIRC = 1001;
    private static final int REQ_EXPORT_DRIRC = 1002;
    private static final String KEY_APP_PREFIX = "driconf_app_";
    private static final String KEY_GLOBAL_RULE = "driconf_global_rule";

    private PreferenceCategory mAppsCategory;
    private Preference mAddApp;
    private Preference mImport;
    private Preference mExport;
    private Preference mReset;

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private List<InstalledApp> mCachedApps;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.x86platform_driconf, rootKey);

        mAppsCategory = findPreference("driconf_apps_category");
        mAddApp = findPreference("driconf_add_app");
        mImport = findPreference("driconf_import");
        mExport = findPreference("driconf_export");
        mReset = findPreference("driconf_reset");

        mAddApp.setOnPreferenceClickListener(pref -> {
            showAddAppPicker();
            return true;
        });

        mImport.setOnPreferenceClickListener(pref -> {
            launchImportPicker();
            return true;
        });

        mExport.setOnPreferenceClickListener(pref -> {
            launchExportPicker();
            return true;
        });

        mReset.setOnPreferenceClickListener(pref -> {
            confirmResetAll();
            return true;
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshConfiguredApps();
    }

    @Override
    public void onDestroy() {
        mExecutor.shutdownNow();
        super.onDestroy();
    }

    private void refreshConfiguredApps() {
        Context ctx = getContext();
        if (!isAdded() || ctx == null || mAppsCategory == null) {
            return;
        }

        // Remove previously added dynamic preferences while keeping "Add app".
        List<Preference> toRemove = new ArrayList<>();
        for (int i = 0; i < mAppsCategory.getPreferenceCount(); i++) {
            Preference p = mAppsCategory.getPreference(i);
            String key = p.getKey();
            if (key != null && (key.startsWith(KEY_APP_PREFIX) || KEY_GLOBAL_RULE.equals(key))) {
                toRemove.add(p);
            }
        }
        for (Preference p : toRemove) {
            mAppsCategory.removePreference(p);
        }

        DriConfManager.DriConfConfig config = DriConfManager.load();
        PackageManager pm = ctx.getPackageManager();
        int order = 1;

        if (!config.globalOptions.isEmpty()) {
            Preference globalPref = new Preference(ctx);
            globalPref.setKey(KEY_GLOBAL_RULE);
            globalPref.setPersistent(false);
            globalPref.setOrder(order++);
            globalPref.setIcon(R.drawable.ic_mesa_logo);
            globalPref.setTitle(R.string.driconf_global_rule_title);
            globalPref.setSummary(formatRuleSummary(ctx, config.globalOptions, null));
            globalPref.setOnPreferenceClickListener(p -> {
                openAppEditor(null, getString(R.string.driconf_global_rule_title), true);
                return true;
            });
            mAppsCategory.addPreference(globalPref);
        }

        List<DriConfManager.AppRule> apps = config.getNonEmptyApps();
        Collections.sort(apps, (a, b) -> {
            String la = resolveLabel(pm, a);
            String lb = resolveLabel(pm, b);
            return la.compareToIgnoreCase(lb);
        });

        for (DriConfManager.AppRule rule : apps) {
            Preference pref = new Preference(ctx);
            pref.setKey(KEY_APP_PREFIX + rule.executable);
            pref.setPersistent(false);
            pref.setOrder(order++);

            String label = resolveLabel(pm, rule);
            pref.setTitle(label);
            pref.setSummary(formatRuleSummary(ctx, rule.options, rule.executable));

            Drawable icon = resolveIcon(ctx, pm, rule.executable);
            if (icon != null) {
                pref.setIcon(icon);
            } else {
                pref.setIcon(R.drawable.ic_mesa_logo);
            }

            pref.setOnPreferenceClickListener(p -> {
                openAppEditor(rule.executable, label, false);
                return true;
            });
            mAppsCategory.addPreference(pref);
        }

        boolean hasRules = !config.isEmpty();
        mExport.setEnabled(hasRules);
        mReset.setEnabled(hasRules);
    }

    private String resolveLabel(PackageManager pm, DriConfManager.AppRule rule) {
        if (!rule.isRegexp) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(rule.executable, 0);
                CharSequence cs = pm.getApplicationLabel(ai);
                if (!TextUtils.isEmpty(cs)) {
                    return cs.toString();
                }
            } catch (PackageManager.NameNotFoundException ignored) {
                // Fall back to stored name in drirc.
            }
        }
        return !TextUtils.isEmpty(rule.name) ? rule.name : rule.executable;
    }

    /**
     * Loads the app's launcher icon scaled to 24dp so it aligns cleanly with
     * the 24dp Material Symbols vectors in sibling preference rows.
     */
    private Drawable resolveIcon(Context ctx, PackageManager pm, String packageName) {
        try {
            Drawable raw = pm.getApplicationIcon(packageName);
            int sizePx = Math.max(1, Math.round(24f * ctx.getResources().getDisplayMetrics().density));
            Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            raw.setBounds(0, 0, sizePx, sizePx);
            raw.draw(canvas);
            return new BitmapDrawable(ctx.getResources(), bmp);
        } catch (PackageManager.NameNotFoundException ignored) {
            return null;
        }
    }

    private String formatRuleSummary(Context ctx, java.util.Map<String, String> options,
            String executable) {
        int count = options.size();
        String countText = ctx.getResources().getQuantityString(
                R.plurals.driconf_option_count, count, count);

        String gpu = options.get(DriConfPresets.OPT_FORCE_GL_RENDERER);
        if (TextUtils.isEmpty(gpu)) {
            gpu = options.get(DriConfPresets.OPT_FORCE_VK_DEVICENAME);
        }

        StringBuilder sb = new StringBuilder();
        if (!TextUtils.isEmpty(gpu)) {
            sb.append(gpu).append(" · ");
        }
        sb.append(countText);
        if (!TextUtils.isEmpty(executable)) {
            sb.append('\n').append(executable);
        }
        return sb.toString();
    }

    private void openAppEditor(String executable, String label, boolean isGlobal) {
        DriConfAppFragment fragment = DriConfAppFragment.newInstance(executable, label, isGlobal);
        requireActivity().getSupportFragmentManager()
                .beginTransaction()
                .replace(android.R.id.content, fragment)
                .addToBackStack(null)
                .commit();
    }

    // ------------------------------------------------------------ App Picker --

    private void showAddAppPicker() {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        if (mCachedApps != null) {
            presentAppPickerDialog(ctx, mCachedApps);
            return;
        }

        AlertDialog loading = new AlertDialog.Builder(ctx)
                .setMessage(R.string.driconf_loading_apps)
                .setCancelable(false)
                .show();

        final Context appCtx = ctx.getApplicationContext();
        mExecutor.execute(() -> {
            List<InstalledApp> loaded = loadInstalledApps(appCtx);
            mHandler.post(() -> {
                if (loading.isShowing()) {
                    loading.dismiss();
                }
                Context current = getContext();
                if (!isAdded() || current == null) {
                    return;
                }
                mCachedApps = loaded;
                presentAppPickerDialog(current, loaded);
            });
        });
    }

    private List<InstalledApp> loadInstalledApps(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        List<ApplicationInfo> installed = pm.getInstalledApplications(0);
        List<InstalledApp> list = new ArrayList<>(installed.size());
        for (ApplicationInfo ai : installed) {
            CharSequence cs = pm.getApplicationLabel(ai);
            String label = !TextUtils.isEmpty(cs) ? cs.toString() : ai.packageName;
            boolean isSystem = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
            boolean hasLauncher = pm.getLaunchIntentForPackage(ai.packageName) != null;
            list.add(new InstalledApp(label, ai.packageName, isSystem && !hasLauncher));
        }
        Collections.sort(list, (a, b) -> {
            int cmp = a.label.compareToIgnoreCase(b.label);
            return cmp != 0 ? cmp : a.packageName.compareToIgnoreCase(b.packageName);
        });
        return list;
    }

    private void presentAppPickerDialog(Context ctx, List<InstalledApp> allApps) {
        View view = LayoutInflater.from(ctx).inflate(R.layout.dialog_driconf_app_picker, null);
        EditText searchInput = view.findViewById(R.id.driconf_app_search);
        CheckBox showSystem = view.findViewById(R.id.driconf_show_system);
        ListView listView = view.findViewById(R.id.driconf_app_list);

        List<InstalledApp> filtered = new ArrayList<>();
        ArrayAdapter<InstalledApp> adapter = new ArrayAdapter<InstalledApp>(
                ctx, android.R.layout.simple_list_item_2, android.R.id.text1, filtered) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View row = super.getView(position, convertView, parent);
                InstalledApp item = getItem(position);
                if (item != null) {
                    TextView t1 = row.findViewById(android.R.id.text1);
                    TextView t2 = row.findViewById(android.R.id.text2);
                    t1.setText(item.label);
                    t2.setText(item.packageName);
                }
                return row;
            }
        };
        listView.setAdapter(adapter);

        Runnable applyFilter = () -> {
            String query = searchInput.getText().toString().trim().toLowerCase(Locale.ROOT);
            boolean includeSystem = showSystem.isChecked();
            filtered.clear();
            for (InstalledApp app : allApps) {
                if (!includeSystem && app.isHiddenSystem) {
                    continue;
                }
                if (query.isEmpty()
                        || app.label.toLowerCase(Locale.ROOT).contains(query)
                        || app.packageName.toLowerCase(Locale.ROOT).contains(query)) {
                    filtered.add(app);
                }
            }
            adapter.notifyDataSetChanged();
        };
        applyFilter.run();

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilter.run();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
        showSystem.setOnCheckedChangeListener((btn, checked) -> applyFilter.run());

        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle(R.string.driconf_add_app_title)
                .setView(view)
                .setNeutralButton(R.string.driconf_custom_package,
                        (d, which) -> showCustomPackageDialog())
                .setNegativeButton(android.R.string.cancel, null)
                .create();

        listView.setOnItemClickListener((parent, itemView, position, id) -> {
            InstalledApp picked = adapter.getItem(position);
            dialog.dismiss();
            if (picked != null) {
                openAppEditor(picked.packageName, picked.label, false);
            }
        });

        dialog.show();
    }

    private void showCustomPackageDialog() {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        EditText input = new EditText(ctx);
        input.setHint(R.string.driconf_custom_package_hint);
        input.setSingleLine(true);

        int pad = (int) (24 * ctx.getResources().getDisplayMetrics().density);
        android.widget.FrameLayout container = new android.widget.FrameLayout(ctx);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);

        new AlertDialog.Builder(ctx)
                .setTitle(R.string.driconf_custom_package)
                .setView(container)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    String pkg = input.getText().toString().trim();
                    if (TextUtils.isEmpty(pkg)) {
                        Toast.makeText(ctx, R.string.driconf_invalid_package,
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    openAppEditor(pkg, pkg, false);
                })
                .show();
    }

    // -------------------------------------------------------- Import / Export --

    private void launchImportPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQ_IMPORT_DRIRC);
    }

    private void launchExportPicker() {
        DriConfManager.DriConfConfig current = DriConfManager.load();
        if (current.isEmpty()) {
            Toast.makeText(requireContext(), R.string.driconf_export_empty,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/xml");
        intent.putExtra(Intent.EXTRA_TITLE, "drirc.xml");
        startActivityForResult(intent, REQ_EXPORT_DRIRC);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_IMPORT_DRIRC) {
            handleImportUri(uri);
        } else if (requestCode == REQ_EXPORT_DRIRC) {
            handleExportUri(uri);
        }
    }

    /**
     * Opens a SAF URI for reading. On Android 12L, {@code sharedUserId=android.uid.system}
     * apps calling {@code openInputStream()} (read-only) against
     * {@code ExternalStorageProvider} hit an AOSP {@code FileSystemProvider.openFileForRead}
     * -> {@code MediaProvider} {@code NullPointerException} in {@code AppOpsManager.checkPackage}.
     * Falling back to {@code "rw"} (non-truncating) bypasses {@code openFileForRead()} cleanly.
     */
    private InputStream openImportStream(Context ctx, Uri uri) throws IOException {
        try {
            InputStream in = ctx.getContentResolver().openInputStream(uri);
            if (in != null) {
                return in;
            }
        } catch (RuntimeException ignored) {
            // Fall through to "rw" descriptor workaround below.
        }
        ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(uri, "rw");
        if (pfd == null) {
            throw new IOException("Unable to open descriptor");
        }
        return new ParcelFileDescriptor.AutoCloseInputStream(pfd);
    }

    private void handleImportUri(Uri uri) {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        DriConfManager.DriConfConfig imported;
        try (InputStream in = openImportStream(ctx, uri)) {
            imported = DriConfManager.parse(in);
        } catch (IOException | XmlPullParserException | RuntimeException e) {
            Toast.makeText(ctx, R.string.driconf_import_invalid, Toast.LENGTH_LONG).show();
            return;
        }

        if (imported.isEmpty()) {
            Toast.makeText(ctx, R.string.driconf_import_empty, Toast.LENGTH_SHORT).show();
            return;
        }

        DriConfManager.DriConfConfig existing = DriConfManager.load();
        if (existing.isEmpty()) {
            commitImportedConfig(ctx, imported);
            return;
        }

        new AlertDialog.Builder(ctx)
                .setTitle(R.string.driconf_import_mode_title)
                .setMessage(R.string.driconf_import_mode_message)
                .setPositiveButton(R.string.driconf_import_merge, (d, which) -> {
                    existing.mergeFrom(imported);
                    commitImportedConfig(ctx, existing);
                })
                .setNeutralButton(R.string.driconf_import_replace,
                        (d, which) -> commitImportedConfig(ctx, imported))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void commitImportedConfig(Context ctx, DriConfManager.DriConfConfig config) {
        if (DriConfManager.save(config)) {
            Toast.makeText(ctx, R.string.driconf_import_done, Toast.LENGTH_SHORT).show();
            refreshConfiguredApps();
        } else {
            Toast.makeText(ctx, R.string.driconf_save_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void handleExportUri(Uri uri) {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        DriConfManager.DriConfConfig config = DriConfManager.load();
        OutputStream out = null;
        try {
            try {
                out = ctx.getContentResolver().openOutputStream(uri, "wt");
            } catch (IllegalArgumentException | UnsupportedOperationException ignored) {
                out = ctx.getContentResolver().openOutputStream(uri);
            }
            if (out == null) {
                throw new IOException("Unable to open output stream");
            }
            DriConfManager.writeXml(config, out);
            Toast.makeText(ctx, R.string.driconf_export_done, Toast.LENGTH_SHORT).show();
        } catch (IOException | RuntimeException e) {
            Toast.makeText(ctx, R.string.driconf_export_failed, Toast.LENGTH_LONG).show();
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ignored) {
                    // ignore close error
                }
            }
        }
    }

    private void confirmResetAll() {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        new AlertDialog.Builder(ctx)
                .setTitle(R.string.driconf_reset_confirm_title)
                .setMessage(R.string.driconf_reset_confirm_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.action_reset, (d, which) -> {
                    if (DriConfManager.clearAll()) {
                        Toast.makeText(ctx, R.string.driconf_reset_done, Toast.LENGTH_SHORT).show();
                        refreshConfiguredApps();
                    } else {
                        Toast.makeText(ctx, R.string.driconf_save_failed, Toast.LENGTH_LONG).show();
                    }
                })
                .show();
    }

    private static final class InstalledApp {
        final String label;
        final String packageName;
        final boolean isHiddenSystem;

        InstalledApp(String label, String packageName, boolean isHiddenSystem) {
            this.label = label;
            this.packageName = packageName;
            this.isHiddenSystem = isHiddenSystem;
        }
    }
}
