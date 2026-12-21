"""Draw Glass Pro Launcher's square app icon: the glass tile from banner.png, reading "Glass / PRO / Launcher".
Usage (needs Pillow): python3 tools/draw_icon.py launcher/app/src/main/assets/fonts/Outfit.ttf \
         launcher/app/src/main/res/drawable-xhdpi/icon.png      (renders at 4x, saves 360x360)
Fire OS 6 shows sideloaded apps by this square icon (grey bars either side); the 16:9 banner is used elsewhere."""
import sys
from PIL import Image, ImageDraw, ImageFont, ImageFilter

FONT, OUT = sys.argv[1], sys.argv[2]
N, K = 360, 4            # output size, supersampling
W = N * K
def s(v): return int(round(v * K))

def lerp(a, b, t): return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))
def hexc(h): return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))

def radial(size, center, radius, inner, outer):
    g = Image.new("RGB", (size, size))
    px = g.load()
    cx, cy = center
    for y in range(size):
        for x in range(size):
            d = (((x - cx) ** 2 + (y - cy) ** 2) ** 0.5) / radius
            px[x, y] = lerp(inner, outer, min(d, 1.0))
    return g

# Background: navy, purple glow behind the tile (as in banner.png)
SM = 180  # gradients drawn small, then scaled up (smooth, fast)
bg = radial(SM, (SM * 0.47, SM * 0.42), SM * 0.78, hexc("#2a2464"), hexc("#090b1c")).resize((W, W), Image.BICUBIC)

# Tile body: light top-left to dark bottom-right, purple glow in the middle
lin = Image.new("RGB", (SM, SM)); lp = lin.load()
for y in range(SM):
    for x in range(SM):
        lp[x, y] = lerp(hexc("#6c6c8e"), hexc("#3e3d5a"), (x + y) / (2 * SM - 2))
glow = radial(SM, (SM * 0.5, SM * 0.47), SM * 0.55, hexc("#5a4ca3"), hexc("#000000"))
mask = radial(SM, (SM * 0.5, SM * 0.47), SM * 0.55, (255, 255, 255), (0, 0, 0)).convert("L")
body = Image.composite(glow, lin, mask.point(lambda v: int(v * 0.85))).resize((W, W), Image.BICUBIC)

T0, T1, R = 30, 330, 64
tile_mask = Image.new("L", (W, W), 0)
ImageDraw.Draw(tile_mask).rounded_rectangle((s(T0), s(T0), s(T1), s(T1)), radius=s(R), fill=255)
img = bg.copy()
# soft shadow under the tile
sh = Image.new("L", (W, W), 0)
ImageDraw.Draw(sh).rounded_rectangle((s(T0 + 4), s(T0 + 10), s(T1 + 4), s(T1 + 12)), radius=s(R), fill=150)
img = Image.composite(Image.new("RGB", (W, W), hexc("#05060f")), img, sh.filter(ImageFilter.GaussianBlur(s(10))))
img.paste(body, (0, 0), tile_mask)

d = ImageDraw.Draw(img)
d.rounded_rectangle((s(T0), s(T0), s(T1), s(T1)), radius=s(R), outline=hexc("#c3c2d3"), width=s(5))

# Glare: arc round the top-left corner into a straight stroke (round ends)
HW = s(9)
cx, cy, r = 102, 102, 40
d.arc((s(cx - r), s(cy - r), s(cx + r), s(cy + r)), 180, 270, fill=hexc("#e9e9ef"), width=HW)
d.line((s(cx), s(cy - r) + HW // 2 - 1, s(214), s(cy - r) + HW // 2 - 1), fill=hexc("#e9e9ef"), width=HW)
for (ex, ey) in ((s(cx - r) + HW // 2 - 1, s(cy)), (s(214), s(cy - r) + HW // 2 - 1)):
    d.ellipse((ex - HW // 2, ey - HW // 2, ex + HW // 2, ey + HW // 2), fill=hexc("#e9e9ef"))

def font(size, weight):
    f = ImageFont.truetype(FONT, s(size))
    f.set_variation_by_axes([weight])
    return f

def centered(text, f, cy, fill, spacing=0):
    if not spacing:
        l, t, r_, b = d.textbbox((0, 0), text, font=f)
        d.text(((W - (r_ - l)) / 2 - l, s(cy) - (b + t) / 2), text, font=f, fill=fill)
        return
    widths = [d.textlength(c, font=f) for c in text]
    total = sum(widths) + s(spacing) * (len(text) - 1)
    l, t, r_, b = d.textbbox((0, 0), text, font=f)
    x = (W - total) / 2
    for c, w in zip(text, widths):
        d.text((x, s(cy) - (b + t) / 2), c, font=f, fill=fill)
        x += w + s(spacing)

WHITE = hexc("#ffffff")
centered("Glass", font(84, 500), 136, WHITE)
# PRO pill
PW, PH, PY = 116, 44, 209
d.rounded_rectangle((s(180 - PW / 2), s(PY - PH / 2), s(180 + PW / 2), s(PY + PH / 2)), radius=s(PH / 2), fill=WHITE)
centered("PRO", font(28, 650), PY, hexc("#1a2050"), spacing=4)
centered("Launcher", font(48, 500), 272, WHITE)

img.resize((N, N), Image.LANCZOS).save(OUT, optimize=True)
print(OUT)
