# Lunaris Dolby — AOSP / HyperOS ROM integration

This guide is for ROM builders who want to preinstall **Lunaris Dolby 4.3.1**
as a system app. The app is a controller for the stock Poco F4 Dolby DAP. It is
**not** a replacement Dolby engine.

## Requirements

- Poco F4 (`munch`), or a port that already carries the complete matching Poco
  F4 Dolby vendor stack.
- Stock `/vendor/etc/audio_effects.xml` with the active `DAP_offload` effect.
- Stock Dolby libraries and services, including `libhwdap.so`, `libswdap.so`,
  the DMS HAL, and the vendor DAP configuration.
- A working stock `dax-default.xml`.

Do **not** replace `/vendor/etc/audio_effects.xml`, `libhwdap.so`,
`libswdap.so`, the DMS HAL, or other stock Dolby files for this integration.
If the port does not have the stock Dolby stack, the app can open but it cannot
create Dolby processing by itself.

## 1. Install the presigned app

Copy the signed release APK into the ROM tree:

```text
packages/apps/LunarisDolby/
├── Android.bp
└── LunarisDolby.apk
```

Use the release APK
`Dolby-Atmos-PocoF4-v4.3.1-stable.apk` renamed to `LunarisDolby.apk`. The
template `Android.bp` uses `presigned: true`, so the release signature is kept.

**Do not re-sign the APK.** Re-signing changes the signing certificate and
breaks the in-app updater's signature check. Signature-preserving updates only
work when future APKs are signed with the same release key.

The template installs the app as a privileged system app and allowlists only
`PACKAGE_USAGE_STATS` for per-app profiles. It does not use
`sharedUserId="android.uid.system"`, `persistent="true"`, or any other
privileged permission.

If you do not want a privileged app, set `privileged: false` in `Android.bp`,
omit the privapp-permissions XML from the product copy list, and let users grant
Usage Access manually in Settings.

## 2. Add the product entries

Copy `privapp-permissions-dolby.lunaris.pandeyji.xml` and `dolby-lunaris.xml`
into `device/xiaomi/munch/lunaris-dolby/`, then apply
`device.mk.snippet` to the device makefile (for example,
`device/xiaomi/munch/device.mk`). Adjust the paths if your device tree uses a
different location.

```make
PRODUCT_PACKAGES += \
    LunarisDolby

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/lunaris-dolby/privapp-permissions-dolby.lunaris.pandeyji.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/privapp-permissions-dolby.lunaris.pandeyji.xml \
    $(LOCAL_PATH)/lunaris-dolby/dolby-lunaris.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/sysconfig/dolby-lunaris.xml
```

## 3. HyperOS Settings entry

The app already declares the standard IA Settings entry and a summary provider:

- Action: `com.android.settings.action.IA_SETTINGS`
- Package: `dolby.lunaris.pandeyji`
- Activity: `org.lunaris.dolby.ui.DolbyActivity`
- Summary URI: `content://dolby.lunaris.pandeyji.summary/dolby`

If your Settings build supports IA Settings, the entry appears under Sound.
If you maintain Settings from source, you can also open it explicitly:

```java
Intent intent = new Intent()
        .setClassName("dolby.lunaris.pandeyji",
                "org.lunaris.dolby.ui.DolbyActivity");
startActivity(intent);
```

Closed HyperOS Settings APKs cannot be patched by this project. Do not install
an unknown "Settings mod" just to add the entry. The standalone app always
remains usable from its launcher icon.

## 4. dax tuning and Golden Safe

Keep the stock `dax-default.xml` as the ROM default. The optional dax Selector
module (`1.2.0` or newer) is the supported way to switch to Golden Safe, and it
keeps the stock file as a safe fallback.

If a ROM maintainer intentionally wants a different default tuning, treat that
as a separate vendor image decision: keep a stock backup and a clear revert
path. Do not bake the old aggressive v3 Golden payload into a ROM; it is
withdrawn and unsafe.

Golden Safe is stock HyperOS 1 A14 F4 tuning with only four media-profile
`volmax-boost` values raised slightly. It keeps the stock leveler, speaker
optimizer, regulator, protection, Voice profile, and GEQ preset 8.

## 5. Build and verify

After building and flashing the ROM, verify the package and stock Dolby path:

```sh
adb shell dumpsys package dolby.lunaris.pandeyji | grep -E "versionName|versionCode|codePath"
adb shell cmd package query-activities --brief -a com.android.settings.action.IA_SETTINGS | grep dolby.lunaris.pandeyji
adb shell dumpsys media.audio_flinger | grep -i dolby
adb shell dumpsys audio | grep -E "Current device|Device -> Effect map|Dolby current params"
```

Expected:

- App version `4.3.1-stable`, version code `40301`.
- Stock `DAP_offload` is still active.
- `/vendor/etc/audio_effects.xml` and the stock Dolby libraries are unchanged.
- No `sharedUserId` or `persistent` flag is present.

## 6. Updates

The in-app updater checks the controlled stable manifest in
`updates/app-update.json` and only updates `dolby.lunaris.pandeyji`.
Installation always requires user confirmation.

If the ROM is built with `presigned: true`, the release-signed APK can receive
signature-preserving updates through Android's package installer. System-app
updates may still require user confirmation, and the user must allow
`REQUEST_INSTALL_PACKAGES` for the app.

## 7. Rollback

For a build-time integration:

1. Remove `LunarisDolby` from `PRODUCT_PACKAGES`.
2. Remove the two `PRODUCT_COPY_FILES` entries.
3. Rebuild and flash the system image.

No vendor Dolby file is changed by this integration. If you used the optional
dax Selector instead, choose **Device stock**, reboot, then disable or uninstall
the module.

## Compatibility note

The old flashable `Lunaris-Dolby-System-App-v1.0.0.zip` targets
`org.lunaris.dolby` and is **not compatible** with the new
`dolby.lunaris.pandeyji` package. Use this build-time integration guide for
ROMs, or install the standalone release APK normally.
