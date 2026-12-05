#!/usr/bin/env python3
"""Generate Pandorical's mod menu icon: a screen the server sends, rising out
of a command block.

Pandorical lets a server draw screens, overlays and blocks on your client that
vanilla has no way to show. So the icon is one of those screens in Pandorical's
own colours (the slate panel and purple border its HUD and showcase draw), with
a slot holding an item and two bars, coming up out of the block that stands for
the server's side of it: a command block, drawn the way an inventory block is.

The block is rendered isometrically with every face a vanilla texture at two
icon pixels to a texel, sheared to the view, never resampled or smoothed, lit
top, left and right like the game's block icons. The panel is drawn at the same
two pixels to a GUI pixel, so the item in its slot is the vanilla sprite at x2.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow,
the same script generated art approach as the rest of the suite.
Deterministic: re-running produces identical bytes. Source pixels are read
straight out of the vanilla Minecraft jar.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""

import glob
import os
import struct
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/pandorical/icon.png")

CLEAR = (0, 0, 0, 0)
_JAR = None


def minecraft_version():
    """The version this mod targets, so the icon is cut from the same jar the
    mod is built against rather than whatever happens to be cached."""
    path = os.path.join(HERE, "gradle.properties")
    if not os.path.exists(path):
        return None
    for line in open(path):
        key, sep, value = line.partition("=")
        if sep and key.strip() == "minecraft_version":
            return value.strip()
    return None


def find_jar():
    """Loom caches the remapped Minecraft jars after a build; that is where the
    vanilla art comes from. Override with an argument or $MINECRAFT_JAR."""
    global _JAR
    if _JAR:
        return _JAR
    if len(sys.argv) > 1:
        _JAR = sys.argv[1]
        return _JAR
    if os.environ.get("MINECRAFT_JAR"):
        _JAR = os.environ["MINECRAFT_JAR"]
        return _JAR
    cache = os.path.expanduser("~/.gradle/caches/fabric-loom")
    names = ("minecraft-merged.jar", "minecraft-client.jar")
    found = []
    version = minecraft_version()
    if version:
        for name in names:
            found += glob.glob(os.path.join(cache, version, name))
    if not found:
        for name in names:
            found += glob.glob(os.path.join(cache, "*", name))
    if not found:
        sys.exit("no cached Minecraft jar found: build the mod once, "
                 "or pass a jar path as the first argument")
    _JAR = max(found, key=os.path.getmtime)
    return _JAR


def vanilla(name):
    """Read assets/minecraft/textures/<name> out of the vanilla jar."""
    with zipfile.ZipFile(find_jar()) as jar:
        return decode_png(jar.read("assets/minecraft/textures/" + name))


def decode_png(data):
    """Minimal PNG reader: no interlacing, every colour type and bit depth
    vanilla actually ships. Returns rows of RGBA tuples."""
    pos = 8
    idat = b""
    width = height = depth = ctype = None
    palette = trns = None
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert interlace == 0, "interlaced PNG not supported"
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    stride = (width * channels * depth + 7) // 8
    step = max(1, (channels * depth) // 8)
    raw = zlib.decompress(idat)
    out = bytearray(stride * height)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        filt = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if filt == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filt == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filt == 3:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif filt == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line

    pixels = []
    if depth < 8:
        per = 8 // depth
        mask = (1 << depth) - 1
        for y in range(height):
            base = y * stride
            row = []
            for x in range(width):
                i = x * channels
                value = (out[base + i // per] >> (8 - depth * (i % per + 1))) & mask
                if ctype == 3:
                    r, g, b = palette[value * 3:value * 3 + 3]
                    a = trns[value] if trns and value < len(trns) else 255
                    row.append((r, g, b, a))
                else:
                    v = value * 255 // mask
                    row.append((v, v, v, 255))
            pixels.append(row)
        return pixels

    for y in range(height):
        base = y * stride
        row = []
        for x in range(width):
            i = base + x * channels
            if ctype == 6:
                row.append(tuple(out[i:i + 4]))
            elif ctype == 2:
                row.append((out[i], out[i + 1], out[i + 2], 255))
            elif ctype == 4:
                row.append((out[i], out[i], out[i], out[i + 1]))
            elif ctype == 0:
                row.append((out[i], out[i], out[i], 255))
            else:
                r, g, b = palette[out[i] * 3:out[i] * 3 + 3]
                a = trns[out[i]] if trns and out[i] < len(trns) else 255
                row.append((r, g, b, a))
        pixels.append(row)
    return pixels


def write_png(path, pixels):
    """pixels: rows of RGBA tuples."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)

    def chunk(tag, body):
        c = tag + body
        return struct.pack(">I", len(body)) + c + struct.pack(">I", zlib.crc32(c))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)
    print("wrote %s (%dx%d)" % (path, width, height))


SIZE = 128
K = 2  # icon pixels to a texel, and to a GUI pixel

SKY = (0x8E, 0xB4, 0xEC, 0xFF)
RIM = (0x16, 0x17, 0x1C, 0xFF)
BLACK = (0x00, 0x00, 0x00, 0xFF)
# Pandorical's own panel colours, as its HUD and component showcase draw them.
SLATE = (0x30, 0x38, 0x4C, 0xFF)
PURPLE = (0x8C, 0x5A, 0xC6, 0xFF)
GREEN = (0x17, 0xC8, 0x56, 0xFF)
TITLE = (0xF0, 0xF0, 0xF0, 0xFF)
# Vanilla slot bevel, as Pandorical's item slot component draws it.
SLOT = (0x8B, 0x8B, 0x8B, 0xFF)
SLOT_DARK = (0x37, 0x37, 0x37, 0xFF)
SLOT_LIGHT = (0xFF, 0xFF, 0xFF, 0xFF)
LIGHT = (1.0, 0.82, 0.6)  # top, left, right, as the game lights block icons


