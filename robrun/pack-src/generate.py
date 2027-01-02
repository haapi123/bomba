#!/usr/bin/env python3
"""Rysuje całą paczkę TXT do ../pack. Uruchom po zmianie przedmiotów w Items.java / Weapons.java / Cars.java:

    python3 pack-src/generate.py

Wymaga Pillow. Lista przedmiotów i ich materiałów pochodzi prosto z kodu Javy, więc nic się nie rozjeżdża.
vanilla_items.json to definicje wyglądu z gry: gracz widzi je, gdy przedmiot nie ma znacznika ROB RUN.
"""
import json, re, shutil
from collections import defaultdict
from pathlib import Path
from PIL import Image

HERE = Path(__file__).parent
SRC = HERE.parent / "src/main/java/pl/robrun"
OUT = HERE.parent / "pack"
A = OUT / "assets"


def rgb(c):
    if c is None: return (0, 0, 0, 0)
    if isinstance(c, tuple): return c if len(c) == 4 else c + (255,)
    c = c.lstrip("#")
    if len(c) == 3: c = "".join(x * 2 for x in c)
    return tuple(int(c[i:i + 2], 16) for i in range(0, 6, 2)) + ((int(c[6:8], 16),) if len(c) == 8 else (255,))


def mul(c, f):
    r, g, b, a = rgb(c)
    return tuple(max(0, min(255, int(v * f))) for v in (r, g, b)) + (a,)


class Img:
    def __init__(s, w=16, h=None, fill=None):
        s.w, s.h = w, h or w
        s.i = Image.new("RGBA", (s.w, s.h), rgb(fill))
        s.p = s.i.load()

    def px(s, x, y, c):
        if 0 <= x < s.w and 0 <= y < s.h: s.p[x, y] = rgb(c)
        return s

    def r(s, x, y, w, h, c):
        for i in range(x, x + w):
            for j in range(y, y + h): s.px(i, j, c)
        return s

    def l(s, x1, y1, x2, y2, c, t=1):
        n = max(abs(x2 - x1), abs(y2 - y1), 1)
        for i in range(n + 1): s.r(round(x1 + (x2 - x1) * i / n), round(y1 + (y2 - y1) * i / n), t, t, c)
        return s

    def e(s, cx, cy, rx, ry, c):
        for x in range(s.w):
            for y in range(s.h):
                if ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 <= 1: s.px(x, y, c)
        return s

    def bevel(s, x, y, w, h, c, d=.25):
        s.r(x, y, w, h, c).r(x, y, w, 1, mul(c, 1 + d)).r(x, y, 1, h, mul(c, 1 + d))
        return s.r(x, y + h - 1, w, 1, mul(c, 1 - d)).r(x + w - 1, y, 1, h, mul(c, 1 - d))

    def finish(s, outline="#16141c"):
        """Jasna krawędź z lewej u góry, ciemna z prawej u dołu i obrys — styl ikon Minecrafta."""
        src = s.i.copy().load()
        solid = lambda x, y: 0 <= x < s.w and 0 <= y < s.h and src[x, y][3] > 0
        for x in range(s.w):
            for y in range(s.h):
                if solid(x, y):
                    if not solid(x, y - 1) or not solid(x - 1, y): s.p[x, y] = mul(src[x, y], 1.18)
                    elif not solid(x, y + 1) or not solid(x + 1, y): s.p[x, y] = mul(src[x, y], .78)
                elif outline and any(solid(x + a, y + b) for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1))): s.p[x, y] = rgb(outline)
        return s

    def save(s, path):
        f = A / path
        f.parent.mkdir(parents=True, exist_ok=True)
        s.i.save(f, optimize=True)


def dump(path, data):
    f = A / path
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")))


# ---------------------------------------------------------------- ikony przedmiotów
U, E_, L = "#4fd06b", "#b56cf0", "#ffb52e"      # kolory rzadkości
STEEL, DARK, GOLD, WOOD = "#9aa3ad", "#3a3f48", "#f2c230", "#8a5a32"
I = lambda: Img(16)


def bottle(c, cap=DARK): return I().r(7, 1, 2, 2, cap).r(7, 3, 2, 3, mul(c, 1.2)).r(5, 6, 6, 8, c).r(6, 8, 4, 3, "#f4ead0")
def book(c, mark): return I().r(3, 2, 10, 12, c).r(3, 12, 10, 2, "#efe6cf").r(3, 2, 2, 12, mul(c, .7)).r(7, 5, 4, 4, mark)
def card(c, stripe, chip=None):
    i = I().r(2, 4, 12, 8, c).r(2, 6, 12, 2, stripe)
    return i.r(3, 9, 3, 2, chip) if chip else i
def key(c, teeth=2):
    i = I().r(2, 5, 6, 6, c).r(4, 7, 2, 2, None).r(8, 7, 6, 2, c)
    for t in range(teeth): i.r(13 - t * 2, 9, 1, 2, c)
    return i
def decoder(c): return I().r(2, 4, 12, 9, "#2b2f3a").r(3, 5, 7, 4, c).r(4, 6, 3, 1, "#fff").r(11, 5, 2, 2, c).r(3, 10, 2, 2, STEEL).r(6, 10, 2, 2, STEEL).r(9, 10, 4, 2, mul(c, .6)).r(12, 1, 1, 3, STEEL)
def fuse(c): return I().r(5, 2, 6, 2, STEEL).r(5, 12, 6, 2, STEEL).r(5, 4, 6, 8, c).r(6, 5, 1, 6, mul(c, 1.5)).l(8, 5, 9, 8, "#fff").l(9, 8, 8, 11, "#fff")
def wart(c): return I().r(3, 6, 10, 8, "#b08a55").r(5, 4, 6, 2, "#8f6c3e").r(4, 2, 2, 3, c).r(7, 1, 2, 4, c).r(10, 2, 2, 3, c).r(6, 9, 4, 3, c)
def crystal(c): return I().r(7, 1, 3, 12, c).r(4, 5, 3, 8, mul(c, .8)).r(10, 4, 3, 9, mul(c, .9)).r(3, 12, 11, 2, "#6b6f7a").r(8, 2, 1, 8, mul(c, 1.5)).r(5, 6, 1, 5, mul(c, 1.3))
def badge(c): return I().r(4, 2, 8, 9, c).r(5, 11, 6, 2, c).r(7, 13, 2, 1, c).r(7, 4, 2, 6, "#1d2b5c").r(5, 6, 6, 2, "#1d2b5c")
def camera(c): return I().r(2, 4, 12, 9, DARK).r(3, 2, 4, 2, STEEL).e(8.5, 8.5, 3.6, 3.6, c).e(8.5, 8.5, 1.8, 1.8, "#0e1a2b").px(7, 7, "#fff").r(12, 5, 1, 1, "#f33")
def ring(c, gem): return I().e(7.5, 9.5, 4.6, 4.6, c).e(7.5, 9.5, 2.6, 2.6, None).r(6, 2, 4, 4, gem).px(7, 3, "#fff")
def watch(c, face): return I().r(6, 1, 4, 14, mul(c, .8)).e(7.5, 7.5, 4.2, 4.2, c).e(7.5, 7.5, 2.8, 2.8, face).l(7, 7, 7, 5, "#111").l(7, 7, 9, 7, "#111")
def title(c): return I().r(3, 1, 10, 14, "#efe2bd").r(5, 3, 6, 1, "#7a6a48").r(5, 5, 6, 1, "#a8946a").r(5, 7, 5, 1, "#a8946a").e(9.5, 11.5, 2.3, 2.3, c)
def statue(c, arms=True):
    i = I().r(4, 13, 8, 2, mul(c, .7)).r(6, 6, 4, 7, c).r(6, 2, 4, 3, c).r(7, 5, 2, 1, c)
    return i.r(4, 7, 2, 4, c).r(10, 7, 2, 4, c) if arms else i
