"""
Generate 20 expressive, pure-visual animated GIF89a files (zero cluttered text pills!)
themed around Love & Everyday life for PawBoard's live animated offline GIF tray.
Output: app/src/main/assets/gifs/*.gif (relative to repository root).
"""
from __future__ import annotations

import math
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT / "app" / "src" / "main" / "assets" / "gifs"
SIZE = 160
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


FONT_MD = load_font(20)
FONT_LG = load_font(28)


def clear_old_gifs() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    for f in OUT_DIR.glob("*.gif"):
        f.unlink()


def draw_card(draw: ImageDraw.ImageDraw, bg: str) -> None:
    draw.rounded_rectangle([4, 4, SIZE - 4, SIZE - 4], radius=30, fill=bg, outline="#FFFFFF", width=5)
    # Delicate subtle corner sparkles
    draw.ellipse([20, 18, 28, 26], fill="#FFFFFF")
    draw.ellipse([SIZE - 28, SIZE - 28, SIZE - 20, SIZE - 20], fill="#FFFFFF")


def draw_heart(draw: ImageDraw.ImageDraw, cx: float, cy: float, r: float, color: str) -> None:
    draw.ellipse([cx - r, cy - r * 0.8, cx + r * 0.1, cy + r * 0.3], fill=color)
    draw.ellipse([cx - r * 0.1, cy - r * 0.8, cx + r, cy + r * 0.3], fill=color)
    draw.polygon([(cx - r * 0.94, cy - r * 0.05), (cx + r * 0.94, cy - r * 0.05), (cx, cy + r * 1.15)], fill=color)


def draw_star(draw: ImageDraw.ImageDraw, cx: float, cy: float, outer: float, color: str) -> None:
    pts = []
    inner = outer * 0.42
    for i in range(10):
        ang = -math.pi / 2 + i * math.pi / 5
        rad = outer if i % 2 == 0 else inner
        pts.append((cx + math.cos(ang) * rad, cy + math.sin(ang) * rad))
    draw.polygon(pts, fill=color)


def draw_tear(draw: ImageDraw.ImageDraw, cx: float, cy: float, r: float, color: str = "#5AB8FF") -> None:
    draw.ellipse([cx - r, cy - r * 0.3, cx + r, cy + r * 1.3], fill=color)
    draw.polygon([(cx - r * 0.92, cy + r * 0.15), (cx + r * 0.92, cy + r * 0.15), (cx, cy - r * 1.45)], fill=color)