def shade(px, factor):
    return (min(255, int(px[0] * factor)), min(255, int(px[1] * factor)),
            min(255, int(px[2] * factor)), px[3])


def frame(name):
    """First frame of a texture; the command block's are animated strips."""
    return vanilla(name)[:16]


def iso_block(canvas, ox, oy, top, left, right):
    """One full block in the isometric view of an inventory block: x runs
    down to the right, z down to the left, y up. (ox, oy) is where the top
    face's back corner lands. Returns the set of pixels it covers, for the
    rim."""
    s = 16 * K
    covered = set()
    for sy in range(oy, oy + 2 * s + 1):
        for sx in range(ox - s, ox + s):
            if not (0 <= sx < SIZE and 0 <= sy < SIZE):
                continue
            X = sx - ox + 0.5
            Y = sy - oy + 0.5
            x, z = Y + X / 2, Y - X / 2            # top face, y = s
            if 0 <= x < s and 0 <= z < s:
                tex, u, v, f = top, x, z, LIGHT[0]
            else:
                z = s - X                          # face toward +x
                y = (s + z) / 2 + s - Y
                if 0 <= z < s and 0 <= y < s:
                    tex, u, v, f = right, s - z, s - y, LIGHT[2]
                else:
                    x = X + s                      # face toward +z
                    y = (x + s) / 2 + s - Y
                    if 0 <= x < s and 0 <= y < s:
                        tex, u, v, f = left, x, s - y, LIGHT[1]
                    else:
                        continue
            canvas[sy][sx] = shade(tex[int(v // K)][int(u // K)], f)
            covered.add((sx, sy))
    return covered


def rim(canvas, covered):
    """A dark line round the block so it holds against the sky at 32px."""
    for sx, sy in list(covered):
        for dx, dy in ((-1, 0), (1, 0), (0, -1), (0, 1)):
            nx, ny = sx + dx, sy + dy
            if 0 <= nx < SIZE and 0 <= ny < SIZE and (nx, ny) not in covered:
                canvas[ny][nx] = RIM


def rect(canvas, x0, y0, x1, y1, colour):
    """Fill x0 <= x < x1, y0 <= y < y1."""
    for y in range(y0, y1):
        for x in range(x0, x1):
            canvas[y][x] = colour


def sprite(canvas, art, left, top, n):
    """Lay an item sprite at n pixels to a texel, nearest neighbour."""
    for v, row in enumerate(art):
        for u, px in enumerate(row):
            if px[3] < 128:
                continue
            rect(canvas, left + u * n, top + v * n, left + (u + 1) * n, top + (v + 1) * n,
                 px[:3] + (0xFF,))


def screen(canvas, x0, y0, x1, y1):
    """A Pandorical panel: black edge, purple border, slate body; a title
    line and its purple rule; a vanilla slot with an enchanted book in it;
    a purple bar and a shorter green one beside it."""
    rect(canvas, x0 - 1, y0 - 1, x1 + 1, y1 + 1, BLACK)
    rect(canvas, x0, y0, x1, y1, PURPLE)
    rect(canvas, x0 + K, y0 + K, x1 - K, y1 - K, SLATE)
    rect(canvas, x0 + 8, y0 + 7, x0 + 50, y0 + 10, TITLE)
    rect(canvas, x0 + 6, y0 + 14, x1 - 6, y0 + 16, PURPLE)
    sx, sy, inner = x0 + 8, y0 + 21, 16 * K
    rect(canvas, sx, sy, sx + inner + 4, sy + inner + 4, SLOT)
    rect(canvas, sx, sy, sx + inner + 4, sy + 2, SLOT_DARK)
    rect(canvas, sx, sy, sx + 2, sy + inner + 4, SLOT_DARK)
    rect(canvas, sx, sy + inner + 2, sx + inner + 4, sy + inner + 4, SLOT_LIGHT)
    rect(canvas, sx + inner + 2, sy, sx + inner + 4, sy + inner + 4, SLOT_LIGHT)
    sprite(canvas, vanilla("item/enchanted_book.png"), sx + 2, sy + 2, K)
    rect(canvas, x0 + 50, y0 + 23, x1 - 8, y0 + 31, PURPLE)
    rect(canvas, x0 + 50, y0 + 37, x0 + 82, y0 + 45, GREEN)


def build_icon():
    """The block sits at the foot, centred; the panel fills the top and
    overlaps the block's top corner, so it reads as coming up out of it."""
    canvas = [[SKY] * SIZE for _ in range(SIZE)]
    covered = iso_block(canvas, 64, 64, frame("block/command_block_back.png"),
                        frame("block/command_block_side.png"),
                        frame("block/command_block_front.png"))
    rim(canvas, covered)
    screen(canvas, 12, 3, 116, 65)
    return canvas


if __name__ == "__main__":
    icon = build_icon()
    assert len(icon) == 128 and len(icon[0]) == 128, "mod menu icons are 128x128"
    write_png(OUT, icon)
