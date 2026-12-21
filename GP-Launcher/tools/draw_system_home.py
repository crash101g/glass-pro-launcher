"""Draw the System Home tile's banner: Amazon's home screen, shown as a 16:9 tile reading "Amazon Home Launcher".
Usage (needs Pillow): python3 tools/draw_system_home.py launcher/app/src/main/assets/fonts/Outfit.ttf \
         launcher/app/src/main/res/drawable-xhdpi/banner_original_home.png      (renders at 4x, saves 640x360)
Same blue as res/drawable/icon_original_home.xml; the house is res/drawable/ic_home.xml's path."""
import sys
from PIL import Image, ImageDraw, ImageFont

FONT, OUT = sys.argv[1], sys.argv[2]
WN, HN, K = 640, 360, 4
W, H = WN * K, HN * K
def s(v): return int(round(v * K))
def hexc(h): return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))
def lerp(a, b, t): return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))

# Background: icon_original_home.xml's gradient (#3B82C9 top-left to #15365E bottom-right)
SW, SH = 160, 90
g = Image.new("RGB", (SW, SH)); px = g.load()
for y in range(SH):
    for x in range(SW):
        px[x, y] = lerp(hexc("#3b82c9"), hexc("#15365e"), (x / (SW - 1) * 0.55 + y / (SH - 1) * 0.45))
img = g.resize((W, H), Image.BICUBIC)
d = ImageDraw.Draw(img)

# House (ic_home.xml, 24x24 viewport), centred above the words
HOUSE = [(12, 3.2), (2.6, 11.4), (3, 12.4), (5, 12.4), (5, 20), (6, 21), (10, 21), (10, 15.5), (14, 15.5),
         (14, 21), (18, 21), (19, 20), (19, 12.4), (21, 12.4), (21.4, 11.4)]
size, top = 118, 34               # house drawn size and top edge (output pixels)
sc = size / 24
d.polygon([(s(WN / 2 - size / 2 + x * sc), s(top - 3 * sc + y * sc)) for x, y in HOUSE], fill=hexc("#f2ffff"))

def font(px_size, weight):
    f = ImageFont.truetype(FONT, s(px_size))
    f.set_variation_by_axes([weight])
    return f

def centered(text, f, cy):
    l, t, r, b = d.textbbox((0, 0), text, font=f)
    d.text(((W - (r - l)) / 2 - l, s(cy) - (b + t) / 2), text, font=f, fill=(255, 255, 255))

centered("Amazon Home", font(70, 600), 212)
centered("Launcher", font(70, 600), 290)

img.resize((WN, HN), Image.LANCZOS).save(OUT, optimize=True)
print(OUT)