def draw_anger(draw: ImageDraw.ImageDraw, cx: float, cy: float, r: float, col: str = "#F2485B") -> None:
    draw.arc([cx - r, cy - r, cx - 2, cy - 2], 10, 80, fill=col, width=4)
    draw.arc([cx + 2, cy - r, cx + r, cy - 2], 90, 170, fill=col, width=4)
    draw.arc([cx - r, cy + 2, cx - 2, cy + r], 270, 350, fill=col, width=4)
    draw.arc([cx + 2, cy + 2, cx + r, cy + r], 190, 260, fill=col, width=4)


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
    outline = "#CFC2CC" if light_outline else None
    ow = max(1, int(2 * s)) if outline else 0

    if species == "bunny":
        for dir_ in (-1, 1):
            ex = cx + dir_ * 16 * s
            draw.rounded_rectangle([ex - 8 * s, cy - 55 * s, ex + 8 * s, cy - 8 * s], radius=8 * s, fill=body, outline=outline, width=ow)
            draw.rounded_rectangle([ex - 4 * s, cy - 48 * s, ex + 4 * s, cy - 14 * s], radius=4 * s, fill=inner)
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
        tip = (51 if species == "fox" else 46) * s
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
    eye_col = "#FFFFFF" if body in ("#1F2028", "#70BA78") else "#2A2024"
    pupil_col = "#1F2028"
    w_line = max(2, int(3.2 * s))
    if mood in ("sleep", "kiss"):
        for d in (-1, 1):
            draw.arc([cx + d * ex_off - 7 * s, ey - 4 * s, cx + d * ex_off + 7 * s, ey + 5 * s], 10, 170, fill=eye_col, width=w_line)
    elif mood in ("shy", "happy_closed", "laugh"):
        for d in (-1, 1):
            draw.arc([cx + d * ex_off - 7 * s, ey - 4 * s, cx + d * ex_off + 7 * s, ey + 6 * s], 190, 350, fill=eye_col, width=w_line)
    elif mood == "angry":
        draw.line([(cx - ex_off - 6 * s, ey - 5 * s), (cx - ex_off + 6 * s, ey + 3 * s)], fill=eye_col, width=w_line)
        draw.line([(cx + ex_off + 6 * s, ey - 5 * s), (cx + ex_off - 6 * s, ey + 3 * s)], fill=eye_col, width=w_line)
    elif mood == "sad":
        draw.line([(cx - ex_off - 6 * s, ey + 3 * s), (cx - ex_off + 6 * s, ey - 4 * s)], fill=eye_col, width=w_line)
        draw.line([(cx + ex_off + 6 * s, ey + 3 * s), (cx + ex_off - 6 * s, ey - 4 * s)], fill=eye_col, width=w_line)
    elif mood == "love":
        for d in (-1, 1):
            draw_heart(draw, cx + d * ex_off, ey, 7.2 * s, "#F25C78")
    elif mood == "cool":
        pass  # glasses drawn over eyes
    else:
        for d in (-1, 1):
            draw.ellipse([cx + d * ex_off - 7 * s, ey - 7 * s, cx + d * ex_off + 7 * s, ey + 7 * s], fill=eye_col)
            if eye_col == "#FFFFFF":
                draw.ellipse([cx + d * ex_off - 3.8 * s, ey - 3.8 * s, cx + d * ex_off + 3.8 * s, ey + 3.8 * s], fill=pupil_col)
            draw.ellipse([cx + d * ex_off - 2.5 * s, ey - 4.5 * s, cx + d * ex_off + 0.5 * s, ey - 1.5 * s], fill="#FFFFFF")

    draw.ellipse([cx - 28 * s, cy + 5 * s, cx - 14 * s, cy + 14 * s], fill="#FF92B2" if mood == "shy" else "#FFA4BE")
    draw.ellipse([cx + 14 * s, cy + 5 * s, cx + 28 * s, cy + 14 * s], fill="#FF92B2" if mood == "shy" else "#FFA4BE")

    mcol = "#422C24" if body != "#1F2028" else inner
    if mood == "kiss":
        draw.arc([cx - 3 * s, cy + 3 * s, cx + 5 * s, cy + 10 * s], -90, 90, fill="#F25C78", width=w_line)
        draw.arc([cx - 3 * s, cy + 9 * s, cx + 5 * s, cy + 16 * s], -90, 90, fill="#F25C78", width=w_line)
    elif mood == "laugh":
        draw.pieslice([cx - 12 * s, cy + 4 * s, cx + 12 * s, cy + 22 * s], 0, 180, fill="#FF6B8A")
    elif mood in ("angry", "sad"):
        draw.ellipse([cx - 3 * s, cy + 4 * s, cx + 3 * s, cy + 8 * s], fill=mcol)
        draw.arc([cx - 8 * s, cy + 11 * s, cx + 8 * s, cy + 22 * s], 195, 345, fill=mcol, width=max(2, int(2 * s)))
    else:
        draw.ellipse([cx - 3.5 * s, cy + 4 * s, cx + 3.5 * s, cy + 9 * s], fill=mcol)
        draw.arc([cx - 8 * s, cy + 6 * s, cx, cy + 14 * s], 0, 170, fill=mcol, width=max(1, int(2 * s)))
        draw.arc([cx, cy + 6 * s, cx + 8 * s, cy + 14 * s], 10, 170, fill=mcol, width=max(1, int(2 * s)))


def save_gif(name: str, frames: list[Image.Image], duration_ms: int = 85) -> None:
    path = OUT_DIR / name
    pal = [f.convert("P", palette=Image.Palette.ADAPTIVE, colors=48) for f in frames]
    pal[0].save(
        path,
        save_all=True,
        append_images=pal[1:],
        duration=duration_ms,
        loop=0,
        optimize=True,
        disposal=2,
    )
    print(f"Created {path.name}: {path.stat().st_size / 1024:.1f} KB")


