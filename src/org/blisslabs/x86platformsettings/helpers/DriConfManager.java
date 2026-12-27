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

import android.system.ErrnoException;
import android.system.Os;
import android.text.TextUtils;
import android.util.Log;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlSerializer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads, edits, validates, imports, exports, and atomically writes the single
 * user-managed Mesa DRIConf file at {@link #DRIRC_PATH}
 * ({@code /data/misc/mesa/drirc}).
 *
 * <p>On Android, {@code external/mesa/src/util/xmlconfig.c} parses
 * {@code /data/misc/mesa/drirc} last (highest priority over
 * {@code /vendor/etc/drirc}) and resolves {@code executable} against
 * {@code /proc/self/cmdline}, matching both {@code <pkg>} and
 * {@code <pkg>:<subprocess>}.
 */
public final class DriConfManager {

    private static final String TAG = "DriConfManager";

    public static final String DRIRC_DIR_PATH = "/data/misc/mesa";
    public static final String DRIRC_PATH = DRIRC_DIR_PATH + "/drirc";
    private static final String DRIRC_TMP_PATH = DRIRC_DIR_PATH + "/drirc.tmp";

    private DriConfManager() {
    }

    /** Represents a single {@code <application>} rule block in drirc. */
    public static final class AppRule {
        public String name;
        public final String executable;
        public final boolean isRegexp;
        public final LinkedHashMap<String, String> options = new LinkedHashMap<>();

        public AppRule(String name, String executable, boolean isRegexp) {
            this.name = !TextUtils.isEmpty(name) ? name : executable;
            this.executable = executable;
            this.isRegexp = isRegexp;
        }

        public AppRule copy() {
            AppRule copy = new AppRule(name, executable, isRegexp);
            copy.options.putAll(options);
            return copy;
        }
    }

    /** In-memory representation of {@code /data/misc/mesa/drirc}. */
    public static final class DriConfConfig {
        /** Global options placed directly under {@code <device>} (preserved on import/edit). */
        public final LinkedHashMap<String, String> globalOptions = new LinkedHashMap<>();
        /** Per-app rules keyed by {@code executable} (or {@code executable_regexp}). */
        public final LinkedHashMap<String, AppRule> apps = new LinkedHashMap<>();

        public boolean isEmpty() {
            if (!globalOptions.isEmpty()) {
                return false;
            }
            for (AppRule rule : apps.values()) {
                if (!rule.options.isEmpty()) {
                    return false;
                }
            }
            return true;
        }

        public AppRule getApp(String executable) {
            return apps.get(executable);
        }

        public AppRule getOrCreateApp(String executable, String displayName) {
            AppRule rule = apps.get(executable);
            if (rule == null) {
                rule = new AppRule(displayName, executable, false);
                apps.put(executable, rule);
            } else if (!TextUtils.isEmpty(displayName) && TextUtils.equals(rule.name, rule.executable)) {
                rule.name = displayName;
            }
            return rule;
        }

        public void removeApp(String executable) {
            apps.remove(executable);
        }

        public void mergeFrom(DriConfConfig other) {
            globalOptions.putAll(other.globalOptions);
            for (AppRule incoming : other.apps.values()) {
                if (incoming.options.isEmpty()) {
                    continue;
                }
                AppRule existing = apps.get(incoming.executable);
                if (existing == null) {
                    apps.put(incoming.executable, incoming.copy());
                } else {
                    if (!TextUtils.isEmpty(incoming.name)) {
                        existing.name = incoming.name;
                    }
                    existing.options.putAll(incoming.options);
                }
            }
        }

        public List<AppRule> getNonEmptyApps() {
            List<AppRule> list = new ArrayList<>();
            for (AppRule rule : apps.values()) {
                if (!rule.options.isEmpty()) {
                    list.add(rule);
                }
            }
            return list;
        }
    }

    /** Loads the current {@code /data/misc/mesa/drirc}, returning an empty config if absent. */
    public static DriConfConfig load() {
        File file = new File(DRIRC_PATH);
        if (!file.exists() || !file.isFile()) {
            return new DriConfConfig();
        }
        try (InputStream in = new FileInputStream(file)) {
            return parse(in);
        } catch (IOException | XmlPullParserException e) {
            Log.e(TAG, "Failed to read " + DRIRC_PATH, e);
            return new DriConfConfig();
        }
    }

    /**
     * Parses a Mesa {@code drirc} XML stream. Throws {@link IOException} or
     * {@link XmlPullParserException} if the file is malformed or does not
     * contain a {@code <driconf>} root element.
     */
    public static DriConfConfig parse(InputStream in)
            throws IOException, XmlPullParserException {
        DriConfConfig config = new DriConfConfig();
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        parser.setInput(in, StandardCharsets.UTF_8.name());

        boolean sawRoot = false;
        int deviceDepth = 0;
        AppRule currentApp = null;

        int eventType = parser.getEventType();
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if ("driconf".equals(tag)) {
                    sawRoot = true;
                } else if ("device".equals(tag)) {
                    deviceDepth++;
                } else if ("application".equals(tag) && deviceDepth > 0) {
                    String name = parser.getAttributeValue(null, "name");
                    String exec = parser.getAttributeValue(null, "executable");
                    String execRegexp = parser.getAttributeValue(null, "executable_regexp");
                    if (!TextUtils.isEmpty(exec)) {
                        currentApp = config.apps.get(exec);
                        if (currentApp == null) {
                            currentApp = new AppRule(name, exec, false);
                            config.apps.put(exec, currentApp);
                        } else if (!TextUtils.isEmpty(name)) {
                            currentApp.name = name;
                        }
                    } else if (!TextUtils.isEmpty(execRegexp)) {
                        currentApp = config.apps.get(execRegexp);
                        if (currentApp == null) {
                            currentApp = new AppRule(name, execRegexp, true);
                            config.apps.put(execRegexp, currentApp);
                        } else if (!TextUtils.isEmpty(name)) {
                            currentApp.name = name;
                        }
                    } else {
                        currentApp = null;
                    }
                } else if ("option".equals(tag) && deviceDepth > 0) {
                    String optName = parser.getAttributeValue(null, "name");
                    String optValue = parser.getAttributeValue(null, "value");
                    if (!TextUtils.isEmpty(optName) && optValue != null) {
                        if (currentApp != null) {
                            currentApp.options.put(optName.trim(), optValue);
                        } else {
                            config.globalOptions.put(optName.trim(), optValue);
                        }
                    }
                }
            } else if (eventType == XmlPullParser.END_TAG) {
                String tag = parser.getName();
                if ("application".equals(tag)) {
                    currentApp = null;
                } else if ("device".equals(tag) && deviceDepth > 0) {
                    deviceDepth--;
                }
            }
            eventType = parser.next();
        }

        if (!sawRoot) {
            throw new XmlPullParserException("Missing <driconf> root element");
        }
        return config;
    }

    /** Serializes a {@link DriConfConfig} to clean, indented Mesa drirc XML. */
    public static void writeXml(DriConfConfig config, OutputStream out) throws IOException {
        XmlSerializer xml = Xml.newSerializer();
        xml.setOutput(out, StandardCharsets.UTF_8.name());
        xml.startDocument(StandardCharsets.UTF_8.name(), null);
        xml.text("\n");
        xml.comment(" Managed by x86 Platform Settings (" + DRIRC_PATH + ") ");
        xml.text("\n");
        xml.startTag(null, "driconf");
        xml.text("\n    ");
        xml.startTag(null, "device");
        xml.text("\n");

        for (Map.Entry<String, String> entry : config.globalOptions.entrySet()) {
            writeOption(xml, "        ", entry.getKey(), entry.getValue());
        }

        for (AppRule app : config.getNonEmptyApps()) {
            xml.text("        ");
            xml.startTag(null, "application");
            xml.attribute(null, "name", !TextUtils.isEmpty(app.name) ? app.name : app.executable);
            xml.attribute(null, app.isRegexp ? "executable_regexp" : "executable", app.executable);
            xml.text("\n");
            for (Map.Entry<String, String> opt : app.options.entrySet()) {
                writeOption(xml, "            ", opt.getKey(), opt.getValue());
            }
            xml.text("        ");
            xml.endTag(null, "application");
            xml.text("\n");
        }

        xml.text("    ");
        xml.endTag(null, "device");
        xml.text("\n");
        xml.endTag(null, "driconf");
        xml.text("\n");
        xml.endDocument();
        xml.flush();
    }

    private static void writeOption(XmlSerializer xml, String indent, String name, String value)
            throws IOException {
        xml.text(indent);
        xml.startTag(null, "option");
        xml.attribute(null, "name", name);
        xml.attribute(null, "value", value);
        xml.endTag(null, "option");
        xml.text("\n");
    }

    /**
     * Atomically writes {@code config} to {@code /data/misc/mesa/drirc} with
     * world-readable mode {@code 0644} so every OpenGL ES and Vulkan app can
     * read it. Deletes the file when {@code config} has no rules left.
     */
    public static boolean save(DriConfConfig config) {
        File dir = new File(DRIRC_DIR_PATH);
        File target = new File(DRIRC_PATH);

        if (config == null || config.isEmpty()) {
            if (target.exists() && !target.delete()) {
                Log.e(TAG, "Failed to delete empty " + DRIRC_PATH);
                return false;
            }
            return true;
        }

        if (!dir.exists() && !dir.mkdirs()) {
            Log.e(TAG, "Failed to create " + DRIRC_DIR_PATH);
            return false;
        }
        try {
            Os.chmod(DRIRC_DIR_PATH, 0755);
        } catch (ErrnoException e) {
            Log.w(TAG, "Could not chmod " + DRIRC_DIR_PATH + ": " + e.getMessage());
        }

        File tmp = new File(DRIRC_TMP_PATH);
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            writeXml(config, fos);
            fos.getFD().sync();
        } catch (IOException e) {
            Log.e(TAG, "Failed to write " + DRIRC_TMP_PATH, e);
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }

        try {
            Os.chmod(DRIRC_TMP_PATH, 0644);
        } catch (ErrnoException e) {
            Log.e(TAG, "Failed to chmod " + DRIRC_TMP_PATH, e);
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }

        if (!tmp.renameTo(target)) {
            Log.e(TAG, "Failed to atomically replace " + DRIRC_PATH);
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
        return true;
    }

    /** Deletes {@code /data/misc/mesa/drirc}. */
    public static boolean clearAll() {
        File target = new File(DRIRC_PATH);
        return !target.exists() || target.delete();
    }

    /** Validates an option name (ASCII letters, digits, underscores, hyphens). */
    public static boolean isValidOptionName(String name) {
        if (TextUtils.isEmpty(name)) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '_' || c == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}
