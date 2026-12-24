"""Makes the HEIC test photos in test/heic. Usage: python3 make_photos.py [folder]   Needs numpy, Pillow and ffmpeg with libx265.

Each shows the same chart: 4 x 3 flat colour patches on a grey ground, drawn upright and then stored
turned, tiled or coded in one of the ways phone cameras use.
"""
import os, struct, subprocess, sys
import numpy as np
from PIL import Image

PATCHES = [(230, 60, 50), (60, 180, 75), (50, 90, 220), (240, 220, 60),
           (20, 20, 20), (90, 90, 90), (170, 170, 170), (245, 245, 245),
           (200, 100, 200), (80, 200, 210), (150, 90, 40), (128, 128, 128)]

def chart(w, h):
    a = np.full((h, w, 3), 110, np.uint8)
    for i, c in enumerate(PATCHES):
        x, y = (i % 4) * w // 4, (i // 4) * h // 3
        a[y + h // 24: y + h // 3 - h // 24, x + w // 32: x + w // 4 - w // 32] = c
    return a

def yuv(rgb, kr, kb, full):
    r, g, b = [rgb[..., i].astype(float) for i in range(3)]
    y = kr * r + (1 - kr - kb) * g + kb * b
    u, v = (b - y) / (2 * (1 - kb)), (r - y) / (2 * (1 - kr))
    if not full: y, u, v = y * 219 / 255 + 16, u * 224 / 255, v * 224 / 255
    sub = lambda p: (p[0::2, 0::2] + p[1::2, 0::2] + p[0::2, 1::2] + p[1::2, 1::2]) / 4 + 128
    f = lambda p: np.clip(np.round(p), 0, 255).astype(np.uint8)
    return f(y), f(sub(u)), f(sub(v))

def hevc(planes, w, h, params, fmt="yuv420p"):
    raw = b"".join(p.tobytes() for p in planes)
    # the same profile as phone cameras: Main Still Picture
    x = "log-level=none:total-frames=1:repeat-headers=1:info=0:" + ("" if "10" in fmt else "profile=mainstillpicture:") + params
    return subprocess.run(["ffmpeg", "-v", "error", "-f", "rawvideo", "-pix_fmt", "yuv420p", "-s", f"{w}x{h}", "-i", "-",
                           "-pix_fmt", fmt, "-c:v", "libx265", "-preset", "slow", "-crf", "20", "-x265-params", x, "-f", "hevc", "-"],
                          input=raw, stdout=subprocess.PIPE, check=True).stdout

def nals(b):
    out = []
    for n in b.replace(b"\0\0\0\1", b"\0\0\1").split(b"\0\0\1")[1:]:
        out.append(n.rstrip(b"\0"))
    return out

def box(t, *p):
    d = b"".join(p)
    return struct.pack(">I", 8 + len(d)) + t + d
def full(t, v, fl, *p): return box(t, struct.pack(">I", v << 24 | fl), *p)

def hvcc(ps, depth):
    sps = [n for n in ps if n[0] >> 1 == 33][0]
    ptl = sps.replace(b"\0\0\3", b"\0\0")[3:15]
    h = b"\1" + ptl + struct.pack(">HBBBBHB", 0xF000, 0xFC, 0xFD, 0xF8 | depth - 8, 0xF8 | depth - 8, 0, 0x0F)
    arr = b"".join(bytes([0x80 | n[0] >> 1]) + struct.pack(">HH", 1, len(n)) + n for n in ps)
    return box(b"hvcC", h, bytes([len(ps)]), arr)

def exif35(f):
    t = b"MM\0*\0\0\0\x08" + struct.pack(">HHHIII", 1, 0x8769, 4, 1, 26, 0) + struct.pack(">HHHIHHI", 1, 0xA405, 3, 1, f, 0, 0)
    return struct.pack(">I", 6) + b"Exif\0\0" + t

def heic(path, up, tile=None, turn=0, mirror=None, kr=.299, kb=.114, full_range=True, vui="", nclx=None, icc=None,
         f35=0, depth=8, idat=False, params="", brand=b"heic"):
    """up: the upright picture. turn: quarter turns to the left needed to show it upright."""
    a = up
    if mirror is not None: a = a[:, ::-1] if mirror == 1 else a[::-1]    # undone last
    a = np.rot90(a, -turn)
    H, W = a.shape[:2]
    tw, th = tile or (W, H)
    cols, rows = -(-W // tw), -(-H // th)
    a = np.pad(a, ((0, rows * th - H), (0, cols * tw - W), (0, 0)), mode="edge")
    pics, ps = [], None
    for r in range(rows):
        for c in range(cols):
            n = nals(hevc(yuv(a[r * th:(r + 1) * th, c * tw:(c + 1) * tw], kr, kb, full_range), tw, th, vui + params,
                          "yuv420p10le" if depth == 10 else "yuv420p"))
            ps = [x for x in n if 32 <= x[0] >> 1 <= 34]
            pics.append(b"".join(struct.pack(">I", len(x)) + x for x in n if x[0] >> 1 < 32))
    props = [hvcc(ps, depth), full(b"ispe", 0, 0, struct.pack(">II", tw, th))]
    main = []
    def prop(b): props.append(b); return len(props)
    grid = tile is not None
    if grid: main.append(prop(full(b"ispe", 0, 0, struct.pack(">II", W, H))))
    if icc: main.append(prop(box(b"colr", b"prof", icc)))
    if nclx: main.append(prop(box(b"colr", b"nclx", struct.pack(">HHHB", *nclx))))
    if turn: main.append(0x80 | prop(box(b"irot", bytes([turn]))))
    if mirror is not None: main.append(0x80 | prop(box(b"imir", bytes([mirror]))))
    n = len(pics)
    ids = list(range(1, n + 1))
    gid = n + 1 if grid else 1
    infe = [full(b"infe", 2, 1 if grid else 0, struct.pack(">HH", i, 0), b"hvc1\0") for i in ids]
    ipma = [(i, [0x81, 2]) for i in ids]
    datas = [(i, 0, p) for i, p in zip(ids, pics)]
    refs = []
    if grid:
        g = struct.pack(">BBBBHH", 0, 0, rows - 1, cols - 1, W, H)
        infe.append(full(b"infe", 2, 0, struct.pack(">HH", gid, 0), b"grid\0"))
        ipma.append((gid, main))
        datas.append((gid, 1 if idat else 0, g))
        refs.append(box(b"dimg", struct.pack(">HH", gid, n), b"".join(struct.pack(">H", i) for i in ids)))
    else:
        ipma[0] = (1, [0x81, 2] + main)
    if f35:
        infe.append(full(b"infe", 2, 1, struct.pack(">HH", gid + 1, 0), b"Exif\0"))
        datas.append((gid + 1, 0, exif35(f35)))
        refs.append(box(b"cdsc", struct.pack(">HHH", gid + 1, 1, gid)))
    ftyp = box(b"ftyp", brand, b"\0\0\0\0", b"mif1", brand)
    def meta(base):
        loc, pos = b"", base
        for i, m, d in datas:
            loc += struct.pack(">HHHHII", i, m, 0, 1, 0 if m else pos, len(d))
            if not m: pos += len(d)
        return full(b"meta", 0, 0,
            full(b"hdlr", 0, 0, b"\0\0\0\0pict" + b"\0" * 13), full(b"pitm", 0, 0, struct.pack(">H", gid)),
            full(b"iloc", 1, 0, b"\x44\0", struct.pack(">H", len(datas)), loc),
            full(b"iinf", 0, 0, struct.pack(">H", len(infe)), *infe), *([full(b"iref", 0, 0, *refs)] if refs else []),
            box(b"iprp", box(b"ipco", *props), full(b"ipma", 0, 0, struct.pack(">I", len(ipma)),
                *[struct.pack(">HB", i, len(p)) + bytes(p) for i, p in ipma])),
            *([box(b"idat", *[d for i, m, d in datas if m])] if idat else []))
    base = len(ftyp) + len(meta(0)) + 8
    open(path, "wb").write(ftyp + meta(base) + box(b"mdat", *[d for i, m, d in datas if not m]))
    print(os.path.basename(path), os.path.getsize(path))

if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.dirname(os.path.abspath(__file__))
    p = lambda n: os.path.join(out, n)
    full601 = "range=full:colorprim=smpte170m:transfer=iec61966-2-1:colormatrix=smpte170m:"
    # as an iPhone stores a portrait photo: tiles, turned a quarter, colour coding named only in the video data
    heic(p("phone-12mp.heic"), chart(3024, 4032), (512, 512), turn=3, vui=full601, f35=26, idat=True)
    heic(p("tiles.heic"), chart(320, 200), (128, 128), vui=full601, f35=28)
    for t in (1, 2, 3): heic(p(f"tiles-turned-{t}.heic"), chart(320, 200), (128, 128), turn=t, vui=full601)
    heic(p("mirrored-across.heic"), chart(320, 200), (128, 128), mirror=1, vui=full601)
    heic(p("turned-and-mirrored.heic"), chart(320, 200), (128, 128), turn=1, mirror=0, vui=full601)
    heic(p("one-picture.heic"), chart(320, 240), nclx=(1, 13, 6, 0x80))
    heic(p("one-picture-video-range.heic"), chart(320, 240), full_range=False)
    heic(p("hd-colour.heic"), chart(320, 240), kr=.2126, kb=.0722, full_range=False, nclx=(1, 1, 1, 0))
    heic(p("ten-bit.heic"), chart(128, 96), depth=10, nclx=(9, 16, 9, 0x80), brand=b"heix")
