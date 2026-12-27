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

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Curated upstream Mesa DRIConf option definitions and popular mobile GPU
 * spoofing presets (Qualcomm Adreno, ARM Immortalis/Mali, Samsung Xclipse,
 * NVIDIA Tegra, PowerVR).
 *
 * <p>All option names match upstream Mesa {@code src/util/driconf.h} so
 * exported {@code drirc} files stay portable across Mesa builds.
 */
public final class DriConfPresets {

    public static final String OPT_FORCE_GL_VENDOR = "force_gl_vendor";
    public static final String OPT_FORCE_GL_RENDERER = "force_gl_renderer";
    public static final String OPT_FORCE_GLSL_VERSION = "force_glsl_version";
    public static final String OPT_FORCE_VK_VENDOR = "force_vk_vendor";
    public static final String OPT_FORCE_VK_DEVICENAME = "force_vk_devicename";
    public static final String OPT_MESA_EXTENSION_OVERRIDE = "mesa_extension_override";
    public static final String OPT_OVERRIDE_VRAM_SIZE = "override_vram_size";
    public static final String OPT_TRANSCODE_ETC = "transcode_etc";
    public static final String OPT_TRANSCODE_ASTC = "transcode_astc";
    public static final String OPT_VK_REQUIRE_ETC2 = "vk_require_etc2";
    public static final String OPT_VK_REQUIRE_ASTC = "vk_require_astc";
    public static final String OPT_MESA_GLTHREAD = "mesa_glthread";
    public static final String OPT_VBLANK_MODE = "vblank_mode";
    public static final String OPT_VK_DONT_CARE_AS_LOAD = "vk_dont_care_as_load";

    public static final class ValueChoice {
        public final String label;
        public final String value;

        public ValueChoice(String label, String value) {
            this.label = label;
            this.value = value;
        }
    }

    public static final class OptionSpec {
        public final String name;
        public final String displayLabel;
        public final String hint;
        public final List<ValueChoice> presets;

        public OptionSpec(String name, String displayLabel, String hint,
                List<ValueChoice> presets) {
            this.name = name;
            this.displayLabel = displayLabel;
            this.hint = hint;
            this.presets = Collections.unmodifiableList(presets);
        }
    }

    public static final class GpuPreset {
        public final String title;
        public final String subtitle;
        public final String glVendor;
        public final String glRenderer;
        public final String vkVendorId;
        public final String vkDeviceName;

        public GpuPreset(String title, String subtitle, String glVendor,
                String glRenderer, String vkVendorId, String vkDeviceName) {
            this.title = title;
            this.subtitle = subtitle;
            this.glVendor = glVendor;
            this.glRenderer = glRenderer;
            this.vkVendorId = vkVendorId;
            this.vkDeviceName = vkDeviceName;
        }

        public Map<String, String> toOptions() {
            Map<String, String> map = new LinkedHashMap<>();
            map.put(OPT_FORCE_GL_VENDOR, glVendor);
            map.put(OPT_FORCE_GL_RENDERER, glRenderer);
            map.put(OPT_FORCE_VK_VENDOR, vkVendorId);
            map.put(OPT_FORCE_VK_DEVICENAME, vkDeviceName);
            return map;
        }
    }

    private static final List<ValueChoice> BOOL_CHOICES = Arrays.asList(
            new ValueChoice("true", "true"),
            new ValueChoice("false", "false")
    );

    private static final List<ValueChoice> GL_VENDOR_CHOICES = Arrays.asList(
            new ValueChoice("Qualcomm (Adreno)", "Qualcomm"),
            new ValueChoice("ARM (Mali / Immortalis)", "ARM"),
            new ValueChoice("Samsung (Xclipse)", "Samsung Electronics Co., Ltd."),
            new ValueChoice("NVIDIA (Tegra)", "NVIDIA Corporation"),
            new ValueChoice("Imagination (PowerVR)", "Imagination Technologies"),
            new ValueChoice("AMD", "AMD"),
            new ValueChoice("Intel", "Intel")
    );

