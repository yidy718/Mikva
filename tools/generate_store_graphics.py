#!/usr/bin/env python3
"""Generate Play Store 512x512 icon and 1024x500 feature graphic for Mikva Android."""
import math
import os
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
STORE_DIR = os.path.join(ROOT, "store")
os.makedirs(STORE_DIR, exist_ok=True)


def draw_mikva_emblem(draw: ImageDraw.ImageDraw, cx: float, cy: float, radius: float,
                      drop_color=(255, 255, 255), hole_color=(27, 79, 114)):
    """Draw stylized water-drop + map-pin emblem matching ic_launcher_foreground.xml."""
    # Teardrop polygon (smooth high-res curve)
    pts = []
    # Top tip at (cx, cy - radius * 1.15), bulb centered around (cx, cy + radius * 0.25)
    bulb_cy = cy + radius * 0.22
    bulb_r = radius * 0.78
    # Build smooth teardrop using upper cubic-like taper + circular bottom arc
    tip_y = cy - radius * 1.12
    steps = 120
    # Right side from tip to tangent (angle -30 deg on bulb)
    tangent_angle = -math.radians(28)
    rx = cx + bulb_r * math.cos(tangent_angle)
    ry = bulb_cy + bulb_r * math.sin(tangent_angle)
    for i in range(steps + 1):
        t = i / steps
        # Quadratic bezier from tip to right tangent
        cpx = cx + bulb_r * 0.52
        cpy = tip_y + (ry - tip_y) * 0.55
        x = (1 - t) ** 2 * cx + 2 * (1 - t) * t * cpx + t ** 2 * rx
        y = (1 - t) ** 2 * tip_y + 2 * (1 - t) * t * cpy + t ** 2 * ry
        pts.append((x, y))
    # Bottom arc from -28 deg to 208 deg
    start_a = tangent_angle
    end_a = math.pi - tangent_angle
    for i in range(1, steps + 1):
        a = start_a + (end_a - start_a) * (i / steps)
        pts.append((cx + bulb_r * math.cos(a), bulb_cy + bulb_r * math.sin(a)))
    # Left side from left tangent back to tip
    lx = cx - (rx - cx)
    ly = ry
    for i in range(1, steps + 1):
        t = i / steps
        cpx = cx - bulb_r * 0.52
        cpy = tip_y + (ly - tip_y) * 0.55
        x = (1 - t) ** 2 * lx + 2 * (1 - t) * t * cpx + t ** 2 * cx
        y = (1 - t) ** 2 * ly + 2 * (1 - t) * t * cpy + t ** 2 * tip_y
        pts.append((x, y))

    draw.polygon(pts, fill=drop_color)
    inner_r = bulb_r * 0.42
    draw.ellipse(
        [cx - inner_r, bulb_cy - inner_r, cx + inner_r, bulb_cy + inner_r],
        fill=hole_color,
    )


def make_icon():
    scale = 4
    size = 512 * scale
    img = Image.new("RGB", (size, size), (27, 79, 114))
    draw = ImageDraw.Draw(img)

    # Subtle vertical gradient
    for y in range(size):
        t = y / size
        r = int(20 + (34 - 20) * t)
        g = int(66 + (102 - 66) * t)
        b = int(98 + (146 - 98) * t)
        draw.line([(0, y), (size, y)], fill=(r, g, b))

    draw_mikva_emblem(draw, size / 2, size / 2, radius=size * 0.31,
                      drop_color=(255, 255, 255), hole_color=(27, 79, 114))

    out = img.resize((512, 512), Image.Resampling.LANCZOS)
    out.save(os.path.join(STORE_DIR, "icon-512.png"))


def make_feature():
    scale = 2
    w, h = 1024 * scale, 500 * scale
    img = Image.new("RGB", (w, h), (27, 79, 114))
    draw = ImageDraw.Draw(img)

    # Deep blue-to-teal subtle horizontal gradient
    for x in range(w):
        t = x / w
        r = int(20 + (20 - 20) * t)
        g = int(62 + (116 - 62) * t)
        b = int(96 + (120 - 96) * t)
        draw.line([(x, 0), (x, h)], fill=(r, g, b))

    # Subtle decorative rings on the left
    cx, cy = int(w * 0.20), int(h * 0.50)
    for mult, col in [(1.45, (30, 92, 130)), (1.12, (36, 108, 148))]:
        rad = int(h * 0.28 * mult)
        draw.ellipse([cx - rad, cy - rad, cx + rad, cy + rad], fill=col)

    draw_mikva_emblem(draw, cx, cy, radius=h * 0.25,
                      drop_color=(255, 255, 255), hole_color=(24, 82, 118))

    font_title = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 74 * scale)
    font_sub = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 28 * scale)
    font_pill = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 19 * scale)

    tx = int(w * 0.36)
    draw.text((tx, int(h * 0.21)), "Mikva", fill=(255, 255, 255), font=font_title)
    draw.text(
        (tx, int(h * 0.44)),
        "Mikvah · Shul & Minyanim · Kosher Food",
        fill=(214, 234, 248),
        font=font_sub,
    )
    draw.text(
        (tx, int(h * 0.55)),
        "Kivrei Tzadikim · Hachnasat Orchim",
        fill=(190, 224, 242),
        font=font_sub,
    )

    # Feature pills at bottom
    pills = ["Android Auto", "Kosher Phone Ready", "Offline Cache"]
    px = tx
    py = int(h * 0.70)
    for label in pills:
        bbox = draw.textbbox((0, 0), label, font=font_pill)
        tw = bbox[2] - bbox[0]
        th = bbox[3] - bbox[1]
        pad_x, pad_y = 16 * scale, 10 * scale
        draw.rounded_rectangle(
            [px, py, px + tw + pad_x * 2, py + th + pad_y * 2],
            radius=20 * scale,
            fill=(255, 255, 255),
        )
        draw.text((px + pad_x, py + pad_y - 2 * scale), label, fill=(20, 72, 104), font=font_pill)
        px += tw + pad_x * 2 + 12 * scale

    out = img.resize((1024, 500), Image.Resampling.LANCZOS)
    out.save(os.path.join(STORE_DIR, "feature-1024x500.png"))


if __name__ == "__main__":
    make_icon()
    make_feature()
    print("Generated store/icon-512.png and store/feature-1024x500.png")
