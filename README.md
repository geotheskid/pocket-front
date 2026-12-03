# Pocket Front

A game launcher (frontend) built for the **Retroid Pocket 5**: a true-black AMOLED look, a box-art grid you drive with the D-pad, Favorites and Recent rows, and games that open straight into your emulators.

## Install

1. Open the **Releases** page of this repo on your RP5 and download the newest `PocketFront.apk`.
2. Open the file and allow installs from your browser or file manager if Android asks.
3. Start Pocket Front and give it **all files access** when it asks. It needs this to read your ROM folders and pass file paths to emulators like RetroArch.

Each new build installs over the old one, and your settings and favorites carry over.

## Your games

During setup, Pocket Front looks for a folder named `ROMs`, `Roms` or `Games` on internal storage and on the SD card, or for `Emulation/roms`. Inside it, use one folder per system, with the same names ES-DE uses:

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
| X | Add to or remove from Favorites |
| Y (or long-press a game) | Game menu: pick an emulator for just this game, hide it, see play time |
| L1 / R1 | Previous / next system |
| L2 / R2 | Jump a page up / down |
| SELECT | Pick a random game |
| START | Settings |

If A and B feel backwards, turn on **Swap A and B** in Settings.

## Settings and customization

Press **START** to open Settings:

- **Appearance:** AMOLED black, dark gray or light theme; 8 accent colors; square, rounded or round tiles; box art fit or fill; animations on or off.
- **Layout:** grid or carousel; small, medium or large grid; game names under covers; clock (12 or 24 hour), battery level and button hints, each of which can be turned off.
- **Library:** ROM folder; sort by name, recently played or most played; Recent and Favorites lists; show hidden games; box art downloads; rescan.
- **Controls:** swap A and B; vibration when moving.
- **Emulators:** the default emulator for each system. Only installed ones are offered, and *Auto* picks the first installed one.
- **Systems shown:** hide systems you don't want in the list.
- **Permissions:** shows whether storage access is granted, plus shortcuts to the home-screen setting and the app's Android permissions.

Pocket Front also tracks play time. It counts the time between starting a game and coming back, and shows it in the game menu and the header.

## Permissions

| Permission | Why |
|---|---|
| All files access (`MANAGE_EXTERNAL_STORAGE`) | Read your ROM folders on internal storage and SD cards, and pass game files to emulators. You grant this during setup. |
| `READ/WRITE_EXTERNAL_STORAGE` | The same, on older Android versions. |
| `QUERY_ALL_PACKAGES` | See which emulators are installed. |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Download box art. |
| `VIBRATE` | Light vibration while moving through games. This can be turned off. |

## Emulators

Pocket Front knows **113 systems and about 470 emulator setups**: RetroArch cores and standalone apps such as Dolphin, NetherSX2/AetherSX2, ARMSX2, DuckStation, PPSSPP, melonDS, DraStic, Azahar, Flycast, Redream, Yuzu-family Switch emulators and more. These launch settings were converted from Cocoon's open platform definitions, which are themselves based on Daijisho's collection, with [`tools/convert_platforms.py`](tools/convert_platforms.py).

For RetroArch, install the cores you need from RetroArch's Online Updater first.

### Adding or changing systems

Put a `platforms.json` file in your ROM folder, using the same format as [`app/src/main/assets/platforms.json`](app/src/main/assets/platforms.json). A system with the same `id` replaces the built-in one, and new ids are added. Then press **Rescan library** in Settings.

## Use it as the home screen

Settings → **Use as home screen** opens Android's setting where you can pick Pocket Front, so the RP5 boots straight into your games.