    private static final List<ValueChoice> GL_RENDERER_CHOICES = Arrays.asList(
            new ValueChoice("Adreno (TM) 830 (Snapdragon 8 Elite)", "Adreno (TM) 830"),
            new ValueChoice("Adreno (TM) 750 (Snapdragon 8 Gen 3)", "Adreno (TM) 750"),
            new ValueChoice("Adreno (TM) 740 (Snapdragon 8 Gen 2)", "Adreno (TM) 740"),
            new ValueChoice("Adreno (TM) 730 (Snapdragon 8 Gen 1)", "Adreno (TM) 730"),
            new ValueChoice("Adreno (TM) 660 (Snapdragon 888)", "Adreno (TM) 660"),
            new ValueChoice("Adreno (TM) 650 (Snapdragon 865)", "Adreno (TM) 650"),
            new ValueChoice("Adreno (TM) 640 (Snapdragon 855)", "Adreno (TM) 640"),
            new ValueChoice("Adreno (TM) 630 (Snapdragon 845)", "Adreno (TM) 630"),
            new ValueChoice("Immortalis-G720 (Dimensity 9300)", "Immortalis-G720"),
            new ValueChoice("Immortalis-G715 (Dimensity 9200)", "Immortalis-G715"),
            new ValueChoice("Mali-G710 (Dimensity 9000)", "Mali-G710"),
            new ValueChoice("Mali-G78 (Exynos 2100)", "Mali-G78"),
            new ValueChoice("Mali-G76 (Kirin 990)", "Mali-G76"),
            new ValueChoice("Samsung Xclipse 940 (Exynos 2400)", "Samsung Xclipse 940"),
            new ValueChoice("NVIDIA Tegra", "NVIDIA Tegra"),
            new ValueChoice("PowerVR Rogue GE8320", "PowerVR Rogue GE8320")
    );

    private static final List<ValueChoice> GLSL_VERSION_CHOICES = Arrays.asList(
            new ValueChoice("300 (OpenGL ES 3.0)", "300"),
            new ValueChoice("310 (OpenGL ES 3.1)", "310"),
            new ValueChoice("320 (OpenGL ES 3.2)", "320"),
            new ValueChoice("330 (OpenGL 3.3)", "330"),
            new ValueChoice("450 (OpenGL 4.5)", "450"),
            new ValueChoice("460 (OpenGL 4.6)", "460")
    );

    private static final List<ValueChoice> VK_VENDOR_CHOICES = Arrays.asList(
            new ValueChoice("Qualcomm (0x5143)", "0x5143"),
            new ValueChoice("ARM (0x13B5)", "0x13B5"),
            new ValueChoice("Samsung (0x144D)", "0x144D"),
            new ValueChoice("Imagination / PowerVR (0x1010)", "0x1010"),
            new ValueChoice("NVIDIA (0x10DE)", "0x10DE"),
            new ValueChoice("AMD (0x1002)", "0x1002"),
            new ValueChoice("Intel (0x8086)", "0x8086")
    );

    private static final List<ValueChoice> VK_DEVICENAME_CHOICES = Arrays.asList(
            new ValueChoice("Adreno (TM) 830 (Snapdragon 8 Elite)", "Adreno (TM) 830"),
            new ValueChoice("Adreno (TM) 750 (Snapdragon 8 Gen 3)", "Adreno (TM) 750"),
            new ValueChoice("Adreno (TM) 740 (Snapdragon 8 Gen 2)", "Adreno (TM) 740"),
            new ValueChoice("Adreno (TM) 730 (Snapdragon 8 Gen 1)", "Adreno (TM) 730"),
            new ValueChoice("Adreno (TM) 660 (Snapdragon 888)", "Adreno (TM) 660"),
            new ValueChoice("Adreno (TM) 650 (Snapdragon 865)", "Adreno (TM) 650"),
            new ValueChoice("Adreno (TM) 640 (Snapdragon 855)", "Adreno (TM) 640"),
            new ValueChoice("Adreno (TM) 630 (Snapdragon 845)", "Adreno (TM) 630"),
            new ValueChoice("Mali-G720-Immortalis MC12 (Dimensity 9300)", "Mali-G720-Immortalis MC12"),
            new ValueChoice("Mali-G715-Immortalis MC11 (Dimensity 9200)", "Mali-G715-Immortalis MC11"),
            new ValueChoice("Mali-G710 (Dimensity 9000)", "Mali-G710"),
            new ValueChoice("Mali-G78 (Exynos 2100)", "Mali-G78"),
            new ValueChoice("Mali-G76 (Kirin 990)", "Mali-G76"),
            new ValueChoice("Samsung Xclipse 940 (Exynos 2400)", "Samsung Xclipse 940"),
            new ValueChoice("NVIDIA Tegra X1", "NVIDIA Tegra X1"),
            new ValueChoice("PowerVR Rogue GE8320", "PowerVR Rogue GE8320")
    );

