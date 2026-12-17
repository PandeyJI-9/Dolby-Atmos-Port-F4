# 🎧 Dolby Atmos for Poco F4 (munch)

**A clean, stock-quality Dolby Atmos experience for the Poco F4 on HyperOS 4 / Android 17.**

![Device](https://img.shields.io/badge/Device-Poco%20F4%20(munch)-blue.svg)
![Platform](https://img.shields.io/badge/Platform-HyperOS%204%20%2F%20Android%2017-green.svg)
![Build](https://img.shields.io/badge/Build-4.3.1-orange.svg)
![Status](https://img.shields.io/badge/Status-Released-brightgreen.svg)

> **Release status:** `4.3.1-stable` is released. The signed APK and dax Selector `1.2.0` module ZIP are attached together to the same release. Only files published on the official **Releases** page are supported. Do not flash the withdrawn v3.0.2 or v4.0.0 modules. Golden Safe is a conservative stock-derived retune; keep volume moderate.

---

## ❤️ What this project is

This is a community Dolby Atmos solution made specifically for the **Poco F4 (munch)**. It is designed around the phone's built-in Dolby processing and adds a polished app for controlling the sound without replacing the stock Dolby engine.

The goal is simple:

- Keep the authentic Poco F4 Dolby sound.
- Give you clear control over profiles and tuning.
- Stay stable on HyperOS 4 / Android 17.
- Avoid risky system replacements and bootloops.

The **app is standalone**. The optional **dax Selector** module is only for rooted users who want to switch the active tuning profile.

---

## ✨ Highlights

- **Stock-quality Dolby sound** — the phone's existing Dolby processing remains in use.
- **Full control panel** — profiles, equalizer presets, custom curves, bass, mid, treble, dialogue enhancement, surround virtualizer, and volume leveler.
- **Per-app audio profiles** — optionally assign different sound profiles to different apps.
- **Device-aware settings** — remembers your speaker, wired headphone, Bluetooth, and USB preferences.
- **Background controller** — keeps your saved tuning attached while you use other apps, with a health card and one-tap restart.
- **Built-in update centre** — checks the official channel, shows what is new, verifies the download, and opens Android's installer.
- **Optional dax Selector** — a manual, rooted add-on for choosing the active dax tuning profile. It persists across reboots.
- **Clean recovery path** — choose the stock profile in the module or remove the module to return to the stock tuning.

---

## 📱 The two parts

### 1. Dolby Atmos control app — recommended

This is the main experience. Install the signed APK and use it to control Dolby profiles, equalizer settings, device memory, and background behaviour.

The app does **not** replace the stock Dolby engine or stock audio configuration. It works with the Dolby processing already present on a supported HyperOS build.

### 2. Lunaris Dolby dax Selector — optional, root only

This is a separate Magisk / KernelSU / APatch module for users who want to choose a different dax tuning profile.

- It is **optional** and **manual**.
- It requires a rooted device.
- It does not replace the stock Dolby engine.
- The chosen profile is saved and restored after reboot.
- The module can be removed at any time to return to stock.

> The module opens the support group once after its first boot. That is a one-time convenience link; it does not run during recovery flashing.

> **Golden Safe:** the optional louder profile is now a conservative stock-derived retune. It keeps the stock leveler and speaker protection, restores the Voice profile, and only adds up to a small +4 maximum boost. It is not the old aggressive v3 Golden. Keep volume moderate while testing. If the old Golden is still active, select **Device stock** and reboot first.

---

## 📥 Downloads

Signed builds are published on the official **[Releases](https://github.com/PandeyJI-9/Dolby-Atmos-Port-F4/releases)** page.

Current release: **[v4.3.1-stable](https://github.com/PandeyJI-9/Dolby-Atmos-Port-F4/releases/tag/v4.3.1-stable)** — both files are attached to this one release.

- **[Download Dolby Atmos 4.3.1 APK](https://github.com/PandeyJI-9/Dolby-Atmos-Port-F4/releases/download/v4.3.1-stable/Dolby-Atmos-PocoF4-v4.3.1-stable.apk)**
- **[Download dax Selector 1.2.0 module](https://github.com/PandeyJI-9/Dolby-Atmos-Port-F4/releases/download/v4.3.1-stable/Lunaris-Dolby-dax-Selector-v1.2.0.zip)**

| File | SHA-256 |
| --- | --- |
| `Dolby-Atmos-PocoF4-v4.3.1-stable.apk` | `27346d2cb4cd1b6c40e8f546b35bc22f1ae5f923c1c97f005e238fed21e5a86b` |
| `Lunaris-Dolby-dax-Selector-v1.2.0.zip` | `ca1d1554cc445477790b5ab3ebe0d425bde64f912020828104c597518af258a6` |

**Please note:**

- Use only files attached to the official release.
- Older v2.0 releases are legacy and use the old app/module generation. Do not mix them with 4.3.1.
- Do not flash withdrawn v3.0.2 or v4.0.0 modules.
- Do not install an APK sent by someone else unless you trust the source.

---

## 🚀 Installation

### Before you begin

1. Confirm that your device is a **Poco F4 (munch)**.
2. Back up anything important.
3. If you use the old `org.lunaris.dolby` app, export or record any profiles you want to keep.
4. Uninstall or disable the old app and remove the old system-app module before using the new package.
5. Do not run the old and new controllers at the same time. They can both try to control Dolby.

### Install the app

1. Download the signed `4.3.1` APK from the official Releases page.
2. Install it normally.
3. Open the app.
4. Allow notifications when asked. This keeps the background controller visible and enables update notifications.
5. For per-app profiles, grant Usage Access when prompted.
6. Open **Background health** and set Dolby to **No restrictions** in HyperOS battery settings.
7. If available, enable **Autostart** and lock Dolby in Recents.

### Install the optional dax Selector module

1. Download the module ZIP from the official Releases page.
2. Open Magisk, KernelSU, or APatch.
3. Choose **Modules → Install from storage**.
4. Select the ZIP and confirm.
5. Reboot.
6. Open the Dolby app and choose the tuning profile you want.
7. Reboot again to load the selected tuning.

> Root is **not required** for the main app. It is required only for the optional dax Selector module.

---

## 🔄 How updates work

The app has a built-in update centre for the new package.

- It checks the official update channel when you open the app and periodically in the background.
- When a newer stable version is available, you get a notification.
- The update screen shows the version, release notes, and download size before you install.
- Downloads are checked before Android opens the installer.
- Installation always needs your confirmation. There is no silent install.
- Only the new `dolby.lunaris.pandeyji` package is updated. The old `org.lunaris.dolby` app is never updated or overwritten.

The optional dax Selector module updates through Magisk / KernelSU / APatch, using the module update metadata supplied by the project.

---

## 📲 Keeping Dolby alive on HyperOS

HyperOS can be aggressive with background apps. For the best experience:

1. Allow notifications for Dolby Atmos.
2. Set **Battery → App battery saver → Dolby Atmos** to **No restrictions**.
3. Enable **Autostart** if your build provides it.
4. Open Recents, long-press the Dolby card, and lock it.
5. If the controller stops after OneKeyClean, open the app or use **Restart controller** in Background health.

Dolby audio may continue playing even if the controller is stopped, because the phone's Dolby processing runs separately. Reopening the app reapplies your saved tuning.

---

## ✅ Compatibility

| Item | Support |
| --- | --- |
| Device | Poco F4 (munch) |
| System | HyperOS 4 / Android 17 |
| App | Standalone, signed release |
| Root | Optional, only for dax Selector |
| Other devices | Not officially supported; similar devices may work |
| Other ROMs | Only if they include the complete matching Poco F4 Dolby stack |

**Notes:**

- AOSP or other custom ROMs are not guaranteed. The app may open but Dolby processing will not work unless the ROM includes the required Poco F4 Dolby components.
- HyperOS Settings integration depends on the ROM build. The app declares the standard IA Settings entry; see the ROM integration guide.
- Wired, Bluetooth, USB, and speaker switching can vary by ROM build.

---

## 🧩 Building into AOSP or HyperOS ports

ROM builders can preinstall the signed app as a presigned system/priv-app. The app is a controller, not a Dolby engine replacement: the port must already contain the complete matching Poco F4 Dolby vendor stack.

- Step-by-step guide: **[ROM integration guide](rom-integration/README.md)**
- Build templates: `rom-integration/Android.bp`, `rom-integration/device.mk.snippet`, and the permission/sysconfig XMLs.
- Do **not** replace `audio_effects.xml`, `libhwdap.so`, `libswdap.so`, the DMS HAL, or other stock Dolby files.
- Do **not** re-sign the APK; re-signing breaks the in-app updater signature check.
- Keep the stock `dax-default.xml` as the default. Golden Safe remains an optional module choice.
- The old flashable system-app module targets `org.lunaris.dolby` and is not compatible with `dolby.lunaris.pandeyji`.

---

## ⚠️ Known limitations

- The old and new apps must not run together.
- Old app settings and profiles do not migrate automatically.
- Old system-app packages are not compatible with the new app package.
- OneKeyClean can still stop the background controller. The health card and restart button help, but no app can fully control HyperOS cleaning.
- The update centre needs an internet connection and access to the official release channel.
- The optional module requires root and a compatible recovery/module manager.
- The app is a community project, not an official Xiaomi, POCO, or Dolby product.

---

## 🛟 Troubleshooting

### "Dolby audio engine is not available"

1. Confirm that your ROM has working stock Dolby support.
2. Reboot and open the app again.
3. Make sure the old app is not running.
4. Do not install an incompatible module to "fix" it.

### The controller stops in the background

Follow the HyperOS steps above, then use **Restart controller**. If the problem continues, keep the app locked in Recents and check Battery settings again.

### Update check fails

Check your internet connection, then tap **Try again**. The update centre only accepts the official stable channel.

### No sound after installing the module

Open the dax Selector, choose the stock profile, and reboot. If needed, remove the module and reboot again.

### I still have the old app installed

Uninstall or disable `org.lunaris.dolby` before using `dolby.lunaris.pandeyji`. Do not keep both controllers active.

---

## 📦 Source code

The current source is now public and replaces the old v2.0 snapshots:

- **App source:** [`App-Source/`](App-Source/) — Android app `4.3.1-stable` (`40301`)
  - Build and signing instructions: [`App-Source/BUILDING.md`](App-Source/BUILDING.md)
- **dax Selector module source:** [`Magisk-Module/`](Magisk-Module/) — module `1.2.0` (`versionCode 3`), including `apply.sh`, Golden Safe, and the stock reference payload
- **ROM integration:** [`rom-integration/`](rom-integration/)
- **Update manifests:** [`updates/`](updates/)

The app source does **not** contain the release keystore or passwords. Release signing uses environment variables; never commit `keys/`, `*.jks`, `*.keystore`, or passwords. The withdrawn v3 and v4 modules are not part of the current source tree. The old `App-Source` and `Magisk-Module` snapshots were removed and replaced.

---

## 🆕 What is new in 4.3.1

- **Golden Safe** replaces the old aggressive Golden tuning.
- Golden Safe is based on the stock F4 tuning and keeps the stock leveler, speaker optimizer, regulator, and speaker protection intact.
- It adds only up to a small +4 maximum boost on the main media profiles; Mobility and Voice stay stock.
- The complete stock profile set is restored, including the Voice profile and GEQ preset 8.
- The app now labels the old Golden as legacy and warns if it is still active.
- The dax module requires app 4.3.1 or newer for the new Golden Safe payload.
- Removed the unused `READ_PHONE_STATE` permission.
- Full app and dax Selector source is published in `App-Source/` and `Magisk-Module/`; legacy v2.0 snapshots were removed.
- ROM integration templates for AOSP and HyperOS ports are included in `rom-integration/`. To preinstall the app, follow the guide before first boot.

## What is new in 4.3

- New independent app package: `dolby.lunaris.pandeyji`.
- New release signing for public builds.
- Built-in update centre with notifications, release notes, verified downloads, and Android's installer.
- Clearer background health and controller restart flow.
- Improved handling of speaker, wired, Bluetooth, and USB device states.
- Refined UI and settings experience.
- Optional dax Selector with persistent choice, stock fallback, cleaner installer output, and one-time support link.
- No replacement of the stock Dolby engine or stock audio configuration by the app.

---

## ❤️ Credits

**Maintainer**

- **PandeyJi-9 (@pandey_ji_8)** — project maintenance, Poco F4 tuning, app/module integration, testing, and releases.
- Telegram: [@pandey_ji_8](https://t.me/pandey_ji_8)

**Original foundation**

- **Lunaris AOSP** — original project and foundation for the Dolby experience. This project continues that work with Poco F4-specific tuning and maintenance.

**Testing and feedback**

- The Poco F4 community and everyone who tested builds, reported issues, and helped improve the experience.

**Dolby**

- Dolby, Dolby Atmos, and the double-D symbol are trademarks of Dolby Laboratories Licensing Corporation.
- This is an independent community project and is not affiliated with or endorsed by Dolby Laboratories, Xiaomi, POCO, or HyperOS.

---

## 💬 Support

- **Telegram support group:** [Extreme Plus Support](https://t.me/Extremeplus_Support)
- **GitHub issues:** [Open an issue](https://github.com/PandeyJI-9/Dolby-Atmos-Port-F4/issues)

When asking for help, please include:

- App version
- ROM and Android version
- Whether the optional dax module is installed
- What you changed before the problem appeared
- Clear steps to reproduce it

Please do **not** share passwords, signing keys, or other private credentials.

---

## ⚠️ Disclaimer

Use this project at your own risk. Rooting, flashing modules, and changing audio configuration can affect your device. Keep a working backup and know how to recover before making changes.

This is a community project. It is not an official Xiaomi, POCO, HyperOS, or Dolby release.

**Enjoy your Poco F4 with clean, powerful Dolby Atmos sound.**
