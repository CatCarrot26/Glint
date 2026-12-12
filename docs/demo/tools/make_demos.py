#!/usr/bin/env python3
"""Render Glint demo GIFs / stills from the canvas re-implementation (macOS + Chrome).

1. headless Chrome renders a 6x6 filmstrip per effect (36 frames over the 8s pulse)
2. frames are sliced and re-composited into 760x376 four-up mosaics
"""
import json
import os
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
DEMO = os.path.dirname(HERE)
DOCS = os.path.dirname(DEMO)
SHOOT = f"{HERE}/shoot.mjs"
FRAMES = 36
COLS = 6
TW, TH = 360, 780

FONT_BOLD = "/System/Library/Fonts/Hiragino Sans GB.ttc"

EFFECTS = [
    ("pond", "静水三环", "涟漪"),
    ("dual_drop", "雨落双涟", "涟漪"),
    ("silk_ellipse", "纵屏丝绸波", "涟漪"),
    ("acoustic_mist", "柔雾声波晕", "涟漪"),
    ("top_drop", "顶孔坠滴波", "涟漪"),
    ("spring_wave", "月泉涌波", "涟漪"),
    ("edge_white", "左右柔光", "柔光"),
    ("perimeter", "R角流光", "柔光"),
    ("horizon", "底部月晕", "月晕"),
    ("zenith_moon", "顶部月晕", "月晕"),
    ("tight_halo", "顶孔星环", "月晕"),
    ("halo_ripple", "星环微涟", "月晕"),
    ("lunar_veil", "月华倾瀑", "月晕"),
    ("cutout_twins", "挖孔双涟", "月晕"),
    ("star_moon_duo", "星月同辉", "月晕"),
    ("zenith_star", "天光星环", "月晕"),
]
BY_ID = {e[0]: e for e in EFFECTS}


def shoot(styles, out_png, width, height, extra=""):
    job = [{
        "url": f"file://{DEMO}/filmstrip.html?styles={','.join(styles)}"
               f"&frames={FRAMES}&cols={COLS}&tw={TW}&th={TH}{extra}",
        "width": width, "height": height, "out": out_png,
    }]
    with tempfile.NamedTemporaryFile("w", suffix=".json", delete=False) as fh:
        json.dump(job, fh)
        path = fh.name
    subprocess.run(["node", SHOOT, path], check=True)
    os.unlink(path)


def slice_sheet(sheet_path, count):
    sheet = Image.open(sheet_path).convert("RGB")
    rows = (count + COLS - 1) // COLS
    assert sheet.size == (COLS * TW, rows * TH), (sheet.size, rows)
    out = []
    for i in range(count):
        col, row = i % COLS, i // COLS
        out.append(sheet.crop((col * TW, row * TH, (col + 1) * TW, (row + 1) * TH)))
    return out


def render_frames(style_id, cache):
    if style_id in cache:
        return cache[style_id]
    png = f"/tmp/glint-sheet-{style_id}.png"
    rows = (FRAMES + COLS - 1) // COLS
    shoot([style_id], png, COLS * TW, rows * TH)
    frames = slice_sheet(png, FRAMES)
    cache[style_id] = frames
    return frames


def phone_image(frame, w=150, h=324, inset=3, radius=23):
    im = frame.crop((inset, inset, TW - inset, TH - inset)).resize((w, h), Image.LANCZOS)
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, w - 1, h - 1], radius=radius, fill=255)
    out = Image.new("RGB", (w, h), (0, 0, 0))
    out.paste(im, (0, 0), mask)
    d = ImageDraw.Draw(out)
    d.rounded_rectangle([0, 0, w - 1, h - 1], radius=radius, outline=(66, 76, 90), width=1)
    return out


def get_font(size):
    for idx in (1, 0):
        try:
            return ImageFont.truetype(FONT_BOLD, size, index=idx)
        except OSError:
            continue
    return ImageFont.load_default()


def compose_mosaic(style_ids, bg=(7, 9, 12)):
    W, H = 760, 376
    pw, ph = 150, 324
    gap = (W - 4 * pw) // 5
    top = 16
    font = get_font(14)
    frames_per = [render_frames(s, _cache) for s in style_ids]
    out_frames = []
    for f in range(FRAMES):
        canvas = Image.new("RGB", (W, H), bg)
        d = ImageDraw.Draw(canvas)
        for i, (sid, frames) in enumerate(zip(style_ids, frames_per)):
            x = gap + i * (pw + gap)
            canvas.paste(phone_image(frames[f], pw, ph), (x, top))
            label = BY_ID[sid][1]
            tw = d.textlength(label, font=font)
            d.text((x + pw / 2 - tw / 2, top + ph + 12), label, font=font, fill=(214, 226, 236))
        out_frames.append(canvas)
    return out_frames


