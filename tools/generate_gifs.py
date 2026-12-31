"""
Generate 12 original, lightweight animated GIF89a files themed around Love & Everyday life
for PawBoard's offline GIF tray.
Output: app/src/main/assets/gifs/*.gif (relative to repository root).
"""
from __future__ import annotations

import math
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT / "app" / "src" / "main" / "assets" / "gifs"
SIZE = 180
FRAMES = 12


def load_font(size: int) -> ImageFont.ImageFont:
    for candidate in (
        "C:/Windows/Fonts/arialbd.ttf",
        "C:/Windows/Fonts/segoeuib.ttf",
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
    ):
        p = Path(candidate)
        if p.exists():
            return ImageFont.truetype(str(p), size)
    return ImageFont.load_default()


FONT_SM = load_font(18)
FONT_MD = load_font(22)


def clear_old_gifs() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    for f in OUT_DIR.glob("*.gif"):
        f.unlink()


def draw_rounded_card(draw: ImageDraw.ImageDraw, bg: str) -> None:
    draw.rounded_rectangle([6, 6, SIZE - 6, SIZE - 6], radius=34, fill=bg, outline="#FFFFFF", width=5)


def draw_caption_pill(draw: ImageDraw.ImageDraw, text: str, fg: str = "#2B2F38") -> None:
    draw.rounded_rectangle([18, SIZE - 42, SIZE - 18, SIZE - 13], radius=14, fill="#FFFFFF")
    bbox = draw.textbbox((0, 0), text, font=FONT_SM)
    tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
    draw.text(((SIZE - tw) / 2, SIZE - 28 - th / 2 - bbox[1] * 0.25), text, fill=fg, font=FONT_SM)


def draw_heart(draw: ImageDraw.ImageDraw, cx: float, cy: float, r: float, color: str) -> None:
    draw.ellipse([cx - r, cy - r * 0.8, cx + r * 0.1, cy + r * 0.3], fill=color)
    draw.ellipse([cx - r * 0.1, cy - r * 0.8, cx + r, cy + r * 0.3], fill=color)
    draw.polygon([(cx - r * 0.94, cy - r * 0.05), (cx + r * 0.94, cy - r * 0.05), (cx, cy + r * 1.15)], fill=color)


def draw_star(draw: ImageDraw.ImageDraw, cx: float, cy: float, outer: float, color: str) -> None:
    pts = []
    inner = outer * 0.45
    for i in range(10):
        ang = -math.pi / 2 + i * math.pi / 5
        rad = outer if i % 2 == 0 else inner
        pts.append((cx + math.cos(ang) * rad, cy + math.sin(ang) * rad))
    draw.polygon(pts, fill=color)


