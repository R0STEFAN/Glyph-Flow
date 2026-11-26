# GlyphFlow

A Glyph Matrix toy app for the **Nothing Phone (3)** (`app.glyphflow`), forked from [GlyphCast](https://github.com/danijerez/glyph-cast). Combines an Always-On clock & weather face with unlocked Screen-ON animations and custom payment/notification triggers.

## Features

- **AOD Clock & Weather (`Matrix` tab)**
  - Live weather powered by [Open-Meteo](https://open-meteo.com/) with animated weather icons, rain alerts, and long-press Glyph Button high/low forecast view.
  - Two matrix layouts: **Top** (weather on top, clock, and bottom battery bar) and **Ring** (vertical clock on the left, weather icon + temperature on the right, circular battery ring around the matrix edge).
  - Auto/24h/12h clock, `°C` / `°F`, zigzag/dots battery styles, brightness slider, scheduled night dimming, and pocket-mode auto-off.
- **Screen-ON Animations (`Gallery` tab)**
  - Loops the selected animation only when the device is **on and unlocked** (keeps AOD clock & weather while the lockscreen is active).
  - Supports **Glyph Museum JSON** animations (`489`-LED circular or `25×25` square frames with per-frame `d` timings).
  - Import custom `.json` animations from device storage with live matrix previews, test playback on hardware, and deletion of imported items.
  - Built-in animations: *Minecraft Cake*, *3D Dollar Coin*, and *Pulse* (see [`examples/Coin-3D-Dollar.json`](examples/Coin-3D-Dollar.json)).
- **Event Triggers (`Triggers` tab)**
  - **Payment trigger:** detects Google Wallet / Google Pay screen confirmations (Accessibility Service) and Wallet/banking notifications (Notification Listener) to play a custom payment animation.
  - **Per-app notification triggers:** pick installed apps and assign custom animations and durations (`Payment > App Notification > Screen-ON / AOD` priority).
- **Languages:** English, Ukrainian, Spanish, and Chinese.

## Building

Requires **Node.js** and **JDK 17+**. The build script automatically downloads Android SDK Build-Tools 34, Android Platform 34, R8/D8, and `glyph-matrix-sdk-2.0.aar`, runs unit checks (`FaceCheck`), and outputs a signed APK to `bin/glyphflow.apk`.

```bash
./build.sh
adb install -r bin/glyphflow.apk
```

On Windows:

```cmd
build.cmd
```

> A signing keystore is auto-generated at `keystore/glyphflow.keystore` on first build (ignored by Git) so subsequent updates keep a consistent signature.

## Credits & License

- Forked from [GlyphCast](https://github.com/danijerez/glyph-cast) by Dani Jerez.
- Weather data by [Open-Meteo](https://open-meteo.com/).
- Licensed under the [PolyForm Noncommercial License 1.0.0](LICENSE.md).