_cache = {}


def save_gif(frames, path, duration=170):
    frames = [f.quantize(colors=128, method=Image.MEDIANCUT, dither=Image.FLOYDSTEINBERG)
              for f in frames]
    frames[0].save(path, save_all=True, append_images=frames[1:], duration=duration,
                   loop=0, optimize=True, disposal=2)
    return os.path.getsize(path)


def contact_sheet(path, ids=None, cols=4, cell_w=260):
    ids = ids or [e[0] for e in EFFECTS]
    cell_h = round(cell_w * TH / TW)
    pad, label_h, gap = 30, 34, 22
    rows = (len(ids) + cols - 1) // cols
    W = pad * 2 + cols * cell_w + (cols - 1) * gap
    H = pad * 2 + rows * (cell_h + label_h) + (rows - 1) * gap
    canvas = Image.new("RGB", (W, H), (7, 9, 12))
    d = ImageDraw.Draw(canvas)
    font = get_font(17)
    for i, sid in enumerate(ids):
        col, row = i % cols, i // cols
        x = pad + col * (cell_w + gap)
        y = pad + row * (cell_h + label_h + gap)
        canvas.paste(phone_image(_cache[sid][10], cell_w, cell_h, radius=int(cell_w * 0.155)),
                     (x, y))
        label = BY_ID[sid][1]
        tw = d.textlength(label, font=font)
        d.text((x + cell_w / 2 - tw / 2, y + cell_h + 9), label, font=font, fill=(210, 222, 232))
    canvas.save(path, optimize=True)
    return os.path.getsize(path)


def main():
    for sid in [e[0] for e in EFFECTS]:
        render_frames(sid, _cache)
    groups = [
        ("glint-showcase.gif", ["pond", "acoustic_mist", "spring_wave", "perimeter"]),
        ("glint-ripple-demos.gif", ["dual_drop", "silk_ellipse", "top_drop", "edge_white"]),
        ("glint-cutout-demos.gif", ["tight_halo", "halo_ripple", "lunar_veil", "cutout_twins"]),
        ("glint-lunar-demos.gif", ["horizon", "zenith_moon", "star_moon_duo", "zenith_star"]),
    ]
    for name, ids in groups:
        frames = compose_mosaic(ids)
        out = f"{DOCS}/{name}"
        size = save_gif(frames, out)
        print(f"{name}: {len(frames)} frames, {size/1024:.0f} KB")

    size = contact_sheet(f"{DOCS}/glint-all-effects.png")
    print(f"glint-all-effects.png: {size/1024:.0f} KB")


if __name__ == "__main__":
    main()


def compose_color_modes():
    """同一款光效在 3 档色彩模式下的对比。"""
    modes = [("white", "纯白"), ("tinted", "微彩渗色"), ("vivid", "全彩跟随")]
    per_mode = []
    for mode, _ in modes:
        png = f"/tmp/glint-sheet-mode-{mode}.png"
        rows = (FRAMES + COLS - 1) // COLS
        shoot(["halo_ripple"], png, COLS * TW, rows * TH, extra=f"&color={mode}")
        per_mode.append(slice_sheet(png, FRAMES))

    W, H = 760, 462
    pw, ph = 190, 412
    gap = (W - 3 * pw) // 4
    top = 14
    font = get_font(14)
    out_frames = []
    for f in range(FRAMES):
        canvas = Image.new("RGB", (W, H), (7, 9, 12))
        d = ImageDraw.Draw(canvas)
        for i, (mode, label) in enumerate(modes):
            x = gap + i * (pw + gap)
            canvas.paste(phone_image(per_mode[i][f], pw, ph, radius=29), (x, top))
            tw = d.textlength(label, font=font)
            d.text((x + pw / 2 - tw / 2, top + ph + 10), label, font=font, fill=(214, 226, 236))
        out_frames.append(canvas)
    size = save_gif(out_frames, f"{DOCS}/glint-color-modes.gif")
    print(f"glint-color-modes.gif: {len(out_frames)} frames, {size/1024:.0f} KB")