def bar(c): return I().r(4, 5, 10, 3, mul(c, 1.15)).r(2, 8, 12, 4, c).r(3, 6, 2, 2, mul(c, 1.3)).r(5, 9, 6, 1, mul(c, .75))
def crate(c, mark): return I().r(2, 3, 12, 11, c).r(2, 3, 12, 1, mul(c, .6)).r(2, 13, 12, 1, mul(c, .6)).r(2, 3, 1, 11, mul(c, .6)).r(13, 3, 1, 11, mul(c, .6)).l(3, 4, 12, 12, mul(c, .75)).r(6, 7, 4, 3, mark)
def notes():
    i = I()
    for k, y in enumerate((9, 6, 3)): i.r(2, y, 12, 4, mul("#58b368", .8 + k * .12)).r(7, y, 2, 4, "#efe6cf").r(3, y + 1, 1, 1, "#d9f5c8").r(12, y + 1, 1, 1, "#d9f5c8")
    return i


ICONS = {
    "phone": lambda: I().r(4, 1, 8, 14, "#22252e").r(5, 3, 6, 9, "#37b7ff").r(5, 3, 6, 2, "#ff6b4a").r(6, 6, 1, 1, "#fff").r(8, 6, 2, 1, "#fff").r(6, 8, 1, 1, "#ffd24a").r(8, 8, 2, 1, "#fff").r(7, 13, 2, 1, "#777"),
    "locked": lambda: I().r(5, 3, 6, 5, STEEL).r(7, 5, 2, 3, None).r(4, 7, 8, 7, "#5a5f6b").r(7, 9, 2, 3, "#22252e"),
    "cash": notes,
    "chips": lambda: I().e(6, 10, 4.5, 4.5, "#d93b3b").e(6, 10, 2.2, 2.2, "#fff").e(10.5, 5.5, 4, 4, "#2f62d9").e(10.5, 5.5, 2, 2, "#fff").px(6, 6, "#fff").px(2, 10, "#fff").px(10, 2, "#fff").px(14, 5, "#fff"),
    "lockpick": lambda: I().l(3, 12, 11, 4, STEEL).l(11, 4, 13, 5, STEEL).r(1, 11, 4, 4, "#c0392b").l(6, 14, 14, 9, mul(STEEL, .8)),
    "mini_drill": lambda: I().r(3, 4, 7, 5, "#e0a21b").r(4, 9, 3, 5, DARK).r(10, 5, 2, 3, STEEL).r(12, 6, 3, 1, "#d7dde3").r(4, 5, 4, 1, "#ffd56b").r(7, 10, 1, 2, "#c0392b"),
    "drill": lambda: I().r(1, 3, 8, 8, "#c0392b").r(2, 4, 5, 2, "#ff8a73").r(9, 5, 3, 4, STEEL).r(12, 6, 2, 2, "#e8edf1").r(14, 6, 1, 1, "#fff").r(2, 11, 2, 4, DARK).r(7, 11, 2, 4, DARK).r(3, 7, 4, 2, "#2b2f3a"),
    "glass_cutter": lambda: I().l(3, 12, 9, 6, "#2f62d9", 2).r(10, 4, 3, 3, STEEL).r(12, 2, 2, 2, "#8ff3ff").px(13, 2, "#fff"),
    "usb": lambda: I().r(5, 6, 6, 9, "#22252e").r(6, 2, 4, 4, "#d7dde3").r(7, 3, 1, 1, "#555").r(6, 8, 4, 3, "#39e07a").px(7, 9, "#0b3").r(7, 13, 2, 1, "#f33"),
    "camera_u": lambda: camera("#3f9a57"), "camera_e": lambda: camera("#8d4fd1"),
    "deposit_keys": lambda: I().e(7.5, 4, 3.6, 3, GOLD).e(7.5, 4, 2, 1.6, None).r(4, 7, 2, 7, "#d9b04a").r(5, 12, 2, 1, "#d9b04a").r(8, 7, 2, 6, STEEL).r(9, 11, 2, 1, STEEL).r(11, 6, 2, 6, "#c98a3b"),
    "decoder_u": lambda: decoder(U), "decoder_e": lambda: decoder(E_), "decoder_l": lambda: decoder(L),
    "fuse_u": lambda: fuse(U), "fuse_e": lambda: fuse(E_), "fuse_l": lambda: fuse(L),
    "radio": lambda: I().r(5, 4, 7, 11, "#22252e").r(10, 1, 1, 3, STEEL).r(6, 5, 5, 3, "#37b7ff").r(6, 9, 5, 1, "#555").r(6, 11, 5, 1, "#555").r(6, 13, 2, 1, "#f33"),
    "medkit": lambda: I().r(2, 4, 12, 10, "#e9ecef").r(6, 2, 4, 2, DARK).r(7, 6, 2, 6, "#e03131").r(5, 8, 6, 2, "#e03131"),
    "smoke": lambda: I().r(5, 5, 6, 9, "#5f7a4b").r(6, 3, 4, 2, STEEL).r(10, 2, 1, 5, STEEL).r(5, 8, 6, 2, "#e9ecef"),
    "evidence": lambda: I().r(2, 3, 12, 11, "#cfe4f2").r(2, 3, 12, 2, "#e03131").r(5, 7, 6, 5, "#8aa0ae").r(6, 8, 2, 3, DARK),
    "yacht_key": lambda: key("#37b7ff"), "safe_key": lambda: key(U), "room_key": lambda: key(E_, 3),
    "keycard": lambda: card(L, "#3a2b10", "#fff"), "id_card": lambda: card("#e9ecef", "#1d2b5c", L), "master_key": lambda: key("#ff5c5c", 3),
    "cuffs": lambda: I().e(4.5, 9, 3.5, 3.5, STEEL).e(4.5, 9, 1.8, 1.8, None).e(11.5, 6, 3.5, 3.5, STEEL).e(11.5, 6, 1.8, 1.8, None).l(7, 8, 9, 7, "#e8edf1"),
    "police_menu": lambda: I().r(3, 2, 10, 13, "#1d2b5c").r(4, 4, 8, 8, "#9ad0ff").r(5, 5, 4, 1, "#1d2b5c").r(5, 7, 6, 1, "#1d2b5c").r(5, 9, 5, 1, "#e03131").r(6, 1, 4, 2, STEEL),
    "badge_sgt": lambda: badge("#c9d1d9"), "badge_lt": lambda: badge("#e08b4f"), "badge_cpt": lambda: badge(GOLD),
    "ammo_pistol": lambda: ammo(4, 7, "#d9a441"), "ammo_rifle": lambda: ammo(3, 11, "#d9a441"), "ammo_shotgun": lambda: ammo(4, 9, "#c0392b"), "ammo_sniper": lambda: ammo(2, 13, "#e0b86a"),
    "mask": lambda: I().r(4, 2, 8, 12, "#22222a").r(3, 4, 10, 9, "#22222a").r(4, 6, 8, 3, "#d9a77c").r(5, 7, 2, 1, "#fff").r(9, 7, 2, 1, "#fff").px(6, 7, "#111").px(9, 7, "#111").r(6, 11, 4, 1, "#111"),
    "old_phone": lambda: I().r(5, 2, 6, 13, "#3b5b7a").r(6, 4, 4, 3, "#a7d48f").r(6, 8, 1, 1, "#eee").r(8, 8, 1, 1, "#eee").r(6, 10, 1, 1, "#eee").r(8, 10, 1, 1, "#eee").r(6, 12, 3, 1, "#eee").r(10, 1, 1, 1, "#222"),
    "wallet": lambda: I().r(2, 5, 12, 9, "#7a4a28").r(3, 3, 9, 3, "#58b368").r(10, 8, 4, 3, "#5b3519").px(11, 9, GOLD),
    "snacks": lambda: I().r(3, 2, 10, 13, "#e8452c").r(3, 2, 10, 2, "#ffd24a").r(5, 6, 6, 5, "#ffd24a").r(6, 7, 4, 2, "#e8452c"),
    "cigars": lambda: I().r(2, 9, 12, 5, WOOD).r(3, 4, 2, 6, "#6b3e1f").r(7, 3, 2, 7, "#6b3e1f").r(11, 4, 2, 6, "#6b3e1f").r(3, 6, 2, 1, GOLD).r(7, 5, 2, 1, GOLD).r(11, 6, 2, 1, GOLD),
    "battery": lambda: I().r(2, 5, 12, 9, "#2b2f3a").r(3, 3, 3, 2, "#e03131").r(10, 3, 3, 2, STEEL).r(3, 8, 10, 3, "#e0a21b").r(4, 9, 2, 1, "#111").r(10, 9, 2, 1, "#111"),
    "toolbox": lambda: I().r(1, 7, 14, 7, "#c0392b").r(5, 3, 6, 2, DARK).r(5, 4, 1, 3, DARK).r(10, 4, 1, 3, DARK).r(1, 9, 14, 1, "#8e2a1f").r(7, 8, 2, 3, GOLD),
    "painkillers": lambda: I().r(4, 5, 8, 10, "#f08c2e").r(4, 2, 8, 3, "#fff").r(5, 7, 6, 5, "#fff").r(7, 8, 2, 3, "#e03131"),
    "silverware": lambda: I().r(3, 2, 1, 5, "#dfe6ec").r(5, 2, 1, 5, "#dfe6ec").r(7, 2, 1, 5, "#dfe6ec").r(3, 6, 5, 2, "#dfe6ec").r(5, 8, 1, 7, "#c4cdd6").r(10, 2, 3, 7, "#dfe6ec").r(11, 9, 1, 6, "#c4cdd6"),
    "laptop": lambda: I().r(3, 2, 10, 8, "#2b2f3a").r(4, 3, 8, 6, "#2f62d9").r(7, 4, 2, 4, GOLD).r(1, 11, 14, 3, STEEL).r(3, 12, 10, 1, "#555"),
    "console": lambda: I().r(2, 3, 12, 11, "#6a4fd1").r(4, 5, 8, 4, "#22252e").r(5, 6, 3, 2, "#39e07a").r(4, 11, 2, 2, "#e03131").r(10, 11, 2, 2, GOLD),
    "golden_bottle": lambda: bottle(GOLD, "#7a1f1f"), "crystal_bottle": lambda: bottle("#8fdcf2"), "serum": lambda: bottle("#f29bd0", "#fff"), "perfume": lambda: I().r(7, 1, 2, 2, GOLD).r(6, 3, 4, 2, STEEL).r(3, 5, 10, 9, "#f0a8c8").r(5, 7, 6, 4, "#fff"),
    "multitool": lambda: I().r(3, 6, 5, 9, "#c0392b").l(8, 7, 13, 2, "#dfe6ec", 2).r(8, 9, 6, 2, "#c4cdd6").r(5, 9, 1, 3, "#fff").r(4, 10, 3, 1, "#fff"),
    "field_stove": lambda: I().r(3, 9, 10, 5, "#4d6b3c").r(4, 7, 8, 2, DARK).r(5, 3, 2, 4, "#ff9b2e").r(8, 2, 2, 5, "#ffcf4a").r(10, 4, 1, 3, "#ff9b2e").r(7, 11, 2, 2, STEEL),
    "pressure_monitor": lambda: I().r(1, 6, 8, 8, "#dfe6ec").r(2, 7, 6, 3, "#9fe0a8").r(3, 8, 1, 1, "#133").r(5, 8, 2, 1, "#133").r(10, 2, 5, 7, "#2f62d9").l(9, 11, 12, 9, DARK).r(3, 11, 2, 2, "#e03131"),
    "drone_controller": lambda: I().r(1, 6, 14, 7, "#2b2f3a").e(4.5, 9, 2, 2, STEEL).e(11.5, 9, 2, 2, STEEL).r(6, 2, 4, 4, "#37b7ff").r(7, 9, 2, 2, "#39e07a"),
    "gold_revolver": lambda: I().r(2, 4, 12, 3, GOLD).r(4, 6, 5, 3, "#d99a1a").r(2, 8, 4, 6, WOOD).r(13, 3, 1, 1, GOLD),
    "earrings": lambda: I().e(4.5, 5, 2.5, 2.5, GOLD).e(4.5, 5, 1.2, 1.2, None).e(11.5, 5, 2.5, 2.5, GOLD).e(11.5, 5, 1.2, 1.2, None).r(3, 8, 3, 5, "#7ff0ff").r(10, 8, 3, 5, "#7ff0ff").px(4, 9, "#fff").px(11, 9, "#fff"),
    "ring": lambda: ring(GOLD, "#7ff0ff"), "pride_ring": lambda: ring("#ffe08a", "#e0315b"),
    "watch": lambda: watch("#8b929c", "#fff"), "polex": lambda: watch(GOLD, "#1d6b46"),
    "compressor": lambda: I().e(7.5, 9, 6, 4.5, "#e0a21b").r(4, 2, 7, 4, DARK).r(5, 3, 2, 2, "#fff").r(3, 13, 2, 2, DARK).r(10, 13, 2, 2, DARK).r(11, 6, 4, 1, "#c0392b"),
    "steering_wheel": lambda: I().e(7.5, 7.5, 6.6, 6.6, "#22252e").e(7.5, 7.5, 4.8, 4.8, None).r(2, 7, 11, 2, "#c0392b").r(7, 8, 2, 6, "#c0392b").r(6, 6, 4, 4, GOLD),
    "platinum_disc": lambda: I().e(7.5, 7.5, 7, 7, "#dfe6ec").e(7.5, 7.5, 5, 5, "#b9c3cc").e(7.5, 7.5, 2.6, 2.6, GOLD).px(7, 7, "#111"),
    "card_deck": lambda: I().r(2, 4, 8, 11, "#fff").r(6, 1, 8, 11, "#fff").r(7, 2, 6, 9, "#c0392b").r(3, 6, 2, 2, "#111"),
    "mystic_deck": lambda: I().r(2, 4, 8, 11, "#5b2b8a").r(6, 1, 8, 11, "#3c1a63").r(8, 4, 4, 4, GOLD).r(9, 5, 2, 2, "#fff"),
    "figure": lambda: I().r(4, 13, 8, 2, DARK).r(6, 2, 4, 4, "#f3c9a5").r(6, 1, 4, 2, "#e0315b").r(5, 6, 6, 4, "#2f62d9").r(6, 10, 2, 3, "#ffd24a").r(8, 10, 2, 3, "#ffd24a"),
    "gold_bar": lambda: bar(GOLD), "ruby": lambda: I().r(2, 7, 12, 8, "#3a2230").r(3, 8, 10, 3, "#6b3a52").r(5, 3, 6, 5, "#e0315b").r(6, 2, 4, 1, "#ff7d9c").r(7, 8, 2, 1, "#a31d40").px(6, 4, "#fff"),
    "necklace": lambda: I().l(2, 1, 6, 9, GOLD).l(13, 1, 9, 9, GOLD).r(6, 9, 4, 5, "#4f7bff").px(7, 10, "#fff"),
    "maiden_statue": lambda: statue("#c9ccd1"), "cat_statue": lambda: I().r(4, 13, 8, 2, "#b5851a").r(5, 7, 6, 6, GOLD).r(4, 3, 7, 5, GOLD).r(4, 1, 2, 2, GOLD).r(9, 1, 2, 2, GOLD).r(5, 5, 1, 1, "#111").r(9, 5, 1, 1, "#111").r(11, 3, 2, 5, GOLD), "deity_statue": lambda: statue("#4fae8c", False).r(3, 7, 10, 2, "#4fae8c").px(7, 3, GOLD).px(8, 3, GOLD),
    "painting": lambda: I().r(1, 2, 14, 12, GOLD).r(3, 4, 10, 8, "#7db8e8").r(3, 9, 10, 3, "#4f8a4a").e(10, 6, 1.6, 1.6, "#ffe08a").r(5, 7, 2, 4, "#e0315b"),
    "retro_magazine": lambda: book("#e0315b", "#ffe08a"), "comic": lambda: book("#2f62d9", "#39e07a"), "sport_card": lambda: I().r(3, 1, 10, 14, "#fff").r(4, 2, 8, 9, "#37b7ff").r(7, 4, 2, 2, "#f3c9a5").r(6, 6, 4, 5, "#e03131").r(4, 12, 8, 2, GOLD),
    "goods": lambda: I().r(2, 5, 12, 10, "#7d6a4a").r(5, 2, 6, 3, "#64553a").r(2, 9, 12, 2, "#e0c21b").r(3, 9, 2, 2, "#111").r(7, 9, 2, 2, "#111").r(11, 9, 2, 2, "#111"),
    "wart_u": lambda: wart("#b3263a"), "wart_e": lambda: wart(E_), "wart_l": lambda: wart(L),
    "crystal_u": lambda: crystal("#63d6ff"), "crystal_e": lambda: crystal("#c27bff"), "crystal_l": lambda: crystal("#ffc94a"),
    "premium_crate": lambda: crate("#5d4a8a", L), "crate": lambda: crate("#9a7342", "#c0392b"), "money_bag": notes,
    "reagent": lambda: I().r(3, 4, 10, 11, "#e0a21b").r(5, 1, 6, 3, DARK).r(5, 7, 6, 5, "#22252e").r(7, 8, 2, 3, "#39e07a").r(3, 5, 10, 1, "#ffd56b"),
    "title_1": lambda: title(U), "title_2": lambda: title(E_), "title_3": lambda: title(L), "settlement_title": lambda: title("#e03131").r(5, 1, 6, 2, GOLD),
    "trailer_kit": lambda: I().r(1, 5, 14, 7, "#e9ecef").r(1, 8, 14, 1, "#37b7ff").r(3, 6, 3, 2, "#9ad0ff").r(9, 6, 3, 5, "#8a5a32").e(4.5, 13, 1.6, 1.6, "#222").e(11, 13, 1.6, 1.6, "#222"),
    "workshop_kit": lambda: I().r(1, 6, 14, 9, "#a3745a").r(0, 4, 16, 3, DARK).r(4, 9, 8, 6, STEEL).r(4, 10, 8, 1, "#666").r(4, 12, 8, 1, "#666"),
    "house_kit": lambda: I().r(2, 8, 12, 7, "#e6cf9c").l(7, 1, 0, 8, "#8e3a2a", 2).l(7, 1, 14, 8, "#8e3a2a", 2).r(4, 5, 8, 4, "#e6cf9c").r(7, 10, 3, 5, WOOD).r(3, 10, 3, 2, "#9ad0ff").r(11, 10, 2, 2, "#9ad0ff"),
    "up_fan": lambda: I().e(7.5, 7.5, 7, 7, DARK).e(7.5, 7.5, 6, 6, "#c9d1d9").l(3, 4, 12, 11, "#37b7ff", 2).l(12, 3, 3, 11, "#37b7ff", 2).r(7, 7, 2, 2, "#222"),
    "up_pump": lambda: I().r(2, 7, 9, 7, "#2f62d9").r(11, 9, 4, 3, STEEL).r(4, 3, 3, 4, STEEL).r(4, 9, 3, 3, "#9ad0ff").r(13, 12, 1, 3, "#63d6ff"),
    "up_lamp": lambda: I().r(7, 0, 2, 4, DARK).r(2, 4, 12, 3, "#6b6f7a").r(3, 7, 10, 2, "#d58bff").l(4, 10, 3, 14, "#b56cf0").l(7, 10, 7, 14, "#b56cf0").l(11, 10, 12, 14, "#b56cf0"),
}


