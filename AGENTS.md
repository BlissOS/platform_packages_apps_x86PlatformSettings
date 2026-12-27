# AI Agent Guidelines for x86 Platform Settings

Read this before changing the app or its platform counterparts (`external/mesa`,
`external/stagefright-plugins`, `device/generic/common/sepolicy`, `vendor/bliss`).

## Project context

- **x86 Platform Settings** is a privileged Android system app for BlissOS 15
  (Android 12L, x86/x86_64) and Android-x86 derivatives. It surfaces x86
  platform tunables organized under expandable category hubs:
  - **Graphics** (`GraphicsFragment`) -> **GalliumHUD** (`GalliumHudFragment`) and **DRIConf** (`DriConfFragment` -> `DriConfAppFragment`)
  - **Inputs** (`InputsFragment`: Inputctl launcher, conditional `IptsTouchscreenFragment` on Surface builds, and pointer toggle)
  - **Media** (`MediaFragment`) -> **c2.ffmpeg** (`C2FfmpegFragment`) and **c2.android** (`C2AndroidFragment`)
- Keep the app a thin front end onto platform properties and `Settings.System`.
  Do not add persistent background services to watch foreground apps; do
  filtering inside the platform component (as with `GALLIUM_HUD_APP` in Mesa).
- Match the native Settings look of **MesaOverlay** (`packages/apps/MesaOverlay`)
  and **Inputctl** (`vendor/blisslabs/apps/Inputctl`): `Theme.Settings` over
  `Theme.DeviceDefault.DayNight`, plain `PreferenceFragmentCompat`, no Material
  Components.

## Verified platform constraints

### 1. Property values are capped at 91 bytes; property names are not capped at 31

- Android 8.0+ (property service protocol v2, `ro.property_service.version=2`,
  `SystemProperties.PROP_NAME_MAX = Integer.MAX_VALUE`, `IsLegalPropertyName()`
  in `system/core/init/util.cpp`) removed the old 31-byte property name limit.
  Both `SystemProperties.set()` and the `setprop` binary support long names.
- Mesa's `os_get_android_option()` (`external/mesa/src/util/os_misc.c`) uses
  `PROPERTY_KEY_MAX = 128` (127 usable bytes). `MesaOptions` enforces that same
  127-byte bound.
