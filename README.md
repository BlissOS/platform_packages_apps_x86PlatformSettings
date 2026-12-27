# x86 Platform Settings

A system app that brings x86 platform tunables into Android Settings. Made for [BlissOS](https://blissos.org/) first and foremost.

## Features

- **Graphics -> GalliumHUD**: Configure Mesa's built-in OpenGL ES performance overlay.
  - Choose specific target apps (filtered inside Mesa via `GALLIUM_HUD_APP`) or apply globally to all OpenGL ES apps.
  - Pick metrics (FPS, frame time, CPU load, thread busy, samples, primitives, device name) and switch between **stacked graphs**, **single merged graph**, or **compact text only** layouts.
  - Customize update period, opacity, text scale, rotation, and optional pane position/size.
  - Control and monitor `mesa_overlay_daemon` directly (shared with MesaOverlay for aggregate CPU load).
- **Graphics -> DRIConf**: Manage per-app Mesa OpenGL and Vulkan overrides in a single `/data/misc/mesa/drirc` file.
  - Pick installed apps (or custom package names), apply one-tap mobile GPU spoofing presets (Qualcomm Adreno, ARM Immortalis/Mali, Samsung Xclipse, NVIDIA Tegra, PowerVR), or edit individual `driconf` options with dropdown presets and custom values (`force_gl_vendor`, `force_gl_renderer`, `force_glsl_version`, `force_vk_vendor`, `force_vk_devicename`, and custom Mesa options).
  - Import and export standard Mesa `drirc` XML files.

> [!NOTE]
> For Vulkan games, use [Mesa Overlay](https://github.com/BlissOS/platform_packages_apps_MesaOverlay) under Developer options.

- **Inputs**:
  - Shortcut to open **Inputctl**.
  - **Surface Touchscreen (IPTS)** (shown on Surface builds with `iptsd-runner`): inspect detected `ipts`/`ithc` kernel driver and `/dev/hidraw*` node, manage and restart `iptsd-runner`, toggle reload-on-resume, and run guided hands-free touch calibration (`iptsd-calibrate`) with automatic profile installation to `/data/vendor/iptsd.d/`.
  - **Force mouse click as touch** (`force_mouse_as_touch`) toggle.
- **Media -> c2.ffmpeg**: Tune the `c2.ffmpeg` Codec2 decoders (not legacy `OMX.ffmpeg`).
  - Toggle VA-API hardware acceleration, DRM-PRIME zero-copy output, fast decoding, decoder thread count, output pixel format, deinterlacing modes, and FFmpeg log level.
  - Adjust global/audio/video Codec2 component ranks and restart `mediaserver` to apply rank changes.
- **Media -> c2.android**: Configure RGB output formats (`RGBA_8888`, `RGBX_8888`, `BGRA_8888`, `RGB_565`, or `YUV_420`) for Android's built-in software video decoders, with optional force-override mode (`media.c2.prefer_rgb_format` / `media.c2.force_rgb_format`).

## Current Limitations

- **Buffer Age Artefacts**: While GalliumHUD is active, Mesa cannot accurately track `EGL_EXT_buffer_age`, which may cause flickering in some apps. Restrict the HUD to specific apps or disable it if you see artefacts.

## Integration

- Sync this repo to `packages/apps/x86PlatformSettings`.
- Add `X86PlatformSettings` to your `PRODUCT_PACKAGES`:
```make
# x86 Platform Settings
PRODUCT_PACKAGES += \
    X86PlatformSettings
```
- The app installs to `/system_ext/priv-app/X86PlatformSettings`, along with its privapp permissions allowlist and `/system_ext/etc/init/init.x86_platform.rc`.
- Required platform support:
  - **Mesa (`external/mesa`)**:
    - [util: Support split Android properties in os_get_option()](https://github.com/android-generic/external_mesa/commit/b14bf42d23ef1f9625eddb005cd568ab3873f11d)
    - [util: Do not let a property miss invalidate a returned option](https://github.com/android-generic/external_mesa/commit/59395d77ebe99c4eea8770f1d5c113282fe6a89f)
    - [vulkan/overlay: Implement CPU load gathering and task CPU tracking](https://github.com/android-generic/external_mesa/commit/de9a667bed63449dd232f405c71060182ee8352c)
    - [vulkan/overlay: Harden mesa_overlay_daemon socket handling](https://github.com/android-generic/external_mesa/commit/924899b4a5b538e663984a4b99c8bb344be1e22f)
    - [gallium/hud: Query mesa_overlay_daemon for CPU stats on Android](https://github.com/android-generic/external_mesa/commit/8b5a5b7baae36c95dc778021c1605075dd509cbf)
    - [gallium/hud: Add GALLIUM_HUD_APP filter on Android and fix dev layout](https://github.com/android-generic/external_mesa/commit/d859276755c50eb39a85734d102238d204500f90)
  - **stagefright-plugins (`external/stagefright-plugins`)**:
    - [codec2: Expose vendor.ffmpeg-codec2.* properties with legacy fallbacks](https://github.com/android-generic/external_stagefright-plugins/commit/a326bc9eb866d2bc743be341c22e8e0e20ae191e)
  - **SEPolicy (`device/generic/common/sepolicy`)**:
    - [sepolicy: Add property contexts and rules for X86PlatformSettings](https://github.com/BlissRoms-x86/device_generic_common/commit/e181998af8d0a92da53b8235c8cfacaf8e7b65df)

## License

This is an open-source project by BlissLabs (https://blisslabs.org), released and protected under the [Apache License 2.0](http://www.apache.org/licenses/LICENSE-2.0.html).

Copyright © 2026 BlissLabs.