def make_all() -> None:
    clear_old_gifs()

    # --- LOVE (10) ---
    # 1. Two cats hugging tightly
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFE6EF")
        d = ImageDraw.Draw(im)
        draw_card(d, "#FFE6EF")
        sq = math.sin(t) * 4.5
        draw_pet(d, "cat", 58 + sq, 96, 0.85, "#1F2028", "#FFA4BE", "shy")
        draw_pet(d, "cat", 102 - sq, 96, 0.85, "#FFFFFF", "#FFA4BE", "shy", light_outline=True)
        d.rounded_rectangle([68, 102, 92, 114], radius=6, fill="#1F2028")
        d.rounded_rectangle([69, 109, 93, 121], radius=6, fill="#FFFFFF", outline="#CFC2CC")
        draw_heart(d, 80, 42 - abs(math.sin(t)) * 12, 13 + 2 * math.sin(t), "#F25C78")
        draw_heart(d, 36, 56 + math.cos(t) * 4, 7, "#FF94B2")
        draw_heart(d, 126, 56 - math.cos(t) * 4, 7, "#FF94B2")
        frames.append(im)
    save_gif("love_hug.gif", frames)

    # 2. Blowing flying kiss hearts
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FCE4EE")
        d = ImageDraw.Draw(im)
        draw_card(d, "#FCE4EE")
        draw_pet(d, "cat", 64, 92 + math.sin(t) * 2.5, 1.05, "#FFFFFF", "#FFA8C2", "kiss", light_outline=True)
        p = i / FRAMES
        draw_heart(d, 100 + p * 38, 92 - p * 44, 7 + p * 11, "#F25C78")
        p2 = (p + 0.5) % 1.0
        draw_heart(d, 98 + p2 * 38, 92 - p2 * 44, 6 + p2 * 9, "#FF85A6")
        frames.append(im)
    save_gif("love_kiss.gif", frames, 80)

    # 3. Bunny hugging pulsing big heart
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#F2E9FA")
        d = ImageDraw.Draw(im)
        draw_card(d, "#F2E9FA")
        draw_pet(d, "bunny", 80, 92 + math.sin(t) * 3, 1.02, "#FFFFFF", "#DFBEF5", "happy", light_outline=True)
        pulse = 1.0 + 0.16 * math.sin(t * 2)
        draw_heart(d, 80, 118, 22 * pulse, "#F25C78")
        draw_star(d, 30, 44, 7 + 2 * math.sin(t), "#C497E8")
        draw_star(d, 130, 44, 7 + 2 * math.cos(t), "#F4A4C0")
        frames.append(im)
    save_gif("love_miss.gif", frames)

    # 4. Black cat heart-eyes
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFE4EC")
        d = ImageDraw.Draw(im)
        draw_card(d, "#FFE4EC")
        draw_pet(d, "cat", 80, 96 + math.sin(t) * 3, 1.12, "#1F2028", "#FFA4BE", "love")
        pulse = 1.0 + 0.25 * math.sin(t * 2)
        draw_heart(d, 34, 42, 10 * pulse, "#F25C78")
        draw_heart(d, 128, 42, 10 * pulse, "#FF85A6")
        draw_heart(d, 80, 30 - abs(math.sin(t)) * 6, 8, "#FF9EB8")
        frames.append(im)
    save_gif("love_heart.gif", frames, 80)

    # 5. Shy blushing Shiba covering cheeks
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFF0E2")
        d = ImageDraw.Draw(im)
        draw_card(d, "#FFF0E2")
        ox = math.sin(t * 2) * 3.5
        draw_pet(d, "shiba", 80 + ox, 96, 1.1, "#E39A50", "#FFEAD0", "shy")
        d.ellipse([44 + ox, 104, 66 + ox, 124], fill="#E39A50")
        d.ellipse([94 + ox, 104, 116 + ox, 124], fill="#E39A50")
        draw_heart(d, 126, 46 - abs(math.sin(t)) * 10, 9, "#FF7A9C")
        draw_heart(d, 34, 48 - abs(math.cos(t)) * 8, 7, "#FFA4BE")
        frames.append(im)
    save_gif("love_shy.gif", frames)

    # 6. Fox offering flower bouquet
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FBEFF5")
        d = ImageDraw.Draw(im)
        draw_card(d, "#FBEFF5")
        bob = math.sin(t) * 2.5
        draw_pet(d, "fox", 80, 78 + bob, 0.92, "#E07D4C", "#FFF1E3", "happy_closed")
        d.polygon([(56, 114 + bob), (104, 114 + bob), (80, 150 + bob)], fill="#F8CDD9", outline="#DC88A2", width=2)
        d.rounded_rectangle([68, 124 + bob, 92, 134 + bob], radius=5, fill="#F25C78")
        d.ellipse([48, 100 + bob, 72, 122 + bob], fill="#6BCB77")
        d.ellipse([88, 100 + bob, 112, 122 + bob], fill="#6BCB77")
        d.ellipse([54, 98 + bob, 78, 120 + bob], fill="#FF5C82")
        d.ellipse([82, 98 + bob, 106, 120 + bob], fill="#FF85A6")
        d.ellipse([66, 90 + bob, 94, 114 + bob], fill="#F25C78")
        py = 24 + (i / FRAMES) * 110
        d.ellipse([28 + math.sin(t) * 10, py, 37 + math.sin(t) * 10, py + 7], fill="#FF9EB8")
        d.ellipse([126 - math.cos(t) * 8, (py + 50) % 130, 134 - math.cos(t) * 8, (py + 50) % 130 + 6], fill="#FFB2C9")
        frames.append(im)
    save_gif("love_bouquet.gif", frames)

    # 7. Presenting fluttering love letter
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFE8EE")
        d = ImageDraw.Draw(im)
        draw_card(d, "#FFE8EE")
        bob = math.sin(t * 2) * 3
        draw_pet(d, "bunny", 80, 78, 0.92, "#FFFFFF", "#FFB2C9", "happy_closed", light_outline=True)
        d.rounded_rectangle([40, 100 + bob, 120, 146 + bob], radius=8, fill="#FFFFFF", outline="#E8B2C2", width=3)
        d.line([(42, 102 + bob), (80, 126 + bob), (118, 102 + bob)], fill="#E8B2C2", width=3)
        draw_heart(d, 80, 122 + bob, 11, "#F25C78")
        draw_heart(d, 126, 40 - abs(math.sin(t)) * 8, 8, "#FF85A6")
        frames.append(im)
    save_gif("love_letter.gif", frames)

    # 8. Gentle head pat (clear arm + palm + fingers)
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFF0E2")
        d = ImageDraw.Draw(im)
        draw_card(d, "#FFF0E2")
        squish = math.sin(t * 2) * 2.5
        draw_pet(d, "cat", 80, 108 + squish, 1.04, "#F0A85B", "#FFE4C2", "happy_closed")
        hx = 78 + math.sin(t) * 11
        hy = 52 + abs(math.sin(t)) * 6
        # Sleeve & forearm coming from top-right
        d.line([(146, 16), (hx + 24, hy - 2)], fill="#FFB2C9", width=18)
        d.line([(146, 16), (hx + 24, hy - 2)], fill="#FFE0C7", width=12)
        # Cute hand/palm with little rounded fingers resting on head
        d.rounded_rectangle([hx - 20, hy - 8, hx + 26, hy + 13], radius=10, fill="#FFE0C7", outline="#DCAD8E", width=2)
        for fx in (hx - 16, hx - 6, hx + 4):
            d.ellipse([fx, hy + 5, fx + 9, hy + 16], fill="#FFE0C7", outline="#DCAD8E", width=2)
        draw_heart(d, 36, 46 - (i / FRAMES) * 14, 9, "#F25C78")
        frames.append(im)
    save_gif("love_pat.gif", frames, 80)

    # 9. Cozy couple under blanket
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#F2ECF9")
        d = ImageDraw.Draw(im)
        draw_card(d, "#F2ECF9")
        b = math.sin(t) * 2
        draw_pet(d, "cat", 58, 84 + b, 0.78, "#1F2028", "#FFA4BE", "sleep")
        draw_pet(d, "bunny", 104, 84 - b, 0.78, "#FFFFFF", "#FFB2C9", "sleep", light_outline=True)
        d.rounded_rectangle([20, 94, 140, 148], radius=22, fill="#FF9EB8")
        d.rounded_rectangle([20, 94, 140, 112], radius=12, fill="#FFC4D6")
        draw_heart(d, 80, 42 - abs(math.sin(t)) * 10, 12, "#F25C78")
        frames.append(im)
    save_gif("love_cuddle.gif", frames, 110)

    # 10. Sleeping bear under moon + floating Zzz
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#2C3048")
        d = ImageDraw.Draw(im)
        draw_card(d, "#2C3048")
        d.ellipse([22, 20, 56, 54], fill="#FFE58F")
        d.ellipse([32, 16, 64, 48], fill="#2C3048")
        draw_star(d, 126, 36, 7 + 2 * math.sin(t), "#FFE58F")
        draw_pet(d, "bear", 80, 102 + math.sin(t) * 2.5, 1.02, "#B08268", "#F0D8C4", "sleep")
        zy = 66 - (i / FRAMES) * 26
        d.text((108, zy), "Zzz", fill="#DCE2FF", font=FONT_MD)
        frames.append(im)
    save_gif("love_goodnight.gif", frames, 120)

    # --- EVERYDAY (10) ---
    # 11. Morning bunny + smiling sun
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFF7DF")
        d = ImageDraw.Draw(im)
        draw_card(d, "#FFF7DF")
        d.ellipse([104, 18 + math.sin(t) * 3, 140, 54 + math.sin(t) * 3], fill="#FFD166")
        draw_pet(d, "bunny", 72, 100 - abs(math.sin(t)) * 7, 1.02, "#FFFFFF", "#FFB4C8", "happy_closed", light_outline=True)
        draw_star(d, 32, 46, 8 + 2 * math.cos(t), "#FFD166")
        frames.append(im)
    save_gif("daily_morning.gif", frames)

    # 12. Orange cat eating steaming ramen bowl
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFEDE0")
        d = ImageDraw.Draw(im)
        draw_card(d, "#FFEDE0")
        draw_pet(d, "cat", 80, 74 + abs(math.sin(t * 2)) * -3.5, 0.92, "#F0A85B", "#FFE4C2", "happy")
        # Fluffy rice/noodle mound + orange bowl tucked right under chin
        d.pieslice([48, 88, 112, 134], 180, 360, fill="#FFF9E6", outline="#E5C89A", width=2)
        d.pieslice([44, 78, 116, 148], 0, 180, fill="#F47C48", outline="#C9592C", width=3)
        d.rectangle([50, 112, 110, 118], fill="#FFFFFF")
        # Chopsticks
        d.line([(92, 108), (134, 82)], fill="#7A4B32", width=4)
        d.line([(96, 114), (138, 92)], fill="#7A4B32", width=4)
        # Rising steam wisps clearly at left edge
        s_off = (i / FRAMES) * 14
        d.arc([24, 92 - s_off, 34, 106 - s_off], 180, 360, fill="#FFFFFF", width=3)
        d.arc([34, 82 - s_off, 44, 96 - s_off], 180, 360, fill="#FFFFFF", width=3)
        frames.append(im)
    save_gif("daily_eat.gif", frames)

    # 13. Shiba sipping bubble tea
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFF2E2")
        d = ImageDraw.Draw(im)
        draw_card(d, "#FFF2E2")
        bob = math.sin(t * 2) * 3
        draw_pet(d, "shiba", 68, 90, 0.98, "#E39A50", "#FFEAD0", "happy_closed")
        d.rounded_rectangle([98, 86 + bob, 134, 140 + bob], radius=9, fill="#D8A878", outline="#FFFFFF", width=2)
        d.rounded_rectangle([95, 80 + bob, 137, 90 + bob], radius=4, fill="#F25C78")
        d.line([(116, 80 + bob), (122, 54 + bob)], fill="#F25C78", width=5)
        for bx in (106, 116, 126):
            d.ellipse([bx - 3, 128 + bob, bx + 3, 134 + bob], fill="#4A2C20")
        draw_heart(d, 126, 40 - abs(math.sin(t)) * 6, 8, "#FF85A6")
        frames.append(im)
    save_gif("daily_boba.gif", frames)

    # 14. Cat & bunny skipping together
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#E3F2FD")
        d = ImageDraw.Draw(im)
        draw_card(d, "#E3F2FD")
        b1 = -abs(math.sin(t)) * 8
        b2 = -abs(math.cos(t)) * 8
        draw_pet(d, "cat", 52, 102 + b1, 0.78, "#1F2028", "#FFA4BE", "happy")
        draw_pet(d, "bunny", 108, 102 + b2, 0.78, "#FFFFFF", "#FFB2C9", "happy", light_outline=True)
        draw_heart(d, 80, 40 + math.sin(t) * 6, 11, "#F25C78")
        frames.append(im)
    save_gif("daily_date.gif", frames)

    # 15. Crying blue-grey cat with tear stream
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#E6EEF9")
        d = ImageDraw.Draw(im)
        draw_card(d, "#E6EEF9")
        draw_pet(d, "cat", 80, 92, 1.05, "#8FA4BE", "#DCE6F2", "sad")
        drop = (i / FRAMES) * 30
        d.rounded_rectangle([54, 92, 66, 134], radius=5, fill="#7FC8FF")
        d.rounded_rectangle([94, 92, 106, 134], radius=5, fill="#7FC8FF")
        draw_tear(d, 60, 104 + drop, 6)
        draw_tear(d, 100, 100 + (drop + 15) % 30, 6)
        frames.append(im)
    save_gif("daily_cry.gif", frames, 75)

    # 16. Matcha frog jumping happily with pom-poms
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#E2F4E6")
        d = ImageDraw.Draw(im)
        draw_card(d, "#E2F4E6")
        jy = -abs(math.sin(t)) * 14
        draw_pet(d, "frog", 80, 104 + jy, 0.98, "#70BA78", "#B4E6B8", "happy_closed")
        d.ellipse([20, 88 + jy, 48, 116 + jy], fill="#FFD166")
        d.ellipse([112, 88 + jy, 140, 116 + jy], fill="#FF85A6")
        draw_star(d, 34, 42 + math.cos(t) * 6, 9, "#FFD166")
        draw_star(d, 126, 42 + math.sin(t) * 6, 9, "#58A36D")
        frames.append(im)
    save_gif("daily_cheer.gif", frames, 80)

    # 17. Laughing shaking cat
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FFF4E0")
        d = ImageDraw.Draw(im)
        draw_card(d, "#FFF4E0")
        jx = math.sin(t * 4) * 3.5
        jy = abs(math.cos(t * 4)) * 3.0
        draw_pet(d, "cat", 80 + jx, 94 + jy, 1.08, "#F0A85B", "#FFE4C2", "laugh")
        draw_tear(d, 30, 76 + (i % 4) * 3, 6)
        draw_tear(d, 130, 76 + ((i + 2) % 4) * 3, 6)
        frames.append(im)
    save_gif("daily_laugh.gif", frames, 70)

    # 18. Pouting angry bunny
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#FCEAEF")
        d = ImageDraw.Draw(im)
        draw_card(d, "#FCEAEF")
        ox = math.sin(t * 3) * 3
        draw_pet(d, "bunny", 80 + ox, 98, 1.05, "#FFFFFF", "#FFB2C9", "angry", light_outline=True)
        pulse = 1.0 + 0.25 * math.sin(t * 2)
        draw_anger(d, 122, 42, 12 * pulse)
        draw_anger(d, 38, 52, 8 * pulse)
        frames.append(im)
    save_gif("daily_angry.gif", frames, 75)

    # 19. Dashing fox running with speed lines
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#E1F2EE")
        d = ImageDraw.Draw(im)
        draw_card(d, "#E1F2EE")
        shift = (i % 4) * 8
        d.line([(16 + shift, 66), (48 + shift, 66)], fill="#66BCA9", width=5)
        d.line([(10 + shift, 92), (44 + shift, 92)], fill="#66BCA9", width=5)
        d.line([(18 + shift, 118), (52 + shift, 118)], fill="#66BCA9", width=5)
        draw_pet(d, "fox", 92, 96 - abs(math.sin(t * 2)) * 8, 0.98, "#E07D4C", "#FFF1E3", "happy")
        draw_heart(d, 130, 42 + math.sin(t) * 4, 8, "#F25C78")
        frames.append(im)
    save_gif("daily_run.gif", frames, 70)

    # 20. Cool sunglasses black cat nodding
    frames = []
    for i in range(FRAMES):
        t = i / FRAMES * 2 * math.pi
        im = Image.new("RGB", (SIZE, SIZE), "#E3F2FD")
        d = ImageDraw.Draw(im)
        draw_card(d, "#E3F2FD")
        by = math.sin(t * 2) * 3.5
        draw_pet(d, "cat", 80, 96 + by, 1.08, "#1F2028", "#FFA4BE", "cool")
        # Cool sunglasses
        d.rounded_rectangle([46, 80 + by, 76, 100 + by], radius=6, fill="#101218")
        d.rounded_rectangle([84, 80 + by, 114, 100 + by], radius=6, fill="#101218")
        d.rectangle([74, 85 + by, 86, 91 + by], fill="#101218")
        d.line([(52, 85 + by), (60, 94 + by)], fill="#FFFFFF", width=3)
        d.line([(90, 85 + by), (98, 94 + by)], fill="#FFFFFF", width=3)
        draw_star(d, 32, 46, 9 + 3 * math.sin(t * 2), "#FFD166")
        draw_star(d, 128, 46, 9 + 3 * math.cos(t * 2), "#FFD166")
        frames.append(im)
    save_gif("daily_ok.gif", frames, 90)


if __name__ == "__main__":
    make_all()
