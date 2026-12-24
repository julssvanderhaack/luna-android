#!/usr/bin/env python3
"""The themes that come with desktop Luna and Omarchy doesn't have, as colors.toml files.

    tools/import-desktop-themes.py ../luna

reads its crates/luna-ui/src/themes.rs and works the colours out like it does (tokens, seed and
base16). Those the phone already has under the same name are left as Omarchy has them.
"""
import pathlib
import re
import sys
import unicodedata

HERE = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/themes"

# Omarchy's «Catppuccin» is Mocha and its «Rosé Pine» is Dawn: these are other names for the same ones
SAME = {"catppuccin-mocha", "rose-pine-dawn"}
# and this one would take the name of another
RENAMED = {"rose-pine": "rose-pine-noche"}


def rgb(n):
    return (n >> 16 & 255, n >> 8 & 255, n & 255)


def mix(a, b, t):
    return tuple(int(x + (y - x) * t + 0.5) for x, y in zip(a, b))


def luminance(c):
    f = [v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in (x / 255 for x in c)]
    return 0.2126 * f[0] + 0.7152 * f[1] + 0.0722 * f[2]


def contrast(a, b):
    x, y = luminance(a), luminance(b)
    return (max(x, y) + 0.05) / (min(x, y) + 0.05)


BLACK, WHITE = (0, 0, 0), (255, 255, 255)
KEYS = "bg surface raised border fg muted accent ssh vnc green warn red blue on_accent".split()


def tokens(light, t, ansi):
    c = dict(zip(KEYS, map(rgb, t)))
    # without a palette of its own the magenta is the accent
    c["magenta"] = rgb(ansi[5 if light else 13]) if ansi else c["accent"]
    return c


def seed(light, bg, fg, accent, ansi):
    b, f, a = rgb(bg), rgb(fg), list(map(rgb, ansi))
    return dict(
        surface=b, bg=mix(b, BLACK, 0.06 if light else 0.30), raised=mix(b, f, 0.08), border=mix(b, f, 0.22), fg=f, muted=mix(f, b, 0.38), accent=rgb(accent),
        ssh=a[6], vnc=mix(a[1], a[3], 0.5), green=a[2], warn=a[3], red=a[1], blue=a[4], on_accent=b, magenta=a[5 if light else 13],
    )


def base16(light, accent, text, b):
    c = list(map(rgb, b))
    muted = c[4]
    for _ in range(8):
        if contrast(muted, c[0]) >= 3:
            break
        muted = mix(muted, c[text], 0.2)
    on = c[0] if contrast(c[0], c[accent]) >= contrast(c[text], c[accent]) else c[text]
    if contrast(on, c[accent]) < 3:
        on = BLACK if contrast(BLACK, c[accent]) >= contrast(WHITE, c[accent]) else WHITE
    return dict(
        bg=mix(c[0], BLACK, 0.06 if light else 0.30), surface=c[0], raised=c[1], border=c[2], fg=c[text], muted=muted, accent=c[accent], ssh=c[12], vnc=c[9], green=c[11], warn=c[10], red=c[8],
        blue=c[13], on_accent=on, magenta=c[14],
    )


def slug(name):
    plain = "".join(ch for ch in unicodedata.normalize("NFD", name.lower()) if not unicodedata.combining(ch))
    return re.sub("[^a-z0-9]+", "-", plain).strip("-")


def toml(light, c):
    h = lambda x: "#%02x%02x%02x" % x
    rows = [
        ("accent", c["accent"]), ("on_accent", c["on_accent"]), ("selection", mix(c["surface"], c["accent"], 0.35)), ("muted", c["border"]), None,
        ("background", c["surface"]), ("dark_background", c["bg"]), ("darker_background", mix(c["bg"], WHITE if light else BLACK, 0.25)), ("lighter_background", c["raised"]), None,
        ("foreground", c["fg"]), ("dark_foreground", c["muted"]), None,
        ("red", c["red"]), ("yellow", c["warn"]), ("orange", c["vnc"]), ("green", c["green"]), ("cyan", c["ssh"]), ("blue", c["blue"]), ("magenta", c["magenta"]),
    ]
    return 'mode = "%s"\n\n' % ("light" if light else "dark") + "\n".join("" if r is None else f'{r[0]} = "{h(r[1])}"' for r in rows) + "\n"


def main():
    src = (pathlib.Path(sys.argv[1]) / "crates/luna-ui/src/themes.rs").read_text()
    num = lambda s: [int(x, 16) for x in re.findall(r"0x([0-9a-fA-F]+)", s)]
    themes = []
    for m in re.finditer(r'tokens\(\s*"([^"]+)",\s*(true|false),\s*\[([^\]]+)\],\s*(None|Some\(\[([^\]]+)\]\)),\s*\)', src):
        light = m[2] == "true"
        themes.append((m[1], light, tokens(light, num(m[3]), num(m[5]) if m[5] else None)))
    seeds = src[src.index("const SEEDS"):src.index("const BASE16")]
    for m in re.finditer(r'\("([^"]+)", (true|false), (0x\w+), (0x\w+), (0x\w+),\s*\[([^\]]+)\]\)', seeds):
        light = m[2] == "true"
        themes.append((m[1], light, seed(light, int(m[3], 16), int(m[4], 16), int(m[5], 16), num(m[6]))))
    for m in re.finditer(r'\("([^"]+)", (true|false), (0x\w+), (0x\w+), \[([^\]]+)\]\)', src[src.index("const BASE16"):]):
        light = m[2] == "true"
        themes.append((m[1], light, base16(light, int(m[3], 16), int(m[4], 16), num(m[5]))))
    print(len(themes), "temas en el escritorio")
    for name, light, c in themes:
        s = RENAMED.get(slug(name), slug(name))
        f = HERE / f"{s}.toml"
        if s in SAME or f.exists() and "on_accent" not in f.read_text():
            continue
        f.write_text(toml(light, c))
        print("+", s, "·", name)


main()