def draw_pet(
    draw: ImageDraw.ImageDraw,
    species: str,
    cx: float,
    cy: float,
    scale: float,
    body: str,
    inner: str,
    mood: str = "happy",
    light_outline: bool = False,
) -> None:
    s = scale
    outline = "#D2C5CE" if light_outline else None
    ow = max(1, int(2 * s)) if outline else 0

    if species == "bunny":
        for dir_ in (-1, 1):
            ex = cx + dir_ * 16 * s
            draw.rounded_rectangle([ex - 8 * s, cy - 54 * s, ex + 8 * s, cy - 8 * s], radius=8 * s, fill=body, outline=outline, width=ow)
            draw.rounded_rectangle([ex - 4 * s, cy - 47 * s, ex + 4 * s, cy - 14 * s], radius=4 * s, fill=inner)
    elif species == "bear":
        for dir_ in (-1, 1):
            ex = cx + dir_ * 24 * s
            draw.ellipse([ex - 13 * s, cy - 40 * s, ex + 13 * s, cy - 14 * s], fill=body, outline=outline, width=ow)
            draw.ellipse([ex - 7.5 * s, cy - 34 * s, ex + 7.5 * s, cy - 19 * s], fill=inner)
    elif species == "frog":
        for dir_ in (-1, 1):
            ex = cx + dir_ * 19 * s
            draw.ellipse([ex - 15 * s, cy - 40 * s, ex + 15 * s, cy - 10 * s], fill=body)
    else:
        tip = (50 if species == "fox" else 46) * s
        out = (34 if species == "fox" else 30) * s
        draw.polygon([(cx - out, cy - 6 * s), (cx - out + 4 * s, cy - tip), (cx - 6 * s, cy - 19 * s)], fill=body)
        draw.polygon([(cx + out, cy - 6 * s), (cx + out - 4 * s, cy - tip), (cx + 6 * s, cy - 19 * s)], fill=body)
        if outline:
            draw.line([(cx - out, cy - 6 * s), (cx - out + 4 * s, cy - tip), (cx - 6 * s, cy - 19 * s)], fill=outline, width=ow)
            draw.line([(cx + out, cy - 6 * s), (cx + out - 4 * s, cy - tip), (cx + 6 * s, cy - 19 * s)], fill=outline, width=ow)
        draw.polygon([(cx - out + 6 * s, cy - 10 * s), (cx - out + 7 * s, cy - tip + 11 * s), (cx - 11 * s, cy - 20 * s)], fill=inner)
        draw.polygon([(cx + out - 6 * s, cy - 10 * s), (cx + out - 7 * s, cy - tip + 11 * s), (cx + 11 * s, cy - 20 * s)], fill=inner)

    draw.ellipse([cx - 35 * s, cy - 26 * s, cx + 35 * s, cy + 26 * s], fill=body, outline=outline, width=ow)
    if species in ("shiba", "bear", "fox"):
        draw.ellipse([cx - 18 * s, cy + 2 * s, cx + 18 * s, cy + 23 * s], fill=inner)
    if species == "shiba":
        draw.ellipse([cx - 18 * s, cy - 16 * s, cx - 9 * s, cy - 11 * s], fill=inner)
        draw.ellipse([cx + 9 * s, cy - 16 * s, cx + 18 * s, cy - 11 * s], fill=inner)

    ey = cy - (24 if species == "frog" else 3) * s
    ex_off = (19 if species == "frog" else 14) * s
    eye_col = "#FFFFFF" if body in ("#1C1C22", "#70BA78") else "#2A2024"
    pupil_col = "#1C1C22"
    if mood in ("sleep", "kiss"):
        for d in (-1, 1):
            draw.arc([cx + d * ex_off - 7 * s, ey - 4 * s, cx + d * ex_off + 7 * s, ey + 5 * s], 10, 170, fill=eye_col, width=max(2, int(3 * s)))
    elif mood == "shy":
        for d in (-1, 1):
            draw.arc([cx + d * ex_off - 7 * s, ey - 4 * s, cx + d * ex_off + 7 * s, ey + 6 * s], 190, 350, fill=eye_col, width=max(2, int(3 * s)))
    elif mood == "wink":
        draw.ellipse([cx - ex_off - 7 * s, ey - 7 * s, cx - ex_off + 7 * s, ey + 7 * s], fill=eye_col)
        if eye_col == "#FFFFFF":
            draw.ellipse([cx - ex_off - 3.5 * s, ey - 3.5 * s, cx - ex_off + 3.5 * s, ey + 3.5 * s], fill=pupil_col)
        draw.ellipse([cx - ex_off - 2.5 * s, ey - 4.5 * s, cx - ex_off + 0.5 * s, ey - 1.5 * s], fill="#FFFFFF")
        draw.arc([cx + ex_off - 7 * s, ey - 4 * s, cx + ex_off + 7 * s, ey + 5 * s], 190, 350, fill=eye_col, width=max(2, int(3 * s)))
    elif mood == "love":
        for d in (-1, 1):
            draw_heart(draw, cx + d * ex_off, ey, 6.8 * s, "#F25C78")
    else:
        for d in (-1, 1):
            draw.ellipse([cx + d * ex_off - 7 * s, ey - 7 * s, cx + d * ex_off + 7 * s, ey + 7 * s], fill=eye_col)
            if eye_col == "#FFFFFF":
                draw.ellipse([cx + d * ex_off - 3.8 * s, ey - 3.8 * s, cx + d * ex_off + 3.8 * s, ey + 3.8 * s], fill=pupil_col)
            draw.ellipse([cx + d * ex_off - 2.5 * s, ey - 4.5 * s, cx + d * ex_off + 0.5 * s, ey - 1.5 * s], fill="#FFFFFF")

    draw.ellipse([cx - 28 * s, cy + 5 * s, cx - 15 * s, cy + 13 * s], fill="#FFA4BE")
    draw.ellipse([cx + 15 * s, cy + 5 * s, cx + 28 * s, cy + 13 * s], fill="#FFA4BE")

    mcol = "#422C24" if body != "#1C1C22" else inner
    if mood == "kiss":
        draw.text((cx - 4 * s, cy + 2 * s), "3", fill="#F25C78", font=FONT_SM)
    else:
        draw.ellipse([cx - 3.5 * s, cy + 4 * s, cx + 3.5 * s, cy + 9 * s], fill=mcol)
        draw.arc([cx - 8 * s, cy + 6 * s, cx, cy + 14 * s], 0, 170, fill=mcol, width=max(1, int(2 * s)))
        draw.arc([cx, cy + 6 * s, cx + 8 * s, cy + 14 * s], 10, 170, fill=mcol, width=max(1, int(2 * s)))


