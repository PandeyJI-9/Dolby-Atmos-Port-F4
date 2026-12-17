# Lunaris Dolby dax Selector

Optional module for Poco F4 (`munch`) that lets **Lunaris Dolby** choose a
`dax-default.xml` tuning without ever touching the rest of the audio stack.

- Maintainer: **PandeyJi-9** (GitHub) · **@pandey_ji_8** (Telegram)
- Original project credit: **Lunaris AOSP**
- Support: https://t.me/Extremeplus_Support

## What it does

- Stores the choice written by the app at:
  `/data/media/0/Android/data/dolby.lunaris.pandeyji/files/dax-choice.conf`
  (falls back to the old `org.lunaris.dolby` path if the new app has not written
  its choice yet)
- Runs `apply.sh` from `post-fs-data.sh` on every boot.
- `device` (default): leaves the installed vendor file untouched.
- `golden`: bind-mounts **Golden Safe**, a stock-derived tuning with up to a
  small +4 max-volume boost. The stock leveler, speaker optimizer, regulator,
  and protection remain intact.
- `stock_a14`: bind-mounts the stock HyperOS 1.0.9.0 A14 reference tuning.
- Validates the payload SHA-256 before and after mounting.
- Copies the active file to `/data/adb/lunaris-dolby/dax-active.xml`, sets
  owner `0:2000`, mode `0644`, and the vendor-config SELinux label.
- On any error it removes the bind mount so the original vendor file is visible
  again. Logs go to `/data/adb/lunaris-dolby/apply.log`.

## What it never does

- Never replaces `audio_effects.xml`.
- Never changes `libhwdap.so`, `libswdap.so`, or any DAP library.
- Never writes into `/vendor`.
- Never mounts anything if the payload hash is wrong.

## Known payloads

The old v3 Golden payload is intentionally not shipped. It disabled the leveler
and raised the speaker optimizer aggressively, which caused clipping and excess
speaker load at high volume. Keep volume moderate even with Golden Safe.

| Choice | SHA-256 | Size |
| --- | --- | --- |
| `stock_a14` | `eb91b9c0cd38250773c4a1d080c3d749fb2e295d22fe430e741f338cc8178860` | 85,171 |
| `golden` | `8b0dbc230c56099bd0e4b04bd375b30aaf704c9ffd565ebae05ccb46718b6270` | 85,171 |

## Use

Use the Lunaris Dolby app `4.3.1` or newer. Older app builds do not know the
Golden Safe hash and will show the new payload as unknown.

1. Install the module and reboot once. After the first boot, the Telegram
   support link opens once automatically.
2. Open **Lunaris Dolby → Advanced settings → Root & dax tools**.
3. Tap **Check root**, choose a tuning, then reboot.
4. `Apply now` runs `apply.sh --now`; reboot afterwards so the Dolby HAL reads
   the new file.

To undo everything, choose **Device stock** and reboot, disable the module, or
uninstall it. The `uninstall.sh` script removes the bind mount and state
directory.

## Module updates

The module carries this update metadata:

```text
updateJson=https://raw.githubusercontent.com/PandeyJI-9/Dolby-Atmos-Port-F4/main/updates/dax-module.json
```

Magisk, KernelSU, or another compatible module manager can use it to check for
newer dax selector builds. The update manifest points at a published ZIP and a
raw changelog; it never installs anything by itself.

## Manual apply

```sh
su -c 'sh /data/adb/modules/lunaris_dolby_dax/apply.sh --now'
su -c 'cat /data/adb/lunaris-dolby/apply.log'
```
