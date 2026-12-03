# Pocket Front

A game launcher (frontend) built for the **Retroid Pocket 5**: a true-black AMOLED look, a box-art grid you drive with the D-pad, Favorites and Recent rows, and games that open straight into your emulators.

## Install

1. Open the **Releases** page of this repo on your RP5 and download the newest `PocketFront.apk`.
2. Open the file and allow installs from your browser or file manager if Android asks.
3. Start Pocket Front and give it **all files access** when it asks. It needs this to read your ROM folders and pass file paths to emulators like RetroArch.

Each new build installs over the old one, and your settings and favorites carry over.

## Your games

Pocket Front looks for a folder named `ROMs`, `Roms` or `Games` on internal storage and on the SD card, or for `Emulation/roms`. Inside it, use one folder per system, with the same names ES-DE uses:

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

## Controls

| Button | Action |
|---|---|
| D-pad / left stick | Move |
| A | Play the game (or open a system from the list) |
| B | Back |
| X / Y | Add to or remove from Favorites |
| L1 / R1 | Previous / next system |
| L2 / R2 | Jump a page up / down |
| SELECT | Pick a random game |
| START | Settings |

If A and B feel backwards, turn on **Swap A and B** in Settings.

## Emulators

For each system, Settings lets you pick which emulator opens its games. By default Pocket Front uses the first one in the list that's installed:

- **RetroArch:** most retro systems. Install the cores you need from RetroArch's Online Updater first.
- **Dolphin:** GameCube and Wii.
- **NetherSX2 / AetherSX2:** PS2.
- **DuckStation:** PS1.
- **PPSSPP:** PSP.
- **DraStic / melonDS:** DS.
- **Azahar / Lime3DS:** 3DS.
- **Flycast / Redream:** Dreamcast.

### Adding or changing systems

Put a `systems.json` file in your ROM folder. Any system in it replaces the built-in one with the same `id`, and new ids are added. Copy the format from [`app/src/main/assets/systems.json`](app/src/main/assets/systems.json). Emulator types:

- `retroarch` with a `core` (the core file name without `_libretro_android.so`)
- `extra` with `package`, `activity` and `extra`: the ROM path is passed in that extra
- `view` with `package`: opens the file the standard Android way

Press **Rescan library** in Settings after changing it.

## Use it as the home screen

Settings → **Use as home screen** opens Android's setting where you can pick Pocket Front, so the RP5 boots straight into your games.
