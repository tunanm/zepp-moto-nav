"""Vẽ mũi tên cho đồng hồ: python3 watch/tools/make_turns.py (cần Pillow)."""
import math
from pathlib import Path

from PIL import Image, ImageDraw

SIZE, K = 160, 4  # vẽ to gấp 4 rồi thu nhỏ cho mịn
WHITE, DIM = (255, 255, 255, 255), (110, 110, 110, 255)
ASSETS = Path(__file__).resolve().parent.parent / "assets"


def canvas():
    img = Image.new("RGBA", (SIZE * K, SIZE * K), (0, 0, 0, 0))
    return img, ImageDraw.Draw(img)


def stroke(d, pts, color=WHITE, w=20):
    pts = [(x * K, y * K) for x, y in pts]
    d.line(pts, fill=color, width=w * K, joint="curve")
    r = w * K / 2
    for x, y in (pts[0], pts[-1]):
        d.ellipse((x - r, y - r, x + r, y + r), fill=color)


def head(d, x, y, deg, s=30):
    """Đầu mũi tên tại (x, y), deg = 0 là hướng lên, tăng theo chiều kim đồng hồ."""
    a = math.radians(deg)
    f, n = (math.sin(a), -math.cos(a)), (math.cos(a), math.sin(a))
    p = [(x + f[0] * s, y + f[1] * s), (x + n[0] * s, y + n[1] * s), (x - n[0] * s, y - n[1] * s)]
    d.polygon([(px * K, py * K) for px, py in p], fill=WHITE)


def arc(cx, cy, r, a0, a1, n=40):
    """Góc 0 là hướng lên, tăng theo chiều kim đồng hồ."""
    return [
        (cx + r * math.sin(math.radians(a)), cy - r * math.cos(math.radians(a)))
        for a in (a0 + (a1 - a0) * i / n for i in range(n + 1))
    ]


def turn(deg):
    """Đi lên từ dưới rồi rẽ phải `deg` độ."""
    img, d = canvas()
    a = math.radians(deg)
    length = 48 if deg <= 90 else 52
    start_x = 80 - (28 if deg >= 45 else 14)
    y = 72 if deg <= 90 else 46
    end = (start_x + math.sin(a) * length, y - math.cos(a) * length)
    stroke(d, [(start_x, 145), (start_x, y), end])
    head(d, *end, deg)
    return img


def straight():
    img, d = canvas()
    stroke(d, [(80, 145), (80, 50)])
    head(d, 80, 48, 0, 34)
    return img


def u_turn():
    img, d = canvas()
    stroke(d, [(48, 145), (48, 62), *arc(80, 62, 32, -90, 90), (112, 96)])
    head(d, 112, 98, 180)
    return img


def keep():
    img, d = canvas()
    stroke(d, [(80, 145), (80, 100), (48, 60), (48, 30)], DIM, 14)
    stroke(d, [(80, 145), (80, 100), (112, 62), (112, 48)])
    head(d, 112, 46, 0, 28)
    return img


def roundabout(exit_deg):
    """Vào từ dưới, đi ngược chiều kim đồng hồ (luật bên phải) tới lối ra; góc 0 là đi thẳng."""
    img, d = canvas()
    c, r = (80, 78), 34
    stroke(d, arc(*c, r, 0, 360), DIM, 12)
    if exit_deg is None:
        stroke(d, [(80, 150), (80, 112)])
        head(d, 80, 118, 0, 24)
        return img
    end = 180 - (180 - exit_deg) % 360 if exit_deg != 180 else -160
    stroke(d, [(80, 150), *arc(*c, r, 180, end)], w=16)
    a = math.radians(exit_deg if exit_deg != 180 else -160)
    p = lambda k: (c[0] + math.sin(a) * k, c[1] - math.cos(a) * k)
    stroke(d, [p(r), p(r + 12)], w=16)
    head(d, *p(r + 12), math.degrees(a), 24)
    return img


def destination():
    img, d = canvas()
    d.ellipse([v * K for v in (42, 14, 118, 90)], fill=WHITE)
    d.polygon([(x * K, y * K) for x, y in ((49, 74), (111, 74), (80, 146))], fill=WHITE)
    d.ellipse([v * K for v in (64, 36, 96, 68)], fill=(0, 0, 0, 255))
    return img


def ferry():
    img, d = canvas()
    d.polygon([(x * K, y * K) for x, y in ((20, 84), (140, 84), (116, 120), (44, 120))], fill=WHITE)
    d.rectangle([v * K for v in (52, 46, 108, 76)], fill=WHITE)
    stroke(d, [(24, 138), (52, 132), (80, 138), (108, 132), (136, 138)], DIM, 8)
    return img


def mirror(img):
    return img.transpose(Image.Transpose.FLIP_LEFT_RIGHT)


icons = {
    "none": canvas()[0],
    "s": straight(),
    "r": turn(90), "sr": turn(45), "hr": turn(135), "ur": u_turn(), "kr": keep(),
    "o": roundabout(None), "or": roundabout(90), "os": roundabout(0), "ol": roundabout(-90), "ou": roundabout(180),
    "d": destination(), "f": ferry(),
}
for right in ("r", "sr", "hr", "ur", "kr"):
    icons[right[:-1] + "l"] = mirror(icons[right])

for target in ("round", "square"):
    for name, img in icons.items():
        img.resize((SIZE, SIZE), Image.Resampling.LANCZOS).save(ASSETS / target / f"turn-{name}.png", optimize=True)
