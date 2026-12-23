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

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Builds the {@code GALLIUM_HUD} configuration string and manages per-app
 * targeting ({@code GALLIUM_HUD_APP}) from the choices held in
 * {@link PropStore} and device-protected {@link SharedPreferences}.
 *
 * <p>The grammar is parsed by {@code hud_parse_env_var()} in
 * {@code external/mesa/src/gallium/auxiliary/hud/hud_context.c}:
 *
 * <pre>
 *   GALLIUM_HUD=[simple,]name1[+name2][...][:value1][,nameI...][;nameJ...]
 * </pre>
 *
 * <p>Three graph layouts are supported:
 * <ul>
 *   <li>{@link #LAYOUT_SPLIT} (default): each graph counter gets its own
 *       {@code ,}-separated stacked pane so metrics with different units keep
 *       independent Y axes.</li>
 *   <li>{@link #LAYOUT_MERGED}: all graph counters share a single
 *       {@code +}-joined pane.</li>
 *   <li>{@link #LAYOUT_SIMPLE}: {@code simple,} prefix renders compact text
 *       lines without graph boxes; counters remain {@code ,}-separated so each
 *       pane keeps its own unit formatting.</li>
 * </ul>
 *
 * <p>When {@code dev} (device info) is selected alongside graphs, it is
 * attached with {@code +dev} to the final graph pane so Mesa prints it neatly
 * below the last graph without allocating an empty pane.
 *
 * <p>Per-app targets are stored in device-protected {@link SharedPreferences}
 * (rather than a single {@code persist.vendor.x86.*} property, which is capped
 * at 91 bytes) and published to Mesa via {@link MesaOptions} under
 * {@code GALLIUM_HUD_APP} ({@code vendor.mesa.gallium.hud.app[.001..N]}).
 */
public final class HudConfig {

    /** Mesa clamps the pane width to this minimum. */
    public static final int MIN_WIDTH = 80;

    /** Mesa clamps the pane height to this minimum. */
    public static final int MIN_HEIGHT = 50;

    /*
     * Pane geometry defaults from hud_parse_env_var() in hud_context.c.
     * Displayed for unset fields; never written unless the user sets them.
     */
    public static final int DEFAULT_WIDTH = 251;
    public static final int DEFAULT_HEIGHT = 100;
    public static final int DEFAULT_X = 10;
    public static final int DEFAULT_Y = 10;

    /** Zero means "let the graph pick its own Y axis maximum". */
    public static final int DEFAULT_CEILING = 0;

    /** Default period, in milliseconds. Mesa's own default is 500 ms. */
    public static final int DEFAULT_PERIOD_MS = 500;

    /** Separate stacked panes, one per graph metric (comma-separated). */
    public static final String LAYOUT_SPLIT = "split";

    /** Single merged graph pane combining all selected metrics (+-joined). */
    public static final String LAYOUT_MERGED = "merged";

    /** Compact text-only mode (simple, prefix, no graph boxes). */
    public static final String LAYOUT_SIMPLE = "simple";

    /** Default graph layout when {@link PropStore#HUD_LAYOUT} is unset. */
    public static final String DEFAULT_LAYOUT = LAYOUT_SPLIT;

    /**
     * Counters offered in the UI, in display order.
     *
     * <p>{@code stdout} and {@code csv} are deliberately omitted: on Android
     * native stdout goes to {@code /dev/null} and {@code GALLIUM_HUD_DUMP_DIR}
     * is not exposed.
     */
    public static final List<String> METRICS = Arrays.asList(
            "fps",
            "frametime",
            "cpu",
            "API-thread-busy",
            "main-thread-busy",
            "samples-passed",
            "primitives-generated",
            "dev");

    /** Metrics enabled by default when {@link PropStore#HUD_METRICS} is unset. */
    public static final String DEFAULT_METRICS = "fps,frametime,cpu";

    /**
     * Stored sentinel when the user explicitly deselects every metric.
     * Writing an empty string would look unset and revert to
     * {@link #DEFAULT_METRICS}.
     */
    private static final String METRICS_NONE = "none";

    /** Counter that reads aggregate CPU load through {@code mesa_overlay_daemon}. */
    public static final String METRIC_CPU = "cpu";

    /** Special non-graph item that prints the renderer device name. */
    private static final String METRIC_DEV = "dev";

    /** Device-protected prefs file holding unbounded target package sets. */
    private static final String PREFS_NAME = "x86_platform_prefs";
    private static final String PREF_HUD_TARGET_APPS = "hud_target_apps";

    private HudConfig() {
    }

    /**
     * Builds the {@code GALLIUM_HUD} string, or {@code null} when no metric is
     * selected.
     */
    public static String build() {
        Set<String> metrics = selectedMetrics();
        if (metrics.isEmpty()) {
            return null;
        }

        List<String> graphMetrics = new ArrayList<>();
        boolean includeDev = false;
        for (String metric : metrics) {
            if (METRIC_DEV.equals(metric)) {
                includeDev = true;
            } else {
                graphMetrics.add(metric);
            }
        }

        String posModifiers = buildPositionModifiers();

        if (graphMetrics.isEmpty()) {
            // Only "dev" selected: position modifiers still apply to record_device_x/y.
            return posModifiers + METRIC_DEV;
        }

        String layout = selectedLayout();
        StringBuilder hud = new StringBuilder();

        if (LAYOUT_SIMPLE.equals(layout)) {
            hud.append("simple,");
            String simplePos = buildHorizontalPositionModifier();
            for (int i = 0; i < graphMetrics.size(); i++) {
                if (i > 0) {
                    hud.append(',');
                } else {
                    hud.append(simplePos);
                }
                hud.append(graphMetrics.get(i));
            }
        } else if (LAYOUT_MERGED.equals(layout)) {
            hud.append(posModifiers);
            hud.append(buildPaneModifiers());
            for (int i = 0; i < graphMetrics.size(); i++) {
                if (i > 0) {
                    hud.append('+');
                }
                hud.append(graphMetrics.get(i));
            }
        } else {
            String paneModifiers = buildPaneModifiers();
            for (int i = 0; i < graphMetrics.size(); i++) {
                if (i > 0) {
                    hud.append(',');
                } else {
                    hud.append(posModifiers);
                }
                hud.append(paneModifiers);
                hud.append(graphMetrics.get(i));
            }
        }

        if (includeDev) {
            hud.append('+').append(METRIC_DEV);
        }

        return hud.toString();
    }

    private static String buildHorizontalPositionModifier() {
        if (PropStore.has(PropStore.HUD_X)) {
            return ".x" + Math.max(0, PropStore.getInt(PropStore.HUD_X, DEFAULT_X));
        }
        return "";
    }

    private static String buildPositionModifiers() {
        StringBuilder mods = new StringBuilder();
        if (PropStore.has(PropStore.HUD_X)) {
            mods.append(".x").append(Math.max(0,
                    PropStore.getInt(PropStore.HUD_X, DEFAULT_X)));
        }
        if (PropStore.has(PropStore.HUD_Y)) {
            mods.append(".y").append(Math.max(0,
                    PropStore.getInt(PropStore.HUD_Y, DEFAULT_Y)));
        }
        return mods.toString();
    }

    private static String buildPaneModifiers() {
        StringBuilder mods = new StringBuilder();
        if (PropStore.has(PropStore.HUD_WIDTH)) {
            mods.append(".w").append(Math.max(MIN_WIDTH,
                    PropStore.getInt(PropStore.HUD_WIDTH, DEFAULT_WIDTH)));
        }
        if (PropStore.has(PropStore.HUD_HEIGHT)) {
            mods.append(".h").append(Math.max(MIN_HEIGHT,
                    PropStore.getInt(PropStore.HUD_HEIGHT, DEFAULT_HEIGHT)));
        }
        if (PropStore.has(PropStore.HUD_CEILING)) {
            int ceiling = PropStore.getInt(PropStore.HUD_CEILING, DEFAULT_CEILING);
            if (ceiling > 0) {
                mods.append(".c").append(ceiling);
            }
        }
        if (PropStore.has(PropStore.HUD_DYNAMIC)
                && PropStore.getBoolean(PropStore.HUD_DYNAMIC, false)) {
            mods.append(".d");
        }
        return mods.toString();
    }

    /** Returns the active graph layout ({@code split}, {@code merged}, or {@code simple}). */
    public static String selectedLayout() {
        String raw = PropStore.get(PropStore.HUD_LAYOUT, DEFAULT_LAYOUT);
        if (LAYOUT_MERGED.equals(raw) || LAYOUT_SIMPLE.equals(raw)) {
            return raw;
        }
        return LAYOUT_SPLIT;
    }

    /** Persists the chosen graph layout. */
    public static void setSelectedLayout(String layout) {
        if (LAYOUT_MERGED.equals(layout) || LAYOUT_SIMPLE.equals(layout)
                || LAYOUT_SPLIT.equals(layout)) {
            PropStore.set(PropStore.HUD_LAYOUT, layout);
        } else {
            PropStore.set(PropStore.HUD_LAYOUT, DEFAULT_LAYOUT);
        }
    }

    /** Whether GalliumHUD applies to all OpenGL ES processes instead of selected apps. */
    public static boolean isGlobalMode() {
        return PropStore.getBoolean(PropStore.HUD_GLOBAL, false);
    }

    /** Persists whether GalliumHUD applies globally to all OpenGL ES apps. */
    public static void setGlobalMode(boolean global) {
        PropStore.setBoolean(PropStore.HUD_GLOBAL, global);
    }

    private static SharedPreferences prefs(Context context) {
        Context storageContext = context.isDeviceProtectedStorage()
                ? context
                : context.createDeviceProtectedStorageContext();
        return storageContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * Returns the sorted set of target package names configured for per-app
     * GalliumHUD filtering.
     */
    public static Set<String> getTargetApps(Context context) {
        Set<String> stored = prefs(context).getStringSet(PREF_HUD_TARGET_APPS, null);
        if (stored == null || stored.isEmpty()) {
            return new LinkedHashSet<>();
        }
        List<String> sorted = new ArrayList<>();
        for (String pkg : stored) {
            if (pkg != null) {
                String trimmed = pkg.trim();
                if (!trimmed.isEmpty()) {
                    sorted.add(trimmed);
                }
            }
        }
        Collections.sort(sorted);
        return new LinkedHashSet<>(sorted);
    }

    /** Persists the selected target package names in device-protected storage. */
    public static void setTargetApps(Context context, Collection<String> packages) {
        Set<String> clean = new LinkedHashSet<>();
        if (packages != null) {
            for (String pkg : packages) {
                if (pkg != null) {
                    String trimmed = pkg.trim();
                    if (!trimmed.isEmpty()) {
                        clean.add(trimmed);
                    }
                }
            }
        }
        prefs(context).edit()
                .putStringSet(PREF_HUD_TARGET_APPS, new HashSet<>(clean))
                .apply();
    }

    /** Clears all stored target package names. */
    public static void clearTargetApps(Context context) {
        prefs(context).edit().remove(PREF_HUD_TARGET_APPS).apply();
    }

    /**
     * Whether GalliumHUD is currently enabled and has both metrics and a valid
     * target scope (global mode or at least one selected app).
     */
    public static boolean isEffectivelyActive(Context context) {
        if (!PropStore.getBoolean(PropStore.HUD_ENABLED, false)) {
            return false;
        }
        if (build() == null) {
            return false;
        }
        return isGlobalMode() || !getTargetApps(context).isEmpty();
    }

    /**
     * Reads the selected metric set from storage, preserving canonical display
     * order. Unknown entries are dropped so a stale stored value can never
     * produce a config string Mesa would misparse.
     */
    public static Set<String> selectedMetrics() {
        Set<String> selected = new LinkedHashSet<>();
        String raw = PropStore.get(PropStore.HUD_METRICS, DEFAULT_METRICS);
        if (METRICS_NONE.equals(raw)) {
            return selected;
        }
        Set<String> parsed = new LinkedHashSet<>(parseCsv(raw));
        for (String metric : METRICS) {
            if (parsed.contains(metric)) {
                selected.add(metric);
            }
        }
        return selected;
    }

    /** Stores the selected metrics, dropping anything unrecognised. */
    public static void setSelectedMetrics(Collection<String> metrics) {
        Set<String> sanitised = new LinkedHashSet<>();
        for (String metric : METRICS) {
            if (metrics != null && metrics.contains(metric)) {
                sanitised.add(metric);
            }
        }
        if (sanitised.isEmpty()) {
            PropStore.set(PropStore.HUD_METRICS, METRICS_NONE);
        } else {
            PropStore.set(PropStore.HUD_METRICS, String.join(",", sanitised));
        }
    }

    /**
     * Republishes the GalliumHUD options the user actually chose.
     *
     * <ol>
     *   <li>If {@link PropStore#HUD_ENABLED} was never set, nothing is written
     *       at all so Mesa keeps its defaults.</li>
     *   <li>If explicitly disabled, or if no metrics are selected, both
     *       {@code GALLIUM_HUD} and {@code GALLIUM_HUD_APP} are cleared.</li>
     *   <li>In per-app mode ({@code hud_global=false}), if no target apps are
     *       selected both options are cleared so the HUD never leaks globally.
     *       Otherwise {@code GALLIUM_HUD_APP} is published <em>before</em>
     *       {@code GALLIUM_HUD} so there is never an unfiltered window.</li>
     *   <li>In global mode ({@code hud_global=true}), {@code GALLIUM_HUD_APP}
     *       is cleared and {@code GALLIUM_HUD} is published.</li>
     *   <li>When active with {@code cpu} selected, {@code mesa_overlay_daemon}
     *       is started, and scalar appearance/period options are published only
     *       when explicitly set.</li>
     * </ol>
     */
    public static void apply(Context context) {
        if (!PropStore.has(PropStore.HUD_ENABLED)) {
            return;
        }

        if (!PropStore.getBoolean(PropStore.HUD_ENABLED, false)) {
            MesaOptions.clear(LiveProps.OPT_HUD);
            MesaOptions.clear(LiveProps.OPT_HUD_APP);
            return;
        }

        String hudValue = build();
        if (hudValue == null) {
            MesaOptions.clear(LiveProps.OPT_HUD);
            MesaOptions.clear(LiveProps.OPT_HUD_APP);
            return;
        }

        if (isGlobalMode()) {
            MesaOptions.clear(LiveProps.OPT_HUD_APP);
            MesaOptions.set(LiveProps.OPT_HUD, hudValue);
        } else {
            Set<String> targets = getTargetApps(context);
            if (targets.isEmpty()) {
                MesaOptions.clear(LiveProps.OPT_HUD);
                MesaOptions.clear(LiveProps.OPT_HUD_APP);
                return;
            }
            // Write the app filter before enabling GALLIUM_HUD so newly
            // launched processes never observe an unfiltered HUD.
            MesaOptions.set(LiveProps.OPT_HUD_APP, String.join(",", targets));
            MesaOptions.set(LiveProps.OPT_HUD, hudValue);
        }

        if (selectedMetrics().contains(METRIC_CPU)) {
            CpuReader.ensureRunning();
        }

        if (PropStore.has(PropStore.HUD_PERIOD)) {
            MesaOptions.set(LiveProps.OPT_HUD_PERIOD, formatSeconds(PropStore
                    .getInt(PropStore.HUD_PERIOD, DEFAULT_PERIOD_MS)));
        }
        if (PropStore.has(PropStore.HUD_VISIBLE)) {
            MesaOptions.set(LiveProps.OPT_HUD_VISIBLE, PropStore
                    .getBoolean(PropStore.HUD_VISIBLE, LiveProps.DEFAULT_VISIBLE) ? "1" : "0");
        }
        if (PropStore.has(PropStore.HUD_OPACITY)) {
            MesaOptions.set(LiveProps.OPT_HUD_OPACITY, Integer.toString(PropStore
                    .getInt(PropStore.HUD_OPACITY, LiveProps.DEFAULT_OPACITY)));
        }
        if (PropStore.has(PropStore.HUD_SCALE)) {
            MesaOptions.set(LiveProps.OPT_HUD_SCALE, Integer.toString(PropStore
                    .getInt(PropStore.HUD_SCALE, LiveProps.DEFAULT_SCALE)));
        }
        if (PropStore.has(PropStore.HUD_ROTATION)) {
            MesaOptions.set(LiveProps.OPT_HUD_ROTATION, Integer.toString(snapRotation(PropStore
                    .getInt(PropStore.HUD_ROTATION, LiveProps.DEFAULT_ROTATION))));
        }
    }

    /** Clears all stored GalliumHUD preferences, target apps, and live Mesa options. */
    public static void reset(Context context) {
        for (String key : PropStore.HUD_KEYS) {
            PropStore.set(key, "");
        }
        clearTargetApps(context);
        for (String option : LiveProps.MESA_OPTIONS) {
            MesaOptions.clear(option);
        }
    }

    /**
     * Forces a rotation to a multiple of 90. Mesa prints a warning and falls
     * back to 0 for any other value.
     */
    public static int snapRotation(int degrees) {
        int snapped = Math.floorMod(degrees, 360);
        return snapped % 90 == 0 ? snapped : LiveProps.DEFAULT_ROTATION;
    }

    /**
     * Formats the update period in seconds for Mesa's {@code atof()} parser,
     * using {@link Locale#US} so the decimal separator is always {@code '.'}.
     */
    private static String formatSeconds(int milliseconds) {
        int clamped = Math.max(0, milliseconds);
        return clamped % 1000 == 0
                ? Integer.toString(clamped / 1000)
                : String.format(Locale.US, "%d.%03d",
                        clamped / 1000, clamped % 1000);
    }

    private static List<String> parseCsv(String csv) {
        List<String> out = new ArrayList<>();
        if (csv == null) {
            return out;
        }
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return out;
    }
}