    private static final List<ValueChoice> VRAM_CHOICES = Arrays.asList(
            new ValueChoice("2048 MiB (2 GiB)", "2048"),
            new ValueChoice("4096 MiB (4 GiB)", "4096"),
            new ValueChoice("6144 MiB (6 GiB)", "6144"),
            new ValueChoice("8192 MiB (8 GiB)", "8192"),
            new ValueChoice("12288 MiB (12 GiB)", "12288")
    );

    private static final List<ValueChoice> VBLANK_CHOICES = Arrays.asList(
            new ValueChoice("0 — Never sync (VSync off)", "0"),
            new ValueChoice("1 — Application preference (default off)", "1"),
            new ValueChoice("2 — Application preference (default on)", "2"),
            new ValueChoice("3 — Always sync", "3")
    );

    public static final List<GpuPreset> GPU_PRESETS = Collections.unmodifiableList(Arrays.asList(
            new GpuPreset(
                    "Qualcomm Adreno 830",
                    "Snapdragon 8 Elite · GL + Vulkan (0x5143)",
                    "Qualcomm", "Adreno (TM) 830", "0x5143", "Adreno (TM) 830"),
            new GpuPreset(
                    "Qualcomm Adreno 750",
                    "Snapdragon 8 Gen 3 · GL + Vulkan (0x5143)",
                    "Qualcomm", "Adreno (TM) 750", "0x5143", "Adreno (TM) 750"),
            new GpuPreset(
                    "Qualcomm Adreno 740",
                    "Snapdragon 8 Gen 2 · GL + Vulkan (0x5143)",
                    "Qualcomm", "Adreno (TM) 740", "0x5143", "Adreno (TM) 740"),
            new GpuPreset(
                    "Qualcomm Adreno 730",
                    "Snapdragon 8 Gen 1 · GL + Vulkan (0x5143)",
                    "Qualcomm", "Adreno (TM) 730", "0x5143", "Adreno (TM) 730"),
            new GpuPreset(
                    "Qualcomm Adreno 660",
                    "Snapdragon 888 · GL + Vulkan (0x5143)",
                    "Qualcomm", "Adreno (TM) 660", "0x5143", "Adreno (TM) 660"),
            new GpuPreset(
                    "Qualcomm Adreno 650",
                    "Snapdragon 865 · GL + Vulkan (0x5143)",
                    "Qualcomm", "Adreno (TM) 650", "0x5143", "Adreno (TM) 650"),
            new GpuPreset(
                    "Qualcomm Adreno 640",
                    "Snapdragon 855 · GL + Vulkan (0x5143)",
                    "Qualcomm", "Adreno (TM) 640", "0x5143", "Adreno (TM) 640"),
            new GpuPreset(
                    "Qualcomm Adreno 630",
                    "Snapdragon 845 · GL + Vulkan (0x5143)",
                    "Qualcomm", "Adreno (TM) 630", "0x5143", "Adreno (TM) 630"),
            new GpuPreset(
                    "ARM Immortalis-G720 MC12",
                    "MediaTek Dimensity 9300 · GL + Vulkan (0x13B5)",
                    "ARM", "Immortalis-G720", "0x13B5", "Mali-G720-Immortalis MC12"),
            new GpuPreset(
                    "ARM Immortalis-G715 MC11",
                    "MediaTek Dimensity 9200 · GL + Vulkan (0x13B5)",
                    "ARM", "Immortalis-G715", "0x13B5", "Mali-G715-Immortalis MC11"),
            new GpuPreset(
                    "ARM Mali-G710 MC10",
                    "MediaTek Dimensity 9000 · GL + Vulkan (0x13B5)",
                    "ARM", "Mali-G710", "0x13B5", "Mali-G710"),
            new GpuPreset(
                    "ARM Mali-G78 MP14",
                    "Exynos 2100 · GL + Vulkan (0x13B5)",
                    "ARM", "Mali-G78", "0x13B5", "Mali-G78"),
            new GpuPreset(
                    "ARM Mali-G76 MP16",
                    "Kirin 990 · GL + Vulkan (0x13B5)",
                    "ARM", "Mali-G76", "0x13B5", "Mali-G76"),
            new GpuPreset(
                    "Samsung Xclipse 940",
                    "Exynos 2400 (RDNA 3) · GL + Vulkan (0x144D)",
                    "Samsung Electronics Co., Ltd.", "Samsung Xclipse 940",
                    "0x144D", "Samsung Xclipse 940"),
            new GpuPreset(
                    "NVIDIA Tegra X1",
                    "Shield / Tegra · GL + Vulkan (0x10DE)",
                    "NVIDIA Corporation", "NVIDIA Tegra", "0x10DE", "NVIDIA Tegra X1"),
            new GpuPreset(
                    "PowerVR Rogue GE8320",
                    "Imagination · GL + Vulkan (0x1010)",
                    "Imagination Technologies", "PowerVR Rogue GE8320",
                    "0x1010", "PowerVR Rogue GE8320")
    ));

