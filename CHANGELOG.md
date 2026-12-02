# Changelog

English | [Русский](CHANGELOG.ru.md) | [README](README.md)

## 1.0.0-beta6

**Passion machines prepared with beta5 keep starting as in beta5; they do not need a rebuild.** The new guest content of the Passion QNX cluster — the SMEM v12 image with its WONCE pointer, the OSM frequency tables derived from the TrustZone image, the unused firmware memory ranges returned to the guest, the startupmgr patches, the QNET relay and the QNX startup script in the boot image — is prepared only into machines that are built anew. The launcher takes the QNX image roles of a Passion machine from the machine's own metadata: `wonce.img` and `apss-hm.img` are required, checked and mapped as RAM windows only when the machine carries them. A beta5 machine carries neither, so its fifteen QNX images stay valid and it maps no window; metadata that names an unknown role or lacks a required one still stops with `QNX_LAYOUT`.

To get the new cluster work, run `voyemu fetch passion-11-russian-20260403-2.1.4.80` with the OTA again: the profile now imports `tz.mbn` from it, and `fetch` and `build` accept exactly the originals the profile declares, six for Passion. Then run `voyemu build passion-11-russian-20260403-2.1.4.80` again. A machine built again is a new directory under `machines/`: `build` writes a new machine and does not read the earlier one, and the installed applications, files and settings of the earlier Passion machine stay in its own directory; see `docs/how/profiles-machines.md`.

Beta6 adds the QNX instrument cluster of the Passion profile, build targets for x86 hosts, the host microphone on request and the limits of the Android UI observer.

### Hosts

- The Passion, Free 7.3.1, Free RC1 and Free 6.11.1 profiles declare the `arm` and `x86` build targets. On a host with an x86_64 processor `deps` and `build` take `x86`, and `--target` selects either target; the pinned Android Emulator boots only an Android guest with the ABI of the host processor, so an arm64 multimedia does not run on an x64 host. The QNX guest stays arm64 and runs in software emulation on an x64 host; see `docs/how/guests.md` and the build targets of `docs/how/preparation.md`.
- Linux and Windows x64: the QNX cluster of Free 6.11.1 and 7.3.1 no longer hangs at its IPL under software emulation. The IPL of the OEM hypervisor image read a boot timestamp counter that the QNX engine does not map to the guest, which raised an external abort; the console adaptation of the image now reads that counter as zero.
- Linux and Windows: a umask of 0002 no longer keeps the QNX cluster paused. The owned QEMU created its QMP socket group-writable, which the session rejects; the launcher now removes the group and other write bits from its umask at start.

### Profiles

- Passion: the QNX instrument cluster is prepared for machines that are built anew. The cluster gets its QNET relay, an SMEM v12 image with its WONCE pointer, RAM windows in place of the dead firmware carveouts and the TrustZone-programmed registers, and the OSM tables generated from the imported `tz.mbn`; the guest relay acknowledges vehicle revisions, and the QNX engines of the three hosts carry the `voyemu-ram-window`. Machines prepared with beta5 keep starting as in beta5.
- Free 6.11.1 and 7.3.1: the QNX cluster plays the OEM startup sequence of the active theme again. The settings service, the theme manager and hmimgr start in the OEM order behind readiness gates, the graphics units get the OEM environment and arguments, the welcome animation starts, and the virtual MCU keeps the confirmed settings in the QNX userdata between cold boots. Machines prepared with beta5 keep starting without a rebuild.
- Free RC1: `capture.json` names the RC1 profile and no longer lists the rescue-partition theme tree or the Baidu navigation package of the Chinese firmware. Every Free 8155 manifest declares the qconn cluster capture at `172.16.100.22:8000`, so `fetch --source=adb` can capture the cluster of Free 7.3.1 and RC1, and `fetch` captures the declared cluster of a profile that has none.
- OEM cloud services: Voyemu imitates no server of the vehicle maker and supplies no account; the OEM cloud applications run unchanged and show their own offline screens. See `docs/how/cloud.md`.
- TBox stand-in: the telematics unit (TBox) is a separate unit of the vehicle and is not emulated. On the Free Android 11 profiles a stand-in registers its service `dls_tbox_service` only to stop the OEM applications looking for it five times a second; the stand-in reports no TBox connection.