def ammo(w, h, c):
    i = I()
    n = {2: 1, 3: 3, 4: 3}[w]
    for k in range(n):
        x = 2 + k * 4 if n == 3 else 6
        ww = 3 if n == 3 else 4
        i.r(x, 15 - h, ww, h, c).r(x, 15 - h, ww, max(2, h // 3), "#b5643c" if c != "#c0392b" else c).r(x, 13, ww, 2, mul(c, .75) if c != "#c0392b" else GOLD)
    return i


# ---------------------------------------------------------------- broń (32×32, lufa w prawo)
def gun(barrel, body, mag, stock, scope, c1, c2, accent):
    """barrel/body/mag/stock/scope: wymiary części; c1 korpus, c2 dodatki."""
    i = Img(32)
    x0 = 3 if stock else 7
    bx = x0 + (8 if stock else 0)
    if stock: i.r(x0, 13, stock, 3, c2).r(x0, 12, 3, 7, c2)
    i.r(bx, 11, body, 5, c1).r(bx, 11, body, 1, mul(c1, 1.35)).r(bx + 2, 13, body - 4, 1, accent)
    i.r(bx + body, 12, barrel, 2, mul(c1, .75)).r(bx + body + barrel - 2, 11, 2, 4, mul(c1, .6))
    i.r(bx + 1, 16, 3, 6, c2).r(bx, 20, 3, 3, c2)                       # chwyt
    i.r(bx + 4, 16, 3, 1, mul(c1, .6)).px(bx + 6, 17, mul(c1, .6))      # spust
    if mag:
        mw, mh = mag
        i.r(bx + body - mw - 1, 16, mw, mh, mul(c1, .8)).r(bx + body - mw - 1, 15 + mh, mw, 1, accent)
    if barrel > 6: i.r(bx + body, 14, barrel // 2, 2, c2)
    if scope: i.r(bx + 2, 7, scope, 3, "#1c1f26").r(bx + 3, 10, 1, 1, "#1c1f26").r(bx + scope, 10, 1, 1, "#1c1f26").r(bx + 1 + scope, 7, 1, 3, "#63d6ff")
    else: i.r(bx + body - 2, 10, 1, 1, "#1c1f26").r(bx + 1, 10, 1, 1, "#1c1f26")
    return i


BLK, GUNM, TAN, GRN, WD = "#33373f", "#59606b", "#b79a6a", "#5d6b45", "#8a5a32"
GUNS = {
    "cb45": (4, 10, None, 0, 0, GUNM, "#26282e", "#c9d1d9"), "mc10": (3, 11, (3, 9), 0, 0, BLK, "#26282e", "#8b929c"),
    "dp9": (4, 11, (3, 7), 5, 0, GUNM, BLK, "#37b7ff"), "jp7": (4, 11, (3, 8), 5, 0, BLK, GUNM, "#e03131"),
    "pdw90": (3, 14, (8, 3), 5, 5, GRN, BLK, "#a7d48f"), "scalar": (4, 11, (3, 9), 6, 4, TAN, BLK, "#fff"),
    "harris500": (10, 8, None, 8, 0, GUNM, WD, "#c98a3b"), "ordr12": (9, 9, (4, 3), 8, 0, BLK, GRN, "#e0a21b"),
    "tag12": (7, 10, (5, 6), 8, 0, BLK, "#26282e", "#e03131"), "kl545": (8, 10, (4, 7), 8, 0, BLK, WD, "#c98a3b"),
    "rc556": (8, 10, (3, 7), 8, 4, BLK, GUNM, "#8b929c"), "starh": (8, 10, (4, 6), 8, 5, TAN, "#7d6a4a", "#fff"),
    "lbr44": (10, 8, None, 8, 0, GOLD, WD, "#fff"), "reaper": (9, 9, (4, 6), 8, 7, "#3b2f4a", BLK, E_),
    "drm14": (10, 8, (4, 5), 8, 7, GRN, WD, "#a7d48f"), "vulture": (11, 8, (4, 4), 8, 8, GUNM, BLK, L),
    "lm249": (8, 11, (7, 7), 8, 0, GRN, BLK, "#e0a21b"),
}

# ---------------------------------------------------------------- auta 3D
PALETTE = {"body": 0, "dark": 1, "tire": 2, "hub": 3, "glass": 4, "seat": 5, "light": 6, "tail": 7, "trim": 8, "red": 9, "blue": 10, "white": 11, "floor": 12, "bodyd": 13, "bodyl": 14}
CARS = {"spark": ("#f4c21f", "#22252e"), "van": ("#8c5a33", "#d9c9a5"), "kobra": ("#d42b2b", "#f5f5f5"), "buletti": ("#ff7a1a", "#1b1b22"), "police": ("#1f3fa8", "#f2f4f7")}


def palette(body, trim):
    cols = {"body": body, "dark": "#1a1c22", "tire": "#17171b", "hub": "#c4cbd3", "glass": (150, 215, 255, 90), "seat": "#4a2e22", "light": "#fff6c2", "tail": "#ff2f2f",
            "trim": trim, "red": "#ff2020", "blue": "#2a6bff", "white": "#f2f4f7", "floor": "#2c2f37", "bodyd": mul(body, .78), "bodyl": mul(body, 1.12)}
    i = Img(16)
    for n, k in PALETTE.items(): i.r(k % 4 * 4, k // 4 * 4, 4, 4, cols[n])
    return i


def car(kind):
    el = []

    def box(x1, y1, z1, x2, y2, z2, c, **faces):
        f = {}
        for side in ("north", "south", "east", "west", "up", "down"):
            k = PALETTE[faces.get(side, c)]
            f[side] = {"uv": [k % 4 * 4 + 1, k // 4 * 4 + 1, k % 4 * 4 + 3, k // 4 * 4 + 3], "texture": "#p"}
        el.append({"from": [x1, y1, z1], "to": [x2, y2, z2], "faces": f})

    van, sport = kind == "van", kind in ("kobra", "buletti")
    k = .65 if van else 1          # van jest wyższy, więc dolne części spłaszczamy
    for z in (2.2, 11.3):          # koła: front auta to +Z
        for x in (0.2, 13.6): box(x, 0, z, x + 2.2, 5.6 * k, z + 2.6, "tire"), box(x - .05, 1.6 * k, z + .8, x + 2.25, 4 * k, z + 1.8, "hub")
    box(1, 2.2 * k, .6, 15, 7.4 * k, 15.4, "body", down="dark", north="bodyd", south="bodyl")
    box(1.3, 1.6 * k, .3, 14.7, 3.4 * k, 15.7, "dark")
    box(.9, 5 * k, 1, 15.1, 5.7 * k, 15, "trim")
    box(2, 5 * k, 15.3, 4.6, 6.6 * k, 15.75, "light"), box(11.4, 5 * k, 15.3, 14, 6.6 * k, 15.75, "light")
    box(1.6, 5.2 * k, .3, 4.4, 6.4 * k, .7, "tail"), box(11.6, 5.2 * k, .3, 14.4, 6.4 * k, .7, "tail")
    if van:
        box(1, 4.8, .6, 15, 14.5, 6, "body", north="bodyd", up="trim")
        box(3, 7, .4, 7.8, 13, .65, "trim"), box(8.2, 7, .4, 13, 13, .65, "trim")
        for x in (1, 14.1): box(x, 4.8, 6, x + .9, 7, 11, "bodyl", up="trim")       # kabina bez dachu: kierowca widzi drogę
        box(1.9, 4.7, 6, 14.1, 4.9, 10.8, "floor"), box(5.6, 4.9, 6.8, 10.4, 5.4, 8.8, "seat"), box(5.6, 4.9, 6.1, 10.4, 8, 6.8, "seat")
        box(1.2, 4.8, 10.8, 14.8, 6.8, 15, "bodyl"), box(2, 6.8, 10.9, 14, 9.6, 11.1, "glass")
        for x in (1.5, 13.9): box(x, 6.6, 10.8, x + .6, 10, 11.2, "trim")
        box(1.5, 9.6, 10.8, 14.5, 10, 11.2, "trim"), box(6.2, 6, 10.2, 9.8, 7.1, 10.5, "dark")
    else:
        box(1.4, 7.4, 10.6, 14.6, 8.8, 15, "bodyl", south="body"), box(1.4, 7.4, .8, 14.6, 8.8, 3.6, "bodyl", north="bodyd")
        for x in (1, 14.1): box(x, 7.4, 3.4, x + .9, 9.6, 10.8, "body", up="trim")
        box(1.9, 7.3, 3.6, 14.1, 7.5, 10.6, "floor")
        box(5.6, 7.5, 6.4, 10.4, 8.3, 8.6, "seat"), box(5.6, 7.5, 5.8, 10.4, 11.6, 6.4, "seat")     # kierowca siedzi na środku
        box(3, 7.5, 3.8, 13, 8.3, 5, "seat")
        box(2, 8.8, 10.5, 14, 13, 10.75, "glass"), box(1.6, 8.6, 10.4, 2.1, 13.4, 10.9, "dark"), box(13.9, 8.6, 10.4, 14.4, 13.4, 10.9, "dark"), box(1.6, 13, 10.4, 14.4, 13.5, 10.9, "dark")
        box(6.2, 8.8, 9.9, 9.8, 10.6, 10.2, "dark")
        if sport:
            box(5.5, 8.8, 10.8, 7, 8.95, 15, "trim"), box(9, 8.8, 10.8, 10.5, 8.95, 15, "trim")
            box(2.4, 8.8, 1.3, 3.2, 11, 1.9, "dark"), box(12.8, 8.8, 1.3, 13.6, 11, 1.9, "dark"), box(1.2, 11, .8, 14.8, 11.6, 2.4, "body")
        if kind == "buletti": box(6.3, 8.8, 11.2, 9.7, 10, 13.2, "dark")
        if kind == "police":
            box(.95, 3.4, 5, 15.05, 7, 9.5, "white")
            for x in (1.6, 13.7): box(x, 8.8, 4.6, x + .7, 14, 5.1, "dark")
            box(1.6, 14, 4.4, 14.4, 14.5, 5.4, "dark"), box(2.2, 14.5, 4.5, 7.6, 15.8, 5.3, "red"), box(8.4, 14.5, 4.5, 13.8, 15.8, 5.3, "blue")
    gui = {"rotation": [28, 45, 0], "translation": [0, 0, 0], "scale": [.42, .3, .82]}
    return {"gui_light": "side", "textures": {"p": f"robrun:item/car_{kind}", "particle": f"robrun:item/car_{kind}"}, "elements": el, "display": {"gui": gui}}


# ---------------------------------------------------------------- bloki miasta
def noise(i, amt=.05):
    for x in range(i.w):
        for y in range(i.h):
            if i.p[x, y][3]: i.p[x, y] = mul(i.p[x, y], 1 + amt * (((x * 7 + y * 13 + x * y) % 5) - 2) / 2)
    return i


def metal(c="#70767f"): return noise(Img(16).bevel(0, 0, 16, 16, c))


def blocks():
    m = lambda n, i: i.save(f"minecraft/textures/block/{n}.png")
    safe = metal("#5c646e").bevel(2, 2, 12, 12, "#78818c").e(6, 7.5, 3, 3, "#2b2f3a").e(6, 7.5, 1.6, 1.6, "#c4cbd3").px(6, 5, "#fff").r(11, 5, 2, 6, "#d9b04a").r(1, 4, 1, 2, "#2b2f3a").r(1, 10, 1, 2, "#2b2f3a")
    m("blast_furnace_front", safe), m("blast_furnace_front_on", safe), m("blast_furnace_side", metal("#5c646e")), m("blast_furnace_top", metal("#666e79"))
    reg = metal("#4a4f59").r(2, 1, 12, 5, "#14161b").r(3, 2, 10, 3, "#39e07a").r(4, 3, 2, 1, "#0b5").r(7, 3, 2, 1, "#0b5").r(10, 3, 2, 1, "#0b5").bevel(1, 9, 14, 6, "#6b727d").r(7, 11, 2, 2, "#16181d")
    for x in range(3, 13, 3): reg.r(x, 7, 2, 1, "#e9ecef")
    m("smoker_front", reg), m("smoker_front_on", reg), m("smoker_side", metal("#4a4f59")), m("smoker_bottom", metal("#33373f"))
    top = metal("#4a4f59")
    for x in range(3, 13, 3):
        for y in range(3, 13, 3): top.r(x, y, 2, 2, "#e9ecef" if (x + y) % 2 else "#ffb52e")
    m("smoker_top", top)
    m("dispenser_front", metal("#2f6fb5").r(2, 2, 12, 6, "#0e1420").r(3, 3, 10, 4, "#9fe8ff").r(4, 4, 5, 1, "#1c5f8a").r(4, 5, 3, 1, "#1c5f8a").r(2, 9, 5, 4, "#c4cbd3").r(3, 10, 1, 1, "#333").r(5, 10, 1, 1, "#333").r(3, 12, 1, 1, "#333").r(5, 12, 1, 1, "#333").r(9, 9, 5, 1, "#14161b").r(9, 12, 5, 2, "#14161b").r(10, 12, 3, 1, "#58b368"))
    m("dropper_front", metal("#d9dce0").bevel(3, 2, 10, 12, "#b3202a").r(5, 4, 6, 3, "#14161b").r(6, 5, 1, 1, "#ff4d4d").r(8, 5, 2, 1, "#ff4d4d").r(5, 9, 2, 1, "#fff").r(9, 9, 2, 1, "#fff").r(5, 11, 2, 1, "#fff").r(9, 11, 2, 1, "#39e07a"))
    pc = metal("#2b2f3a").r(1, 1, 14, 11, "#0c1118").r(2, 2, 12, 9, "#10324a")
    for y, w in ((3, 8), (5, 5), (7, 9), (9, 4)): pc.r(3, y, w, 1, "#39e07a")
    m("observer_front", pc.r(6, 13, 4, 1, "#63d6ff")), m("observer_side", metal("#3a3f48")), m("observer_top", metal("#3a3f48")), m("observer_back", metal("#33373f").r(5, 5, 6, 6, "#1a1c22")), m("observer_back_on", metal("#33373f").r(5, 5, 6, 6, "#1a1c22"))
    m("loom_front", metal("#e4e8ec").r(1, 1, 14, 3, "#c4cbd3").r(2, 2, 3, 1, "#39e07a").r(11, 2, 3, 1, "#e03131").e(7.5, 9.5, 5.4, 5.4, "#8b929c").e(7.5, 9.5, 4, 4, "#2a6bb0").e(7, 10.5, 2.4, 1.8, "#58b368"))
    for n in ("loom_side", "loom_top", "loom_bottom"): m(n, metal("#d3d8dd"))
    box = metal("#8f7a3f")
    for x in range(0, 16, 4):
        for y in range(0, 16, 4): box.bevel(x, y, 4, 4, "#c9a94f", .2).px(x + 2, y + 2, "#3a2b10")
    for n in ("empty", "side", "top"): m(f"chiseled_bookshelf_{n}", box)
    pal = Img(16, fill="#3f8a50")
    for y in range(0, 16, 4): pal.bevel(0, y, 16, 4, "#58b368", .2).r(3, y, 2, 4, "#efe6cf").r(11, y, 2, 4, "#efe6cf")
    m("emerald_block", pal)
    gb = Img(16, fill="#8a6413")
    for y in range(0, 16, 4):
        for x in range(-4 if y % 8 else 0, 16, 8): gb.bevel(max(0, x), y, min(8, x + 8, 16 - max(0, x)), 4, GOLD, .25)
    m("raw_gold_block", gb)
    rack = metal("#3b2f26").r(1, 3, 14, 1, WOOD).r(1, 9, 14, 1, WOOD)
    for y in (4, 10): rack.r(2, y, 11, 2, "#22252e").r(3, y + 2, 2, 2, "#22252e").r(8, y + 2, 2, 2, "#22252e")
    for n in ("front", "side"): m(f"smithing_table_{n}", rack)
    m("smithing_table_top", metal("#54442f"))
    m("copper_block", metal("#444b57").bevel(1, 1, 7, 14, "#59616e").bevel(8, 1, 7, 14, "#59616e").r(6, 6, 1, 4, "#d9b04a").r(9, 6, 1, 4, "#d9b04a"))


# ---------------------------------------------------------------- menu i HUD
def panel(rows):
    h = 114 + rows * 18
    i = Img(176, h).bevel(0, 0, 176, h, "#1b1d26", .5).r(2, 2, 172, h - 4, "#1b1d26")
    for x in range(2, 174): i.px(x, 2, mul("#ff6b4a", .6 + .4 * abs(1 - x / 88))).px(x, 15, "#3a3f50")
    i.r(2, 3, 172, 12, "#262936")
    slot = lambda x, y, c: i.r(x, y, 18, 18, "#0f1016").r(x + 1, y + 1, 17, 17, "#343849").r(x + 1, y + 1, 16, 16, c)
    for r in range(rows):
        for c in range(9): slot(7 + c * 18, 17 + r * 18, "#232633")
    base = 17 + rows * 18 + 13
    for r in range(3):
        for c in range(9): slot(7 + c * 18, base + r * 18, "#1f222d")
    for c in range(9): slot(7 + c * 18, base + 58, "#2a2231")
    return i


LETTERS = {"R": "111.|1..1|1..1|111.|1.1.|1..1|1..1", "O": ".11.|1..1|1..1|1..1|1..1|1..1|.11.", "B": "111.|1..1|1..1|111.|1..1|1..1|111.",
           "U": "1..1|1..1|1..1|1..1|1..1|1..1|.11.", "N": "1..1|11.1|11.1|1.11|1.11|1..1|1..1", " ": "..|..|..|..|..|..|.."}


def logo():
    i = Img(84, 18)
    x = 3
    for ch in "ROB RUN":
        rows = LETTERS[ch].split("|")
        for r, row in enumerate(rows):
            for c, b in enumerate(row):
                if b == "1": i.r(x + c * 2 + (6 - r) // 3, 2 + r * 2, 3, 2, (255, int(70 + r * 20), int(60 + r * 2)))
        x += len(rows[0]) * 2 + 3
    return i.finish("#2a0d0d")


def hud():
    star = lambda c: Img(9).r(4, 0, 1, 2, c).r(3, 2, 3, 1, c).r(0, 3, 9, 1, c).r(1, 4, 7, 1, c).r(2, 5, 5, 1, c).r(2, 6, 5, 1, c).r(1, 7, 2, 1, c).r(6, 7, 2, 1, c)
    face = lambda skin, hat: Img(9).r(1, 1, 7, 7, skin).r(1, 1, 7, 2, hat).r(2, 4, 2, 1, "#111").r(5, 4, 2, 1, "#111")
    icons = [
        Img(9).r(1, 1, 7, 7, "#33333d").r(2, 3, 5, 2, "#d9a77c").px(3, 4, "#111").px(5, 4, "#111"), face("#d9a77c", "#1f3fa8").r(0, 2, 9, 1, "#152a70").px(4, 1, GOLD),
        face("#c98f62", "#a87232").r(0, 2, 9, 1, "#8a5a24").r(2, 6, 5, 2, "#b5332b"), face("#e0b08a", "#5b3a22"),
        star("#ffc22e"), star("#4a4a55"),
        Img(9).r(3, 1, 3, 4, "#ff4040").r(2, 4, 5, 2, "#ff4040").r(1, 7, 7, 1, "#8b929c").px(0, 2, "#ff9a9a").px(8, 2, "#ff9a9a").px(4, 0, "#ff9a9a"),
        Img(9).r(0, 2, 9, 5, "#58b368").r(0, 2, 9, 1, "#8fe09d").r(3, 3, 3, 3, "#efe6cf").r(4, 4, 1, 1, "#3f8a50"),
        Img(9).r(4, 0, 1, 1, "#63d6ff").r(2, 1, 5, 1, "#63d6ff").r(0, 2, 9, 1, "#63d6ff").r(1, 4, 1, 3, "#c9f0ff").r(4, 4, 1, 3, "#c9f0ff").r(7, 4, 1, 3, "#c9f0ff").r(0, 7, 9, 1, "#63d6ff"),
        Img(9).r(1, 2, 1, 4, GOLD).r(4, 1, 1, 5, GOLD).r(7, 2, 1, 4, GOLD).r(1, 4, 7, 3, GOLD).r(1, 7, 7, 1, "#b5851a").px(4, 5, "#e03131"),
    ]
    sheet = Img(90, 9)
    for k, ic in enumerate(icons): sheet.i.paste(ic.i, (k * 9, 0))
    sheet.save("robrun/textures/font/icons.png")
    logo().save("robrun/textures/font/logo.png")
    dump("robrun/font/icons.json", {"providers": [
        {"type": "bitmap", "file": "robrun:font/icons.png", "height": 9, "ascent": 8, "chars": ["".join(chr(0xE000 + k) for k in range(10))]},
        {"type": "bitmap", "file": "robrun:font/logo.png", "height": 14, "ascent": 11, "chars": ["\ue010"]}]})
    panel(6).save("robrun/textures/font/gui6.png"), panel(3).save("robrun/textures/font/gui3.png")
    dump("robrun/font/gui.json", {"providers": [
        {"type": "space", "advances": {"\ue100": -8, "\ue103": -169}},
        {"type": "bitmap", "file": "robrun:font/gui6.png", "height": 222, "ascent": 13, "chars": ["\ue101"]},
        {"type": "bitmap", "file": "robrun:font/gui3.png", "height": 168, "ascent": 13, "chars": ["\ue102"]}]})


def main():
    shutil.rmtree(OUT, ignore_errors=True)
    OUT.mkdir(parents=True)
    (OUT / "pack.mcmeta").write_text(json.dumps({"pack": {"description": "§cROB RUN §7— tekstury gry", "min_format": [75, 0], "max_format": [75, 0]}}, ensure_ascii=False))
    mats = {}
    mats.update(re.findall(r'\bd\("(\w+)", Material\.(\w+)', (SRC / "Items.java").read_text()))
    guns = dict(re.findall(r'\bg\("(\w+)", "[^"]+", Type\.\w+, Material\.(\w+)', (SRC / "Weapons.java").read_text()))
    cars = {"car_" + k: v for k, v in re.findall(r'new Def\("(\w+)", "[^"]+", Material\.(\w+)', (SRC / "Cars.java").read_text())}
    cases = defaultdict(list)
    plain = []
    for name, mat in mats.items():
        if name not in ICONS:
            plain.append(name)
            continue
        ICONS[name]().finish().save(f"robrun/textures/item/{name}.png")
        dump(f"robrun/models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"robrun:item/{name}"}})
        cases[mat.lower()].append(name)
    hold = {"thirdperson_righthand": {"rotation": [0, -90, 90], "translation": [0, 2.5, 2], "scale": [.95, .95, .95]},
            "thirdperson_lefthand": {"rotation": [0, -90, 90], "translation": [0, 2.5, 2], "scale": [.95, .95, .95]},
            "firstperson_righthand": {"rotation": [0, 86, -3], "translation": [1.5, 3.5, -1], "scale": [.9, .9, .9]},
            "firstperson_lefthand": {"rotation": [0, -94, 3], "translation": [1.5, 3.5, -1], "scale": [.9, .9, .9]}}
    for name, mat in guns.items():
        gun(*GUNS[name]).finish().save(f"robrun/textures/item/{name}.png")
        dump(f"robrun/models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"robrun:item/{name}"}, "display": hold})
        cases[mat.lower()].append(name)
    for name, mat in cars.items():
        kind = name[4:]
        palette(*CARS[kind]).save(f"robrun/textures/item/{name}.png")
        dump(f"robrun/models/item/{name}.json", car(kind))
        cases[mat.lower()].append(name)
    vanilla = json.loads((HERE / "vanilla_items.json").read_text())
    for mat, names in cases.items():
        dump(f"minecraft/items/{mat}.json", {"model": {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0,
             "cases": [{"when": f"robrun:{n}", "model": {"type": "minecraft:model", "model": f"robrun:item/{n}"}} for n in names], "fallback": vanilla[mat]["model"]}})
    blocks()
    hud()
    ICONS["cash"]().finish().i.resize((128, 128), Image.NEAREST).save(OUT / "pack.png")
    print(len(mats), "przedmiotów,", len(guns), "broni,", len(cars), "aut; wygląd z gry zachowują:", ", ".join(plain))


if __name__ == "__main__":
    main()