    public static final List<OptionSpec> OPTION_SPECS = Collections.unmodifiableList(Arrays.asList(
            new OptionSpec(
                    OPT_FORCE_GL_VENDOR,
                    "force_gl_vendor (OpenGL vendor)",
                    "Overrides GL_VENDOR returned by glGetString(GL_VENDOR).",
                    GL_VENDOR_CHOICES),
            new OptionSpec(
                    OPT_FORCE_GL_RENDERER,
                    "force_gl_renderer (OpenGL renderer)",
                    "Overrides GL_RENDERER returned by glGetString(GL_RENDERER).",
                    GL_RENDERER_CHOICES),
            new OptionSpec(
                    OPT_FORCE_GLSL_VERSION,
                    "force_glsl_version (GLSL version)",
                    "Overrides default GLSL version for shaders without #version (integer, e.g. 320).",
                    GLSL_VERSION_CHOICES),
            new OptionSpec(
                    OPT_FORCE_VK_VENDOR,
                    "force_vk_vendor (Vulkan vendorID)",
                    "Overrides VkPhysicalDeviceProperties.vendorID (hex such as 0x5143 or decimal).",
                    VK_VENDOR_CHOICES),
            new OptionSpec(
                    OPT_FORCE_VK_DEVICENAME,
                    "force_vk_devicename (Vulkan deviceName)",
                    "Overrides VkPhysicalDeviceProperties.deviceName.",
                    VK_DEVICENAME_CHOICES),
            new OptionSpec(
                    OPT_MESA_EXTENSION_OVERRIDE,
                    "mesa_extension_override (GL extensions)",
                    "Space-separated list to enable (+GL_...) or hide (-GL_...) OpenGL extensions.",
                    Collections.emptyList()),
            new OptionSpec(
                    OPT_OVERRIDE_VRAM_SIZE,
                    "override_vram_size (VRAM size MiB)",
                    "Overrides advertised GPU memory size in MiB (-1 for driver default).",
                    VRAM_CHOICES),
            new OptionSpec(
                    OPT_TRANSCODE_ETC,
                    "transcode_etc (OpenGL ETC transcode)",
                    "Transcode ETC textures to DXTC when hardware ETC is unavailable.",
                    BOOL_CHOICES),
            new OptionSpec(
                    OPT_TRANSCODE_ASTC,
                    "transcode_astc (OpenGL ASTC transcode)",
                    "Transcode ASTC textures to DXTC when hardware ASTC is unavailable.",
                    BOOL_CHOICES),
            new OptionSpec(
                    OPT_VK_REQUIRE_ETC2,
                    "vk_require_etc2 (Vulkan ETC2)",
                    "Force Vulkan driver to advertise ETC2 compressed texture support.",
                    BOOL_CHOICES),
            new OptionSpec(
                    OPT_VK_REQUIRE_ASTC,
                    "vk_require_astc (Vulkan ASTC)",
                    "Force Vulkan driver to advertise ASTC compressed texture support.",
                    BOOL_CHOICES),
            new OptionSpec(
                    OPT_MESA_GLTHREAD,
                    "mesa_glthread (Threaded OpenGL)",
                    "Offload OpenGL API calls to a dedicated worker thread.",
                    BOOL_CHOICES),
            new OptionSpec(
                    OPT_VBLANK_MODE,
                    "vblank_mode (VSync policy)",
                    "Controls OpenGL swap interval / VSync behavior (0-3).",
                    VBLANK_CHOICES),
            new OptionSpec(
                    OPT_VK_DONT_CARE_AS_LOAD,
                    "vk_dont_care_as_load (Vulkan loadOp WA)",
                    "Treat VK_ATTACHMENT_LOAD_OP_DONT_CARE as LOAD_OP_LOAD.",
                    BOOL_CHOICES)
    ));

    private DriConfPresets() {
    }

    public static OptionSpec findOptionSpec(String optionName) {
        if (optionName == null) {
            return null;
        }
        for (OptionSpec spec : OPTION_SPECS) {
            if (spec.name.equals(optionName)) {
                return spec;
            }
        }
        return null;
    }
}
