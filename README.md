# #1skids frontend

A game launcher (frontend) built for the **Retroid Pocket 5**: a true-black AMOLED look, a box-art grid you drive with the D-pad, Favorites and Recent rows, and games that open straight into your emulators.

## Install

1. Open the **Releases** page of this repo on your RP5 and download the newest `1skids-frontend.apk`.
2. Open the file and allow installs from your browser or file manager if Android asks.
3. Start #1skids frontend and give it **all files access** when it asks. It needs this to read your ROM folders and pass file paths to emulators like RetroArch.

Each new build installs over the old one, and your settings and favorites carry over.

## Your games

During setup, #1skids frontend looks for a folder named `ROMs`, `Roms` or `Games` on internal storage and on the SD card, or for `Emulation/roms`. Inside it, use one folder per system, with the same names ES-DE uses:

```
ROMs/
  nes/  snes/  n64/  gb/  gbc/  gba/  nds/  3ds/
  gc/  wii/  genesis/  mastersystem/  gamegear/  segacd/  sega32x/
  saturn/  dreamcast/  psx/  ps2/  psp/  pcengine/  atari2600/  neogeo/  arcade/
```

Multi-disc games show up once when they have a `.m3u` file.

## Box art

Box art comes from these places, in this order:

1. Your own images in `ROMs/<system>/media/covers/`, `ROMs/<system>/images/` or next to the ROM, with the same name as the ROM file.
2. Art ES-DE already downloaded, in `ES-DE/downloaded_media/<system>/covers/`.
3. The libretro thumbnail server, downloaded once and kept on the device. This works best when your ROM files use No-Intro / Redump names, for example `Super Mario World (USA).sfc`. You can turn it off in Settings.

## First start

On first launch, #1skids frontend walks you through each permission in turn and opens your games once they're all set:

1. **Storage access** (required): find your games and pass them to emulators.
2. **Modify system settings**: brightness in quick settings, and the RP5 thumbstick lights.
3. **Usage access**: play time counts only while the game is on screen.
4. **Notification access**: notifications in the quick settings panel.
5. **Do Not Disturb access**: the DND switch in quick settings.

On Retroid and AYN devices, **Y** switches them all on at once through the firmware's built-in system service. Every step after storage can be skipped, and you can run the setup again from Settings → System & Advanced.

## Controls

| Button | Action |
|---|---|
| D-pad / left stick | Move |
| A | Play |
| B | Back |
| X | Favorite |
| Y (or long-press) | Game menu: emulator for this game, collections, completed / not working, rename, hide, details |
| L1 / R1 | Previous / next system |
| L2 / R2 | Jump by letter (or a page) |
| L3 | Search |
| R3 | Change size (zoom) |
| SELECT | Quick settings: Wi-Fi, Bluetooth, DND, brightness, volume, music, notifications |
| START | Menu: search, go to system, sort, filter, layout, random game, collections, presets, apps, achievements, settings |

## Features

**Layouts:** home row with an info card (like the photos), grid, carousel, cover flow, and a list with details. Navigation can be tabs, a side list or hidden, and there are built-in and saved presets.

**Look & Feel:** 4 themes, 10 accent colors or a color taken from the game's art, glass or solid panels, and 4 cursor styles with adjustable thickness and a breathing glow. Icons can be box art, rounded or circle, and the wallpaper can be the game's art (with blur and darkening), your own image, a gradient or plain. Info cards include video previews, and you can choose bouncy or subtle animations at 3 speeds, slide/fade/zoom transitions between systems, and 3 text sizes.

**Sound:** generated soft or 8-bit sound effects, Android's own sounds, or your own files in `ROMs/sounds` (move, select, back, launch, open, switch, error). Background music comes from `ROMs/music`, with optional per-system music from `ROMs/music/<system>`, and pauses while you play.

**Library & Data:** multiple ROM folders and 113 systems. ES-DE gamelists and downloaded media are read automatically (descriptions, developer, year, genre, players, rating, screenshots, fan art, marquees and videos), and so are Pegasus `metadata.pegasus.txt` files. Box art comes from libretro thumbnails and SteamGridDB. You also get collections, smart lists (all games, never played, top rated), Android games and apps, filters, 7 sort orders, hidden games and systems, ES-DE favorites import, play time, and instant start from a library cache.

**Integrations:**
- **RetroAchievements:** games are identified by ROM fingerprint (cartridge systems and arcade; disc systems by name). You get each game's full achievement list with earned and hardcore marks, progress on tiles, your profile and points, and RA box art when a game has none.
- **Steam:** your profile, friends and what they're playing, your library as a "Steam" list with official art and play time, and per-game achievements. Games open in Steam Link.
- **Discord:** posts "now playing" to a channel through a webhook.
- **SteamGridDB** and **notification access**.

**Built-in updater:** checks this repo's releases when the app starts and installs the new build from the Start menu. While the repo is private, add a GitHub token (read-only, this repo only) in Settings → System & Advanced → Updates.

**System & Advanced:** quick settings panel, a "starting game" screen, a screensaver (dim, black or game-art slideshow), kiosk mode with a PIN, low-power mode, accurate play time, backup and restore, a launch log, layout reset, restart and reset.

**Retroid Pocket 5:** the thumbstick lights can follow your accent color, the selected game's art, a color per system, or the battery level, or use a color you pick. They also flash when a game starts. A diagnostics button shows what the device reports. The lights use the RP5's own settings (`joystick_light_enabled`, `joystick_led_light_picker_color`) through the firmware's system service.

## Emulators

#1skids frontend knows **113 systems and about 470 emulator setups**: RetroArch cores and standalone apps such as Dolphin, NetherSX2/AetherSX2, ARMSX2, DuckStation, PPSSPP, melonDS, DraStic, Azahar, Flycast, Redream, Yuzu-family Switch emulators and more. These launch settings were converted from Cocoon's open platform definitions, which are themselves based on Daijisho's collection, with [`tools/convert_platforms.py`](tools/convert_platforms.py).

For RetroArch, install the cores you need from RetroArch's Online Updater first.

### Adding or changing systems

Put a `platforms.json` file in your ROM folder, using the same format as [`app/src/main/assets/platforms.json`](app/src/main/assets/platforms.json). A system with the same `id` replaces the built-in one, and new ids are added. Then press **Rescan library** in Settings.

## Use it as the home screen

Settings → **Use as home screen** opens Android's setting where you can pick #1skids frontend, so the RP5 boots straight into your games.