### Preparation

- Passion, Free 7.3.1, RC1 and 6.11.1: the `x86` build target prepares the multimedia from the x86_64 system image with the `qinggan-11` x86_64 development kernel, and the ARM OEM apps of Vehicle, Video, 7.3.1 and RC1 run through the translated ARM runtime that preparation packages.
- The display geometry of the Android readiness check comes from the profile, and the x86_64 Java preparation keeps both legacy HOME activities (PR #7, Ivan Zuev).
- On Free 6.11.1 and 7.3.1 the wallpaper step repeats as a whole after the guest adbd restarts, so that a factory build no longer stops with code `4` when ADB disconnects while the wallpaper is applied. The fix is not yet confirmed on a macOS build.
- Android UI observer: the view bridge is installed on Free 6.11.1 and a declared component that preparation does not use fails with `PREPARATION_COMPONENT_UNUSED`; view dump keys with spaces parse and a malformed dump fails at once. The observer reports the stacking, visibility, type and layer of the windows and drops covered nodes as tap targets. A rejected read names its reason, the view server of a halted observer is released, every read of the view server ends by its deadline, and an observation is fenced by the windows of its displays while windows without a surface stay out of the fence. A check script for a combined cold media session of the Free 7.3.1 machine is added.

### API

- `start --microphone=yes` and `session.start` with `microphone: true` give Android the host microphone for one session; without the request the emulator opens no recording device of the host, and the request is never stored in the machine or its launch specification.

### For developers

- The native Android components are pinned by output ABI (`android-native-b18bce96`), the Java helper with the legacy activity resume policy (`java-helper-93c835b0`), the QNX guest modules (`qnx-guest-cdf55854`; the set of the startup sequence, `qnx-guest-6b8d4811`, is superseded by the one set that is built from this release) and the guest Java code with the observer fixes (`android-java-b58d35a7`); the x86_64 development kernels `kernel-qinggan-11-x86_64-489741ea` and `kernel-passion-x86_64-1de287fe` are pinned.
- Not in this release: the single Android boot in preparation, and the move of the kernel and QNX engine pins into `src/app/toolchain.json` (`developmentKernels`, `qnxEngines`); these branches were not stabilized on the integrated sources.

### Known limitations

- The QNX instrument cluster of the Passion profile is new; its acceptance on macOS (37 then 64 km/h, the acknowledgement, a clean stop and a cold restart) is not yet confirmed on a build of this release.
- Android UI observations are cut at their limits and then reported as partial: a window dump above 3 MiB keeps its leading complete lines (`dump_limit`), a screen keeps at most 64 windows and `12000` nodes (`window_limit`, `node_limit`), and windows without a surface are not fenced.
- Voyemu does not support real calls.
- Free 6.0.3 has no `x86` build target.

### Known issues

- On Free 6.11.1 and 7.3.1 the OEM startup sequence of the cluster is verified by the startup test of the guest runtime; a cold boot on a running x64 host is not yet confirmed.
- Free 7.3.1: continuous video playback, photo display and DVR preview are not yet consistently verified in a combined cold session. The Android UI observer can reject the current UI tree with `TREE_REJECTED`, leaving the application state unconfirmed.
- On Free 6.11.1 and 7.3.1, the view server release, the per-read deadline and the display fence of the Android UI observer are not yet confirmed on a running machine.

## 1.0.0-beta5 — 2026-12-01

Beta5 installs every part of Voyemu that is built in CI the same way on macOS, Linux and Windows. The launcher no longer builds anything on the user's machine. On Free 6.0.3, the QNX cluster plays the OEM startup sequence again.

### Installation

- `deps`, `fetch` and `build` install the Java runtime, the e2fsprogs helpers, the QNX guest modules, the QNX cluster engine, the development kernels and Voyemu's own Android components through one installer. Every asset is checked against its pinned SHA-256 and kept in one cache, `.local/toolchains/downloads/assets`.
- Offline, an asset that is already cached is used; without it, the command stops with `DOWNLOAD_OFFLINE`. An asset that is not published yet stops it with `ASSET_MISSING`. The launcher no longer falls back to building such an asset on the host.
- Preparation takes the compiled Java code and the linked resources of Voyemu's own Android components from the CI-built `android-java` asset; it no longer needs a JDK or aapt2 on the host. The `--jdk` option is removed.
- `deps` no longer installs CMake and Ninja from the Android SDK. Existing installations keep working without a reinstall.
- On Windows, the QNX cluster engine is installed only from its release asset, as on macOS and Linux.
- Every third-party download whose license allows redistribution now comes from one byte-for-byte mirror in voyemu-deps with its original SHA-256. Android SDK packages and system images stay on dl.google.com under the Android SDK License Agreement. Every pinned download in CI and in the launcher retries server errors, such as HTTP 618 from GitHub.

### Network

- Without `--network=yes`, the Android guest no longer reaches the internet through the network that the emulator provides on its own; OEM cloud applications show the same offline state on every host.

### Profiles

- Passion: the native `hab-socket` component is now built in CI, so a clean Passion 2.1.4.80 multimedia build works.
- Passion: the HAB channel handles of Voyemu no longer overlap the channel ids of the OEM HAB driver, in both the multimedia `libuhab` and the QNX cluster.
- Free 6.11.1 and 7.3.1: the rear-screen app (ThirdScreen) shows its overlays on the rear display.
- Free 6.0.3: the QNX cluster plays the OEM startup sequence of the active theme on cold boot again. The cluster graphics processes start with the OEM initial arguments after the OEM settings, HMI and theme services are ready, and the virtual MCU keeps confirmed OEM settings in the QNX userdata across cold boots.

### Preparation

- When the configured HOME is not declared, machine preparation reports the shape and size of the HOME activity query answer.
- Free 6.0.3: preparation no longer stops with `FRAMEWORK_BRIDGE_SEMANTICS` while building the framework with the view bridge. The bridge strings push some framework strings past index 65535, and the wider string load that this needs is now accepted as unchanged.

### For developers

- `VOYEMU_LOCAL_ASSETS` lets the launcher use a locally built asset before its release is published; see `docs/dev/ci.md`.

### Known limitations

- The QNX instrument cluster is currently unavailable in the Passion profile.
- Android UI observations can be incomplete.
- Voyemu does not support real calls, host microphone input or OEM cloud services.

### Known issues

- On Free 6.11.1 and 7.3.1, the QNX cluster starts its graphics processes without waiting for the OEM settings, HMI and theme services and keeps no settings between boots, so the OEM startup sequence may be skipped.
- On Free 6.11.1 and 7.3.1, a factory build can exit with code `4` if ADB disconnects while applying the Android wallpaper. A reliable fix has yet to be confirmed.
- Free 7.3.1: continuous video playback, photo display and DVR preview are not yet consistently verified in a combined cold session. The Android UI observer can reject the current UI tree with `TREE_REJECTED`, leaving the application state unconfirmed.
- After the Android UI observer overruns its deadline, the guest ViewServer can stay running; later `session.ui` reads, selector taps and selector screenshots fail with `TREE_REJECTED` until the multimedia restarts.

## 1.0.0-beta4 — 2026-11-30

Beta4 makes the launcher behave the same on macOS, Linux and Windows in more places and removes the system libraries it needed on Linux. Android sessions keep the HOME screen that the machine holds.

### Hosts

- HTTPS downloads and the connection to the Android emulator use the same curl with Mbed TLS on every host. Voyemu trusts the root certificates of the system: the Windows certificate store, the macOS keychain or the CA bundle of the Linux distribution. On Linux, Voyemu no longer needs the system libcurl or OpenSSL `libcrypto`.
- Voyemu takes a proxy from the `https_proxy`, `all_proxy` and `no_proxy` environment variables on every host. On Windows, the system proxy settings no longer apply.
- Machine state files, API admission records and provider requests are locked and written the same way on every host.

### Android

- A session starts the HOME activity that the machine holds. Preparation sets the HOME of the firmware; when you select another HOME in Android, later sessions start that one.
- Stopping a session waits for the Android emulator to exit; the first `stop` on Linux no longer ends with `ANDROID_STOP_TIMEOUT_UNKNOWN`.
- A warm Android reboot no longer reports readiness from the previous boot.
- `multimedia.usb.attach` keeps the result of a completed plug when the guest volume check does not fit into the request deadline; on Windows, the first attach of a drive no longer fails with `ANDROID_STARTUP_DEADLINE`.
- `session.ui` reads every Android observation from the attached-window tree and reports more view properties, such as text selection, checked and scrollable state, drawables and colours.

### Profiles

- Free 6.11.1: the Android UI observer works on the ARM and x86_64 targets.
- Passion: Voyemu imports flat OTA payloads and unpacked firmware updates.

### Preparation

- A machine can be prepared directly on another disk and still be checked after it is moved.

### Known limitations

- The QNX instrument cluster is currently unavailable in the Passion profile.
- Android UI observations can be incomplete.
- Voyemu does not support real calls, host microphone input or OEM cloud services.

### Known issues

- On Free 6.0.3 (`free-09-chinese-20260106-6.0.3`), the QNX cluster shows the wrong startup animation.
- On Free 6.11.1 and 7.3.1, a factory build can exit with code `4` if ADB disconnects while applying the Android wallpaper. A reliable fix has yet to be confirmed.
- On Free 6.11.1 and 7.3.1, the rear-screen app (ThirdScreen) may crash if SELinux denies a write to the Android property `qinggan.thirdscreen.standby`.
- Free 7.3.1: continuous video playback, photo display and DVR preview are not yet consistently verified in a combined cold session. The Android UI observer can reject the current UI tree with `TREE_REJECTED`, leaving the application state unconfirmed.
- A clean Passion 2.1.4.80 multimedia build fails because the release lacks the native `hab-socket` component.

## 1.0.0-beta3 — 2026-11-25

### Command line

- Voyemu automatically registers the Android emulator with ADB at startup. It appears in `adb devices` without a manual `adb connect` and disappears when the machine stops.

### Known limitations

- The QNX instrument cluster is currently unavailable in the Passion profile.
- Android UI observations can be incomplete.
- Voyemu does not support real calls, host microphone input or OEM cloud services.

### Known issues

- On Free 6.0.3 (`free-09-chinese-20260106-6.0.3`), the QNX cluster shows the wrong startup animation.
- On Free 6.11.1 and 7.3.1, a factory build can exit with code `4` if ADB disconnects while applying the Android wallpaper. A reliable fix has yet to be confirmed.
- On Free 6.11.1 and 7.3.1, the rear-screen app (ThirdScreen) may crash if SELinux denies a write to the Android property `qinggan.thirdscreen.standby`.
- Free 7.3.1: continuous video playback, photo display and DVR preview are not yet consistently verified in a combined cold session. The Android UI observer can reject the current UI tree with `TREE_REJECTED`, leaving the application state unconfirmed.
- A clean Passion 2.1.4.80 multimedia build fails because the release lacks the native `hab-socket` component.

## 1.0.0-beta2 — 2026-11-23

Beta2 adds the experimental Free Sport+ RC1 profile and a virtual USB drive with test music, videos and photos. It improves Android startup, the interface and machine preparation. On Windows, `deps` now installs the QNX cluster engine.

### Profiles

- Added the experimental `free-11-russian-20260318-rc1` profile with Android 11 multimedia.
- The Passion cluster has a catalog of 1,598 OEM SOME/IP signals, including speed, gear and door status. The `vehicle.fields` API reports the signal description and format. Passion scenarios saved with the previous catalog need to be recreated.
- Free 7.3.1: improved cold startup of multimedia and cluster, startup drive mode handling, and Android UI observation. The OEM DVR can use the virtual rear camera, and OEM Video and Gallery can discover the virtual USB drive.

### Multimedia

- USB drive: every profile has a virtual USB drive with test music, videos and photos generated by Voyemu; it is plugged into the multimedia by a control next to the wheel or `multimedia.usb.attach` and `multimedia.usb.detach`, and Android mounts it as a USB stick for the OEM Music, Video and Gallery. Free 6.0.3 and Free NXP RC45 boot the Android 9 development kernel with USB mass storage.

### Interface

- Window: Voyemu draws the toggles, the selected radio option and the light panel background itself instead of using OEM textures; the gear, scale and language radios are as high as the input fields.
- The multimedia power, USB and rear-screen buttons share a row in that order from left to right.

### Command line

- Console of `deps`, `fetch` and `build`: phases, each download with its size, progress, rate and remaining time, each extraction and each step already installed, in the language of the command output; `build` ends with its time and the command that starts the machine. A failed download names its cause. A disk space error names the free and required space, how much to free and the installation root, and `deps` and `fetch` keep 2 GiB free instead of 20 GiB.
- Command log: every command except `check`, `list` and `status` writes its records to `.local/build/logs/<command>-<time>.log`, and the newest 20 logs stay; a failed or interrupted command names its log. `--verbose` on `deps`, `fetch`, `build`, `start` and `restart` also prints the records on `stderr`.
- Ctrl+C stops `deps`, `fetch`, `build` and `start`, removes partial downloads and temporary files and exits with code `130`; an interrupted `start` stops the session it started.
- Paths in CLI options may be relative, start with `~/` and contain symbolic links.
- Errors: a failure without its own code reports `FILESYSTEM` with the operation, the path and the reason given by the system, or `SYSTEM` or `JSON` with its reason, instead of `INTERNAL_ERROR`.

### Machine preparation

- `build` refuses an existing machine. For profiles that support it, `build --force` updates the Android system of an existing stopped machine and keeps its writable disks.
- Preparation and installation locks are OS file locks that the system releases when the process exits, so a killed `build` no longer blocks the next one.
- There is no default profile: `deps` without a profile installs only the tools, and `deps` and `build` reject an unknown profile.

### Windows

- QNX cluster on Windows: `deps` installs the QNX engine of Windows, built in CI from the patched QEMU source, from its pinned release asset, as on macOS and Linux.

### Known limitations

- The QNX instrument cluster is currently unavailable in the Passion profile.
- Android UI observations can be incomplete.
- Voyemu does not support real calls, host microphone input or OEM cloud services.

### Known issues

- On Free 6.0.3 (`free-09-chinese-20260106-6.0.3`), the QNX cluster shows the wrong startup animation.
- On Free 6.11.1 and 7.3.1, a factory build can exit with code `4` if ADB disconnects while applying the Android wallpaper. A reliable fix has yet to be confirmed.
- On Free 6.11.1 and 7.3.1, the rear-screen app (ThirdScreen) may crash if SELinux denies a write to the Android property `qinggan.thirdscreen.standby`.
- Free 7.3.1: continuous video playback, photo display and DVR preview are not yet consistently verified in a combined cold session. The Android UI observer can reject the current UI tree with `TREE_REJECTED`, leaving the application state unconfirmed.

## 1.0.0-beta1 — 2026-11-18

First public release. Voyemu runs a vehicle's Android multimedia applications and QNX instrument cluster on macOS, Windows and Linux from firmware profiles. On Windows the cluster needs the CI-built QNX engine, which is not published yet; until then machines run without the cluster.

- Profiles
  - Free 6.0.3 (`free-09-chinese-20260106-6.0.3`) with multimedia and cluster.
  - Free 6.11.1 (`free-11-chinese-20250710-6.11.1`) with multimedia and cluster.
  - Free 7.3.1 (`free-11-chinese-20260731-7.3.1`) with multimedia and cluster.
  - Free NXP RC45 (`free-09-chinese-20221230-nxp-rc45`) with multimedia.
  - Passion (`passion-11-russian-20260403-2.1.4.80`) with multimedia and an experimental cluster.

  The Free profiles run on the Free/Dreamer platform. The QNX hardware adapters `sa8155-qinggan09`, `sa8155-qinggan11-611` and `sa8155-qinggan11-731` and their error codes use its internal designations `qinggan09` and `qinggan11`.

- Preparation: pinned tools through `deps`, OEM input import through `fetch` from a local update archive or over ADB, and Android/QNX machine preparation through `build`; Free 7.3.1 and Passion support an Android-only rebuild that preserves user disks.
- Portable machines: a prepared machine embeds its profile and resources; persistent Android/QNX disks keep installed applications, files and settings across cold boots and copies of a stopped machine.
- Lifecycle: `start`, `restart`, `status`, `stop`, `check` and `patch` with positional machine paths, `--cluster=on|off` and `--multimedia=on|off`; command output in English, Russian or Chinese chosen by `--lang` or the host language.
- Unified window with the QNX cluster, two Android multimedia screens with the OEM boot animation of each screen until Android is ready, vehicle parameters and steering-wheel controls; on Free 6.11.1 and 7.3.1 the cluster plays its OEM startup sequence at power-on; 50/75/100% zoom and an English/Russian/Chinese interface.
- Screens window with the other screens of the vehicle, opened by a control next to the wheel: the rear-seat screen of Free 6.11.1 and 7.3.1 with the OEM rear-screen application and its boot animation, and the second QNX screen of Passion, 1280×720, with its OEM startup video; the Voyemu API addresses them as `rear` and `hud`.
- Synthetic phone scenario with Russian contacts, `+7` incoming and outgoing calls and OEM answer/hangup input; no real calls are made.
- Cluster data channel on the Free 6.0.3, 6.11.1 and 7.3.1 profiles: one persistent connection to the cluster with the OEM heartbeat carries the phone call, media and turn-by-turn data from the OEM APIs in OEM IVC frames; the OEM `SystemPolicy` and `QGBus` imported from the firmware produce this data as in the vehicle; `cluster.ipk.history` reads the sent and received frames without their text.
- OEM service `qg.carsignal` on the Free 6.0.3, 6.11.1 and 7.3.1 profiles: one implementation answers as a parked vehicle without the multimedia MCU, so the OEM applications stop waiting for it.
- Drive mode at ACC ON on the Free 6.0.3, Free NXP RC45, Free 6.11.1 and 7.3.1 profiles: the CanBus component handles the BCM PEPS power mode as the OEM component of each firmware, so a guest starts in Eco and a logged-in account in its saved drive mode; `vehicle.mode.history` reads the accepted `DRIVING_MODE_SET` and `IVI_SOC_MODESET` commands in order.
- Voyemu API (`schema: 1`) through `voyemu test`: session ownership, vehicle state, input, UI observations with the live drawable state of Android views and the Kanzi node tree of the Free 6.0.3, 6.11.1 and 7.3.1 clusters with typed node properties, CAN observations, waits, logs, operation receipts and joint screenshots of all three screens; QNX frames over local gRPC.
- Pinned dependencies: every download is fixed by URL and SHA-256; a mismatch stops preparation. The development kernels with the CAN driver of the Free 6.0.3, 6.11.1 and 7.3.1 profiles are built in CI and published as release assets.
- Native C++ host built with Zig; machine preparation needs no JDK: a minimal Java runtime, the Java helper and the guest Java code are built in CI and installed by `deps`; English/Russian documentation and embedded third-party license notices.

### Known limitations

- The Passion cluster has no UI tree.
- Android observations can be partial.
- Command or screenshot success does not prove a visible result.
- Real calls, host microphone input and OEM cloud services are outside the scope of Voyemu.
- The project excludes original firmware materials, which fall outside the project license.

### Known issues

- The QNX instrument cluster shows the wrong startup animation on the `free-09-chinese-20260106-6.0.3` profile.
- On Free 6.11.1 and 7.3.1, preparing a factory machine can exit with code `4` if ADB disconnects while applying the Android wallpaper. A copy of a Free 7.3.1 machine requires a successful base build.
- On Free 6.11.1 and 7.3.1, the rear-seat screen app (ThirdScreen) crashes when SELinux denies a write to the Android property `qinggan.thirdscreen.standby`.