def save_gif(name: str, frames: list[Image.Image], duration_ms: int = 90) -> None:
    path = OUT_DIR / name
    pal = [f.convert("P", palette=Image.Palette.ADAPTIVE, colors=64) for f in frames]
    pal[0].save(
        path,
        save_all=True,
        append_images=pal[1:],
        duration=duration_ms,
        loop=0,
        optimize=True,
        disposal=2,
    )
    print(f"Created {path.name}: {path.stat().st_size // 1024} KB")


def make_all() -> None:
    clear_old_gifs()

    # 1. Two cats hugging tightly — ÔM NÀO
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFE6EF")
        d = ImageDraw.Draw(im)
        draw_rounded_card(d, "#FFE6EF")
        squeeze = math.sin(t) * 4.5
        draw_pet(d, "cat", 68 + squeeze, 92, 0.78, "#1C1C22", "#FFA4BE", "shy")
        draw_pet(d, "cat", 112 - squeeze, 92, 0.78, "#FFFFFF", "#FFA4BE", "shy", light_outline=True)
        draw_heart(d, 90, 44 - abs(math.sin(t)) * 10, 12 + 2 * math.sin(t), "#F25C78")
        draw_heart(d, 44, 54, 7, "#FF94B2")
        draw_heart(d, 138, 54, 7, "#FF94B2")
        draw_caption_pill(d, "ÔM NÀO", "#E84A70")
        frames.append(im)
    save_gif("love_hug.gif", frames)

    # 2. Blowing flying kiss heart — HÔN NÈ
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FCE4EE")
        d = ImageDraw.Draw(im)
        draw_rounded_card(d, "#FCE4EE")
        draw_pet(d, "cat", 72, 92 + math.sin(t) * 2.5, 0.92, "#FFFFFF", "#FFA8C2", "kiss", light_outline=True)
        p = i / FRAMES
        hx = 104 + p * 46
        hy = 88 - p * 34 + math.sin(p * math.pi * 2) * 5
        draw_heart(d, hx, hy, 8 + p * 7, "#F25C78")
        draw_heart(d, 118, 48, 6, "#FF9EB8")
        draw_caption_pill(d, "HÔN NÈ", "#E84A70")
        frames.append(im)
    save_gif("love_kiss.gif", frames, 80)

    # 3. Bunny missing you — NHỚ EM
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#F2E9FA")
        d = ImageDraw.Draw(im)
        draw_rounded_card(d, "#F2E9FA")
        draw_pet(d, "bunny", 90, 96 + math.sin(t) * 3, 0.95, "#FFFFFF", "#DFBEF5", "happy", light_outline=True)
        draw_heart(d, 90, 116 + math.sin(t) * 3, 12, "#E86C9A")
        draw_star(d, 40, 48, 7 + 2 * math.sin(t), "#C497E8")
        draw_star(d, 140, 48, 7 + 2 * math.cos(t), "#F4A4C0")
        draw_caption_pill(d, "NHỚ EM", "#8E63BD")
        frames.append(im)
    save_gif("love_miss.gif", frames)

    # 4. Black cat heart-eyes — YÊU LẮM
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFE4EC")
        d = ImageDraw.Draw(im)
        draw_rounded_card(d, "#FFE4EC")
        draw_pet(d, "cat", 90, 90 + math.sin(t) * 3, 0.96, "#1C1C22", "#FFA4BE", "love")
        pulse = 1.0 + 0.25 * math.sin(t * 2)
        draw_heart(d, 42, 48, 9 * pulse, "#F25C78")
        draw_heart(d, 140, 48, 9 * pulse, "#FF85A6")
        draw_caption_pill(d, "YÊU LẮM", "#E0456B")
        frames.append(im)
    save_gif("love_heart.gif", frames, 80)

    # 5. Shy blushing Shiba — NGẠI QUÁ
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFF0E2")
        d = ImageDraw.Draw(im)
        draw_rounded_card(d, "#FFF0E2")
        draw_pet(d, "shiba", 90 + math.sin(t * 2) * 3.5, 92, 0.96, "#E39A50", "#FFEAD0", "shy")
        draw_heart(d, 138, 52 - abs(math.sin(t)) * 10, 8, "#FF8AA8")
        draw_caption_pill(d, "NGẠI QUÁ", "#D97A35")
        frames.append(im)
    save_gif("love_shy.gif", frames)

    # 6. Sleeping bear under crescent moon — NGỦ NGON
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#2C3048")
        d = ImageDraw.Draw(im)
        draw_rounded_card(d, "#2C3048")
        d.ellipse([26, 22, 62, 58], fill="#FFE58F")
        d.ellipse([36, 18, 70, 52], fill="#2C3048")
        draw_star(d, 140, 38, 6 + 2 * math.sin(t), "#FFE58F")
        draw_pet(d, "bear", 90, 96 + math.sin(t) * 2.5, 0.92, "#B08268", "#F0D8C4", "sleep")
        zy = 68 - (i / FRAMES) * 26
        d.text((126, zy), "Zzz", fill="#DCE2FF", font=FONT_MD)
        draw_caption_pill(d, "NGỦ NGON", "#3F4770")
        frames.append(im)
    save_gif("love_goodnight.gif", frames, 120)

    # 7. Morning bunny + warm sun — CHÀO SÁNG
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFF7DF")
        d = ImageDraw.Draw(im)
        draw_rounded_card(d, "#FFF7DF")
        d.ellipse([120, 20 + math.sin(t) * 3, 158, 58 + math.sin(t) * 3], fill="#FFD166")
        draw_pet(d, "bunny", 84, 98 - abs(math.sin(t)) * 6, 0.92, "#FFFFFF", "#FFB4C8", "happy", light_outline=True)
        draw_caption_pill(d, "CHÀO SÁNG", "#D98A2B")
        frames.append(im)
    save_gif("daily_morning.gif", frames)

    # 8. Hungry happy cat — ĂN CƠM?
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFEDE0")
        d = ImageDraw.Draw(im)
        draw_rounded_card(d, "#FFEDE0")
        draw_pet(d, "cat", 90, 86 + abs(math.sin(t * 2)) * -5, 0.88, "#F0A85B", "#FFE4C2", "happy")
        d.pieslice([62, 108, 118, 146], 0, 180, fill="#FFFFFF", outline="#E07D4C", width=3)
        draw_heart(d, 90, 102 - (i * 2) % 16, 6, "#F25C78")
        draw_caption_pill(d, "ĂN CƠM?", "#D96A32")
        frames.append(im)
    save_gif("daily_eat.gif", frames)

    # 9. Couple walking together — ĐI CHƠI?
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#E3F2FD")
        d = ImageDraw.Draw(im)
        draw_rounded_card(d, "#E3F2FD")
        b1 = -abs(math.sin(t)) * 6
        b2 = -abs(math.cos(t)) * 6
        draw_pet(d, "cat", 62, 96 + b1, 0.72, "#1C1C22", "#FFA4BE", "happy")
        draw_pet(d, "bunny", 118, 98 + b2, 0.72, "#FFFFFF", "#FFB2C9", "happy", light_outline=True)
        draw_heart(d, 90, 42 + math.sin(t) * 4, 8, "#F25C78")
        draw_caption_pill(d, "ĐI CHƠI?", "#3B82C4")
        frames.append(im)
    save_gif("daily_date.gif", frames)

    # 10. Teary kitty missing you — NHỚ QUÁ
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#E6EEF9")
        d = ImageDraw.Draw(im)
        draw_rounded_card(d, "#E6EEF9")
        draw_pet(d, "cat", 90, 90, 0.96, "#8FA4BE", "#DCE6F2", "happy")
        drop = (i / FRAMES) * 24
        d.ellipse([72, 92 + drop, 80, 102 + drop], fill="#59B2FF")
        draw_heart(d, 138, 48 + math.sin(t) * 4, 8, "#F27999")
        draw_caption_pill(d, "NHỚ QUÁ", "#4B76A8")
        frames.append(im)
    save_gif("daily_cry_miss.gif", frames)

    # 11. Matcha frog cheering — CỐ LÊN!
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#E2F4E6")
        d = ImageDraw.Draw(im)
        draw_rounded_card(d, "#E2F4E6")
        jy = -abs(math.sin(t)) * 12
        draw_pet(d, "frog", 90, 98 + jy, 0.92, "#70BA78", "#B4E6B8", "happy")
        draw_star(d, 40, 48 + math.cos(t) * 5, 8, "#F6C945")
        draw_star(d, 140, 48 + math.sin(t) * 5, 8, "#58A36D")
        draw_caption_pill(d, "CỐ LÊN!", "#3D7E50")
        frames.append(im)
    save_gif("daily_cheer.gif", frames, 80)

    # 12. Fox winking — ĐƯỢC LUÔN
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FBF0E3")
        d = ImageDraw.Draw(im)
        draw_rounded_card(d, "#FBF0E3")
        draw_pet(d, "fox", 90, 90 + math.sin(t) * 2.5, 0.94, "#E07D4C", "#FFF1E3", "wink")
        draw_heart(d, 138, 56 - (i * 2) % 18, 9, "#F25C78")
        draw_caption_pill(d, "ĐƯỢC LUÔN", "#C96B3B")
        frames.append(im)
    save_gif("daily_ok.gif", frames, 95)


if __name__ == "__main__":
    make_all()