- **Property values** for non-`ro.` properties ARE capped at 91 usable bytes
  (`PROP_VALUE_MAX = 92` including NUL). That is why:
  - `MesaOptions` splits long `GALLIUM_HUD` and `GALLIUM_HUD_APP` values across
    `.001`, `.002`, ... chunks (up to 4095 bytes).
  - Unbounded user lists (such as GalliumHUD's selected target package names)
    MUST be stored in **device-protected `SharedPreferences`**
    (`context.createDeviceProtectedStorageContext().getSharedPreferences(...)`)
    rather than a single `persist.vendor.x86.*` property, so Direct Boot
    (`LOCKED_BOOT_COMPLETED`) can read them and arbitrarily many packages fit.
- Split-chunk rules:
  - Mesa stops concatenating at the first empty/unset index and falls back to
    the plain property only when `.001` is unset.
  - Always leave exactly one representation (either plain OR `.001..N`), clear
    trailing chunks when shortening a chunked value (`clearChunksFrom`), and
    always format chunk suffixes with `Locale.US`.

### 2. Empty properties behave as unset in C++ getters

- Both `android::base::GetProperty(key, default)` (`system/libbase/properties.cpp:130`)
  and libcutils `property_get(key, buf, default)` (`system/core/libcutils/properties.cpp:87`)
  return `default` when a property exists with an empty `""` value, and
  `GetBoolProperty` / `GetIntProperty` / `GetUintProperty` likewise return
  their default on empty values.
- Clearing a `vendor.*` override to `""` therefore cleanly falls through to any
  `debug.*` / `persist.ffmpeg-codec2.*` baseline set by `init.sh`, and then to
  the compiled-in default.

### 3. Never publish defaults the user did not choose

- `PropStore.mirror()` writes a live property **only** when `PropStore.has()`
  is true. Defaults and `init.sh` baselines are used for **display** only (via
  `MediaConfig.effective*()` and `GalliumHudFragment.restoreState()`).
- Every preference in XML MUST declare `android:persistent="false"` so
  androidx's default `SharedPreferences` never drifts out of sync with
  `PropStore`, `Settings.System`, or `HudConfig`'s explicit device-protected
  preferences.

### 4. `SystemProperties.set` throws on failure

- Always write properties through `PropStore.setLive()` (which returns
  `boolean`) or `MesaOptions.set()` / `clear()`. Never call
  `SystemProperties.set()` directly from UI code.

### 5. Unsigned 32-bit Codec2 ranks (lower wins)

- `MediaCodecList` sorts ascending on `rank` (`0` beats stock `c2.android.*`
  rank `1` and legacy OMX ranks `8`/`512`; `1024` yields to built-ins;
  `4294967295` / `0xFFFFFFFF` disables `c2.ffmpeg`).
- Always parse and format ranks as **unsigned** 32-bit integers
  (`PropStore.parseUnsignedInt`, `PropStore.getUnsignedInt`,
  `PropStore.setUnsignedInt`, `Integer.toUnsignedString`). Signed `parseInt` /
  `decode` / `Integer.toString` break `4294967295` (`0xFFFFFFFF`).

### 6. SELinux: declare types, contexts, writers, AND readers

- `system_public_prop(...)` ONLY declares the type and exempts it from Treble
  `neverallow` — it does **not** grant `get_prop` to any domain!
- Every consumer domain must be explicitly granted `get_prop`:
  - Mesa consumers: `appdomain`, `bootanim`, `hal_graphics_composer_server`,
    `surfaceflinger`, `system_server`
  - Media consumers: `hal_codec2_server`, `hal_omx_server`, `mediaextractor`,
    `mediaserver`, `vendor_init`
- Never add non-privileged permissions (such as `QUERY_ALL_PACKAGES`, which has
  `protectionLevel="normal"`) to `privapp-permissions-x86platformsettings.xml`.
- Always end `.te` and `property_contexts` files with a trailing newline.

### 7. Init `.rc` auto-loading paths

- `system/core/init/parser.cpp` (`ParseConfigDir`) only loads regular files
  directly inside `/system/etc/init`, `/system_ext/etc/init`, `/vendor/etc/init`,
  `/odm/etc/init`, and `/product/etc/init` — it skips subdirectories like `hw/`
  unless explicitly `import`ed.
- `init.x86_platform.rc` is therefore installed to `/system_ext/etc/init/` via
  `prebuilt_etc` in `Android.bp` (`sub_dir: "init"`, `system_ext_specific: true`).

### 8. GalliumHUD, Dual-Panel Launch, & FFmpeg specifics

- **Per-app GalliumHUD filtering (`GALLIUM_HUD_APP`)**:
  - On Android, `util_get_process_name()` (`__progname`) returns
    `"app_process64"`, NOT the package name. `hud_matches_target_app()` in
    `external/mesa/src/gallium/auxiliary/hud/hud_context.c` reads
    `/proc/self/cmdline` (`argv[0]`) directly and matches exact `<pkg>` or
    `<pkg>:<subprocess>` against comma-separated entries in `GALLIUM_HUD_APP`.
  - In per-app mode, `HudConfig.apply(context)` MUST write `GALLIUM_HUD_APP`
    **before** `GALLIUM_HUD`, and MUST clear both if no target apps are
    selected so the HUD never leaks globally.
- **Graph layouts**: `split` (`,` stacked panes), `merged` (`+` single pane),
  and `simple` (`simple,` text-only prefix with `,`-separated counters so each
  pane keeps its own unit formatting). `dev` attaches via `+dev` to the final
  graph pane.
- `GALLIUM_HUD_PERIOD` is parsed in seconds by `atof()` (`Locale.US` decimal).
- `GALLIUM_HUD_ROTATION` must be a multiple of 90 (`HudConfig.snapRotation()`).
- **Dual-panel Inputctl launch**: `InputSettings.inputctlIntent()` intentionally
  omits `Intent.FLAG_ACTIVITY_NEW_TASK` and `InputsFragment` launches it from
  `requireActivity().startActivity(...)` so Android 12L's
  `ActivityStarter.canEmbedActivity()` embeds `InputctlActivity` in Settings'
  right-pane `TaskFragment` rather than opening a separate full-screen task.
- `deinterlace_vaapi=mode=...` in `external/ffmpeg/libavfilter/vf_deinterlace_vaapi.c`
  accepts: `default`, `bob`, `weave`, `motion_adaptive`, `motion_compensated`
  (NOT `yadif` modes).
- Restarting `mediaserver` requires `ctl.restart=media` (`service media` in
  `frameworks/av/media/mediaserver/mediaserver.rc`).
- **`c2.android` RGB output (`media.c2.{prefer,force}_rgb_format`)**:
  - Read in `CCodec::configure()` (applies next stream) and
    `Codec2InfoBuilder::addSupportedColorFormats()` (cached in `mediaserver`,
    except `RGBX_8888` which remains internal).
  - Precedence: `media.c2.force_rgb_format > media.c2.force_rgba8888 >
    media.c2.prefer_rgb_format > media.c2.prefer_rgba8888`.
  - `device/generic/common/init.sh` sets a per-GPU baseline on
    `media.c2.prefer_rgb_format` at boot. Keep `persist.vendor.x86.c2_*`
    strictly presence-gated so untouched systems preserve `init.sh`, and write
    `"YUV_420"` explicitly when the user selects YUV so it overrides `init.sh`.
- **DRIConf (`/data/misc/mesa/drirc`)**:
  - `external/mesa/src/util/xmlconfig.c` resolves `/proc/self/cmdline` fresh
    per call on Android (matching `<pkg>` and `<pkg>:<subprocess>`) because
    Bionic's `getprogname()` returns `"app_process64"` for Zygote-forked apps.
  - Precedence on Android is `/vendor/etc/drirc` -> `/data/vendor/drirc.d/` ->
    `/data/misc/mesa/drirc` (highest priority). Storing the user file under
    `/data/misc/mesa` with `mesa_drirc_file` (`core_data_file_type`) lets
    `system_app` write it atomically (`0644`) while `appdomain -isolated_app`,
    `bootanim`, `surfaceflinger`, and `system_server` read it cleanly under
    Treble SELinux.
  - `force_vk_vendor` is wired across `anv`, `hasvk`, `radv`, `nvk`, `venus`,
    and `lavapipe` alongside `force_vk_devicename`.
- **Surface IPTS touchscreen (`IptsCalibrationActivity`)**:
  - Stopping `iptsd-runner` destroys its virtual `uinput` touchscreen, causing
    Android to broadcast `CONFIG_TOUCHSCREEN` (`-touch`). Both `MainActivity`
    and `IptsCalibrationActivity` MUST declare `touchscreen` in
    `android:configChanges`, and calibration runs in its own full-screen task
    (`IptsCalibrationActivity`) so dual-pane `Settings` recreating on `-touch`
    cannot tear down calibration or steal Volume Down key focus.
  - Configurable calibration duration is persisted in
    `persist.vendor.x86.iptsd_calib_timeout` and mirrored to
    `vendor.iptsd.calib.timeout` by `init.x86_platform.rc`. Android init's
    `ctl.stop` sends `SIGKILL` (bypassing `Calibrate::on_stop()`), so normal
    completion relies on `iptsd-calibrate`'s own `SIGALRM` timer and early
    stop signals `SIGTERM` gracefully via `persist.vendor.x86.iptsd_calib_stop`
    -> `vendor.iptsd.calib.stop` matching `vendor.iptsd.calib.seq`.
- The aggregate `cpu` counter connects to `mesa_overlay_daemon`
  (`@mesa_overlay_stat`), owned by MesaOverlay. Do not duplicate its init
  service definition; start/stop it via `CpuReader` (`ctl.start` / `ctl.stop`
  `mesa_overlay_daemon`, using `ctl_mesa_overlay_daemon_prop`).

## Architecture

Keep property knowledge strictly out of UI fragments:

- `helpers/LiveProps.java` — live property names (`OPT_HUD`, `OPT_HUD_APP`,
  `FF_*`), legacy `init.sh` fallback names, compiled-in defaults, and restart
  metadata.
- `helpers/PropStore.java` — durable storage (`persist.vendor.x86.*`), key
  lists (`HUD_KEYS`, `MEDIA_KEYS`, `OWNED_KEYS`), unsigned int helpers, and
  guarded writes.
- `helpers/MesaOptions.java` — reproduces `os_get_android_option()` including
  prefix precedence, 127-byte key bound, and `.001..N` chunking with tail
  cleanup.
- `helpers/HudConfig.java` — builds `GALLIUM_HUD` (`split`/`merged`/`simple`),
  stores target apps in device-protected `SharedPreferences`, and publishes
  `GALLIUM_HUD_APP` + `GALLIUM_HUD` + scalar Mesa options.
- `helpers/DriConfManager.java` & `helpers/DriConfPresets.java` — single-file
  `/data/misc/mesa/drirc` XML serializer/parser, atomic `0644` writer,
  import/export support, and curated mobile GPU spoof presets + upstream Mesa
  `driconf` option specs.
- `helpers/MediaConfig.java` — resolves effective display values, mirrors
  `c2.ffmpeg` and `c2.android` properties, and restarts `service media`.
- `helpers/InputSettings.java` — `Settings.System.FORCE_MOUSE_AS_TOUCH` and
  same-task Inputctl launch intent.
- `helpers/IptsManager.java` — `iptsd-runner` / `iptsd-calibrate` status,
  hardware discovery, service control (`ctl_iptsd_prop`), reload-on-resume
  toggle (written via `persist.vendor.x86.iptsd_reload_resume` and mirrored by
  `init.x86_platform.rc` to `persist.vendor.iptsd.reload_on_resume` because
  Treble `compatible_property_only` forbids `coredomain` from setting
  `vendor_property_type`), `vendor.iptsd.calib.seq` run tracking, and
  calibration profile math (keeping `/data/vendor/iptsd.d/` strictly in the
  vendor `iptsd` domain).
- `helpers/CpuReader.java` — starts, stops, and queries `mesa_overlay_daemon`.
- `fragments/` — UI wiring only (`X86PlatformMainFragment`, `GraphicsFragment`,
  `GalliumHudFragment`, `DriConfFragment`, `DriConfAppFragment`,
  `InputsFragment`, `IptsTouchscreenFragment`, `MediaFragment`,
  `C2FfmpegFragment`, `C2AndroidFragment`).

## UI conventions

- `Theme.Settings`, `PreferenceFragmentCompat`, no Material Components.
- Material Symbols Outlined vectors (`viewportWidth/Height="960"`,
  `android:fillColor="#FF000000"`, `android:tint="?android:attr/colorControlNormal"`).
  Raw SVG paths from Google Fonts use `viewBox="0 -960 960 960"`, so ALWAYS
  wrap negative-Y paths in `<group android:translateY="960">` (or shift Y by
  `+960`), otherwise icons draw off-canvas and render invisible! Multi-color
  brand logos (`ic_mesa_logo.xml`) omit `android:tint`.
- `EditTextPreference` in `androidx.preference` ignores `android:inputType` in
  XML; configure numeric input via `setOnBindEditTextListener(...)` in Java.
- Keep `res/values/` and `res/values-vi/` at 100% parity (strings, plurals,
  and `*_entries` arrays).

## Verification

Before finishing any change:

1. Build `X86PlatformSettings`, `android.hardware.media.c2@1.2-ffmpeg-service`,
   and SELinux policy (`precompiled_sepolicy`, `sepolicy_tests`).
2. Verify `init.x86_platform.rc` with `host_init_verifier`.
3. Syntax-check any `external/mesa` edits (`hud_context.c`, `hud_cpu.c`) using
   the exact flags from
   `out/target/product/x86_64/obj/AOSPEXT/MESA3D/build/compile_commands.json`.
4. Verify English/Vietnamese string, plural, and array parity.
5. Inspect the built APK with `aapt2 dump` and confirm all vector drawables,
   XML screens, arrays, plurals, and manifest attributes.

## Git commit rules

Follow **Linux Kernel commit style**, matching MesaOverlay's `AGENTS.md`:

1. First line: `component: short summary`
2. Blank line
3. Body explaining problem, rationale, and implementation, wrapped at 72 chars
4. Blank line
5. `Assisted-by: <Agent Name>` trailer when an agent assisted
6. `Signed-off-by: Your Name <email>` at the very bottom

Commit signing (`-S`) is enabled by default; prepare clean squashed commits
without fixup trails.
