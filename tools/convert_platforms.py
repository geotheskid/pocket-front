"""Builds app/src/main/assets/platforms.json from platform YAML files.

The YAML format is the one used by Cocoon / Daijisho platform definitions
(one file per platform plus retroarch.yaml). Usage:

    python3 tools/convert_platforms.py <folder with yaml files>
"""
import json
import os
import sys

import yaml

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "platforms.json")

ACTIONS = {"view": "android.intent.action.VIEW", "main": "android.intent.action.MAIN"}
CATEGORIES = {"default": "android.intent.category.DEFAULT", "launcher": "android.intent.category.LAUNCHER"}

# Extra folder names people commonly use (ES-DE, Batocera, RetroBat...).
EXTRA_FOLDERS = {
    "nes": ["famicom"],
    "snes": ["sfc", "superfamicom", "snesna"],
    "n3ds": ["3ds"],
    "gc": ["gamecube", "ngc"],
    "genesis": ["megadrive", "md"],
    "mastersystem": ["sms"],
    "gamegear": ["gg"],
    "segacd": ["megacd"],
    "sega32x": ["32x"],
    "dreamcast": ["dc"],
    "psx": ["ps1", "playstation"],
    "tg16": ["pcengine", "turbografx16", "pce"],
    "tg-cd": ["pcenginecd", "turbografxcd"],
    "fbneo": ["arcade"],
    "atarilynx": ["lynx"],
    "wonderswancolor": ["wsc"],
    "wonderswan": ["ws"],
    "virtualboy": ["vb"],
    "pokemini": ["pokemonmini"],
}


def as_list(v):
    return [] if v is None else (v if isinstance(v, list) else [v])


def exts(files):
    return sorted({str(f).lower().lstrip(".") for f in files})


def extra(key, value):
    if isinstance(value, dict):
        (kind, raw), = value.items()
        if kind in ("list", "ints"):
            raw = [str(x) for x in raw]
        elif kind == "bool":
            raw = raw if isinstance(raw, bool) else str(raw).lower() in ("true", "yes", "1")
        else:
            raw = str(raw)
        return {"key": key, "kind": kind, "value": raw}
    return {"key": key, "kind": "string", "value": "" if value is None else str(value)}


def needs_scraped_tags(obj):
    return "{tags." in json.dumps(obj)


def app_player(p):
    # Players that need scraped metadata (game ids etc.) or raw am lines aren't supported.
    if "am" in p or needs_scraped_tags(p):
        return None
    pkg, _, act = p["app"].partition("/")
    if act.startswith("."):
        act = pkg + act
    game, action, data = p.get("game"), p.get("action"), p.get("data")
    out = {"name": p["name"], "pkg": pkg}
    if act:
        out["activity"] = act
    game_extra = None
    if game in ("uri", "path"):
        data = "{file.%s}" % game
        if action is None:
            action = "view"
    elif isinstance(game, dict):
        game_extra = {"key": game["extra"], "as": "uri" if game.get("as") == "uri" else "path"}
    if action and action != "none":
        out["action"] = ACTIONS.get(action, action)
    cats = [CATEGORIES.get(c, c) for c in as_list(p.get("category"))]
    if cats:
        out["categories"] = cats
    if data is not None:
        out["data"] = str(data)
    if "type" in p:
        out["type"] = str(p["type"])
    if game_extra:
        out["gameExtra"] = game_extra
    ex = [extra(k, v) for k, v in (p.get("extras") or {}).items()]
    if ex:
        out["extras"] = ex
    if p.get("flags"):
        out["flags"] = p["flags"]
    if "files" in p:
        out["files"] = exts(p["files"])
    return out


def ra_players(item, platform_cores, ra):
    group = {k: v for k, v in item.items() if k != "retroarch"}
    players = []
    for entry in as_list(item["retroarch"]):
        core, inline = next(iter(entry.items())) if isinstance(entry, dict) else (entry, {})
        if core not in ra["cores"]:
            continue
        base = ra["cores"][core]
        s = {"name": core, "builds": list(ra["builds"]), "launch": "standard"}
        s.update(base if isinstance(base, dict) else {"files": base})
        for layer in (platform_cores.get(core), group, inline):
            s.update(layer or {})
        extras = dict(ra["launches"][s["launch"]]["extras"])
        for k, v in (s.get("extras") or {}).items():
            if v is None:
                extras.pop(k, None)
            else:
                extras[k] = v
        ex = []
        for k, v in extras.items():
            v = str(v).replace("{core}", core)
            if k == "IME":
                v = "{ime}"  # filled in with the device's real keyboard at launch
            if k == "APK":
                v = "{apk}"  # filled in with RetroArch's real install path at launch
            ex.append({"key": k, "kind": "string", "value": v})
        players.append({
            "name": "RetroArch - " + str(s["name"]),
            "retroarch": [ra["builds"][b]["app"] for b in s["builds"] if b in ra["builds"]],
            "activity": s.get("activity", ra["activity"]),
            "core": core,
            "extras": ex,
            "flags": s.get("flags", ra["launches"][s["launch"]]["flags"]),
            "files": exts(s["files"]),
        })
    return players


def main(src):
    ra = yaml.safe_load(open(os.path.join(src, "retroarch.yaml")))
    platforms, skipped = [], 0
    used_folders = set()
    for fn in sorted(os.listdir(src)):
        if not fn.endswith(".yaml") or fn == "retroarch.yaml":
            continue
        pid = fn[:-5]
        doc = yaml.safe_load(open(os.path.join(src, fn)))
        if doc.get("retired"):
            continue
        players = []
        for item in doc.get("players") or []:
            if "retroarch" in item:
                players += ra_players(item, doc.get("retroarch") or {}, ra)
            else:
                p = app_player(item)
                if p:
                    players.append(p)
                else:
                    skipped += 1
        if not players:
            continue
        files = set()
        for p in players:
            files.update(p.get("files", []))
        ignore = set(exts(as_list(doc.get("ignore"))))
        plat = {
            "id": pid,
            "name": doc["name"],
            "folders": [pid] + [str(f) for f in as_list(doc.get("folders"))] + EXTRA_FOLDERS.get(pid, []),
            "extensions": sorted(files - ignore),
            "players": players,
        }
        libretro = (doc.get("scrape") or {}).get("libretro")
        if libretro:
            plat["thumbnails"] = libretro
        platforms.append(plat)

    # A folder name should only ever belong to one platform.
    for plat in platforms:
        unique = []
        for f in plat["folders"]:
            if f.lower() not in used_folders:
                used_folders.add(f.lower())
                unique.append(f)
        plat["folders"] = unique

    with open(OUT, "w") as fh:
        json.dump({"format": 1, "platforms": platforms}, fh, separators=(",", ":"), ensure_ascii=False)
    print(f"{len(platforms)} platforms, {sum(len(p['players']) for p in platforms)} players "
          f"({skipped} skipped: need scraped game ids) -> {os.path.relpath(OUT, ROOT)}")


if __name__ == "__main__":
    main(sys.argv[1])
