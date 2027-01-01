#!/usr/bin/env python3
"""Generate app icons (all densities + adaptive foreground) and README UI
previews for FerroPDF (Rust). 0% Ads. Files stay on your own device.

Whitish premium design system, shared with the native Kotlin UI:
background #FAFAFC, white cards with soft shadows, ink #111318,
muted #6B7280, brand gradient #FF3B30 -> #FF7A45. The glyph paths below
mirror Icons.kt (GlyphView, 24x24 grid) so the previews are faithful
design renders of the real screens — real vector glyphs, never letter
tiles. Previews render at 2x and downscale to 1080x2520 for clean edges.
Requires Pillow. Run: python3 tools/generate_assets.py
"""
import math
import os

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app/src/main/res")
DOCS = os.path.join(ROOT, "docs")

BG = (250, 250, 252)          # #FAFAFC
SURFACE = (255, 255, 255)
SURFACE2 = (244, 245, 248)
STROKE = (232, 234, 240)      # #E8EAF0
INK = (17, 19, 24)            # #111318
MUTED = (107, 114, 128)       # #6B7280
BRAND1 = (255, 59, 48)        # #FF3B30
BRAND2 = (255, 122, 69)       # #FF7A45
GREEN = (22, 163, 74)
GREEN2 = (34, 197, 94)
RUST_DOT = (232, 93, 31)
BLUE1, BLUE2 = (47, 124, 255), (27, 79, 216)

FONT_BOLD = "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf"
FONT_REG = "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf"


def font(size, bold=True):
    return ImageFont.truetype(FONT_BOLD if bold else FONT_REG, int(size))


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def gradient(size, c1, c2):
    w, h = size
    sw, sh = min(w, 160), min(h, 160)
    img = Image.new("RGB", (sw, sh))
    px = img.load()
    for y in range(sh):
        for x in range(sw):
            t = (x / max(sw - 1, 1) + y / max(sh - 1, 1)) / 2
            px[x, y] = lerp(c1, c2, t)
    return img.resize((w, h), Image.BILINEAR)


def rounded_mask(size, radius):
    mask = Image.new("L", size, 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [0, 0, size[0] - 1, size[1] - 1], radius, fill=255)
    return mask


def paste_rounded(base, box, c1, c2, radius):
    """Paste a diagonal-gradient rounded rect into base at box."""
    x0, y0, x1, y1 = [int(v) for v in box]
    tile = gradient((x1 - x0, y1 - y0), c1, c2).convert("RGBA")
    tile.putalpha(rounded_mask(tile.size, int(radius)))
    base.paste(tile, (x0, y0), tile)
    return ImageDraw.Draw(base)


def paste_circle(base, cx, cy, r, c1, c2):
    """Paste a diagonal-gradient circle into base."""
    d = int(r * 2)
    tile = gradient((d, d), c1, c2).convert("RGBA")
    mask = Image.new("L", (d, d), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, d - 1, d - 1], fill=255)
    tile.putalpha(mask)
    base.paste(tile, (int(cx - r), int(cy - r)), tile)
    return ImageDraw.Draw(base)


def soft_shadow(base, box, radius, blur, dy, alpha=30, color=(17, 19, 24)):
    """Blurred rounded-rect shadow, rendered on a cropped layer."""
    x0, y0, x1, y1 = [int(v) for v in box]
    m = int(blur * 3)
    layer = Image.new("RGBA", (x1 - x0 + 2 * m, y1 - y0 + 2 * m), (0, 0, 0, 0))
    ImageDraw.Draw(layer).rounded_rectangle(
        [m, m, m + (x1 - x0), m + (y1 - y0)], radius,
        fill=color + (alpha,))
    layer = layer.filter(ImageFilter.GaussianBlur(blur))
    base.alpha_composite(layer, (x0 - m, y0 - m + int(dy)))


def shadow_card(base, box, radius, fill=SURFACE, outline=STROKE):
    """White card with a soft drop shadow, like the Kotlin elevation."""
    soft_shadow(base, box, radius, blur=5 * S, dy=2.5 * S, alpha=26)
    d = ImageDraw.Draw(base)
    d.rounded_rectangle([int(v) for v in box], radius, fill=fill,
                        outline=outline, width=LW)
    return d


# --------------------------------------------------------------- glyphs
# Same 24x24 path geometry as Icons.kt GlyphView.

class Glyph:
    def __init__(self, draw, box, color, stroke_units=2.0):
        self.d = draw
        self.x0, self.y0, self.x1, self.y1 = box
        self.s = (self.x1 - self.x0) / 24.0
        self.color = color
        self.w = max(2, int(stroke_units * self.s))

    def X(self, v):
        return self.x0 + v * self.s

    def Y(self, v):
        return self.y0 + v * self.s

    def line(self, x1, y1, x2, y2):
        self.d.line([self.X(x1), self.Y(y1), self.X(x2), self.Y(y2)],
                    fill=self.color, width=self.w)
        for cx, cy in ((x1, y1), (x2, y2)):  # round caps
            r = self.w / 2
            self.d.ellipse([self.X(cx) - r, self.Y(cy) - r,
                            self.X(cx) + r, self.Y(cy) + r], fill=self.color)

    def poly(self, pts, close=False):
        p = [(self.X(pts[i]), self.Y(pts[i + 1])) for i in range(0, len(pts), 2)]
        if close:
            p.append(p[0])
        self.d.line(p, fill=self.color, width=self.w, joint="curve")
        for cx, cy in (p[0], p[-1]):
            r = self.w / 2
            self.d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=self.color)

    def rect(self, x1, y1, x2, y2, r=1.6):
        self.d.rounded_rectangle(
            [self.X(x1), self.Y(y1), self.X(x2), self.Y(y2)],
            r * self.s, outline=self.color, width=self.w)

    def circle(self, cx, cy, r):
        self.d.ellipse([self.X(cx - r), self.Y(cy - r),
                        self.X(cx + r), self.Y(cy + r)],
                       outline=self.color, width=self.w)

    def dot(self, cx, cy, r):
        self.d.ellipse([self.X(cx - r), self.Y(cy - r),
                        self.X(cx + r), self.Y(cy + r)], fill=self.color)

    def arc(self, x1, y1, x2, y2, start, sweep):
        self.d.arc([self.X(x1), self.Y(y1), self.X(x2), self.Y(y2)],
                   start, start + sweep, fill=self.color, width=self.w)

    def bezier(self, pts):
        """pts: list of cubic segments [(p0,p1,p2,p3), ...] in grid units."""
        out = []
        for p0, p1, p2, p3 in pts:
            for i in range(25):
                t = i / 24
                mt = 1 - t
                x = (mt**3 * p0[0] + 3 * mt**2 * t * p1[0]
                     + 3 * mt * t**2 * p2[0] + t**3 * p3[0])
                y = (mt**3 * p0[1] + 3 * mt**2 * t * p1[1]
                     + 3 * mt * t**2 * p2[1] + t**3 * p3[1])
                out.append((self.X(x), self.Y(y)))
        self.d.line(out, fill=self.color, width=self.w, joint="curve")

    def doc(self, x1, y1, x2, y2):
        fold = (x2 - x1) * 0.34
        self.poly([x1, y1, x2 - fold, y1, x2, y1 + fold, x2, y2, x1, y2],
                  close=True)
        self.poly([x2 - fold, y1, x2 - fold, y1 + fold, x2, y1 + fold])


def draw_glyph(draw, name, box, color, stroke_units=2.0):
    g = Glyph(draw, box, color, stroke_units)
    if name in ("logo", "file"):
        g.doc(6.5, 3, 17.5, 21)
        g.line(9.5, 12.5, 14.5, 12.5)
        g.line(9.5, 16, 13.5, 16)
    elif name == "upload":
        g.line(12, 15.5, 12, 4.5)
        g.poly([7.5, 8.5, 12, 4, 16.5, 8.5])
        g.poly([4.5, 15, 4.5, 19, 19.5, 19, 19.5, 15])
    elif name == "download":
        g.line(12, 4, 12, 15)
        g.poly([7.5, 11, 12, 15.5, 16.5, 11])
        g.line(4.5, 19.5, 19.5, 19.5)
    elif name == "share":
        g.circle(6, 12, 2.6); g.circle(17.5, 5.5, 2.6); g.circle(17.5, 18.5, 2.6)
        g.line(8.3, 10.8, 15.2, 6.7); g.line(8.3, 13.2, 15.2, 17.3)
    elif name == "check":
        g.poly([5, 12.5, 10, 17.5, 19, 6.5])
    elif name == "chevron-right":
        g.poly([9.5, 5.5, 16, 12, 9.5, 18.5])
    elif name == "chevron-left":
        g.poly([14.5, 5.5, 8, 12, 14.5, 18.5])
    elif name == "search":
        g.circle(10.5, 10.5, 6.5); g.line(15.5, 15.5, 20.5, 20.5)
    elif name == "no-upload":
        g.line(12, 14.5, 12, 5)
        g.poly([8, 8.5, 12, 4.5, 16, 8.5])
        g.poly([5, 14.5, 5, 19, 19, 19, 19, 14.5])
        g.line(4, 4, 20, 20)
    elif name == "user-check":
        g.circle(10, 7, 3.4)
        g.arc(4.5, 13, 15.5, 20, 180, 180)
        g.poly([15, 18.5, 17.2, 20.7, 21.2, 16.2])
    elif name == "infinity":
        g.bezier([((12, 12), (10, 8), (4, 6.5), (4, 12)),
                  ((4, 12), (4, 17.5), (10, 16), (12, 12)),
                  ((12, 12), (14, 8), (20, 6.5), (20, 12)),
                  ((20, 12), (20, 17.5), (14, 16), (12, 12))])
    elif name == "shield":
        g.poly([12, 3, 19, 5.5, 19, 11])
        g.bezier([((19, 11), (19, 16.5), (15.8, 19.5), (12, 21)),
                  ((12, 21), (8.2, 19.5), (5, 16.5), (5, 11))])
        g.poly([5, 11, 5, 5.5, 12, 3])
        g.poly([9, 11.8, 11.2, 14, 15.2, 9.3])
    elif name == "merge":
        g.rect(2.8, 3.5, 10.2, 13.5); g.rect(13.8, 3.5, 21.2, 13.5)
        g.line(5, 7.5, 8, 7.5); g.line(16, 7.5, 19, 7.5)
        g.line(12, 15, 12, 20.3)
        g.poly([9.3, 17.6, 12, 20.5, 14.7, 17.6])
    elif name == "pdf-to-word":
        g.doc(3.5, 4, 13, 20)
        g.line(6.2, 12, 10.3, 12); g.line(6.2, 15.5, 9.3, 15.5)
        g.line(14.5, 12, 20.5, 12)
        g.poly([17.6, 9.2, 20.6, 12, 17.6, 14.8])
    elif name == "word-to-pdf":
        g.doc(6.5, 2.8, 17.5, 15)
        g.line(9.3, 9.2, 14.7, 9.2); g.line(9.3, 12.2, 13.2, 12.2)
        g.line(12, 16.4, 12, 20.8)
        g.poly([9.4, 18.4, 12, 21, 14.6, 18.4])
    elif name == "split":
        g.circle(6, 6, 2.6); g.circle(6, 18, 2.6)
        g.line(8.2, 7.6, 20, 18); g.line(8.2, 16.4, 20, 6)
    elif name == "delete":
        g.line(4, 6.5, 20, 6.5)
        g.poly([9.5, 6.5, 9.5, 3.8, 14.5, 3.8, 14.5, 6.5])
        g.poly([6, 6.5, 7, 20, 17, 20, 18, 6.5])
        g.line(10, 10.5, 10.4, 16.5); g.line(14, 10.5, 13.6, 16.5)
    elif name == "reorder":
        g.line(4, 7, 13, 7); g.line(4, 12, 13, 12); g.line(4, 17, 13, 17)
        g.line(18.5, 5.5, 18.5, 18.5)
        g.poly([15.8, 8.2, 18.5, 5.3, 21.2, 8.2])
        g.poly([15.8, 15.8, 18.5, 18.7, 21.2, 15.8])
    elif name == "rotate":
        g.arc(4.5, 4.5, 19.5, 19.5, -30, 295)
        g.poly([20.8, 3.4, 20.2, 8.6, 15.4, 7.9])
    elif name == "watermark":
        g.bezier([((12, 3.2), (12, 3.2), (5.6, 10.2), (5.6, 14.4)),
                  ((5.6, 14.4), (5.6, 18), (8.4, 20.6), (12, 20.6)),
                  ((12, 20.6), (15.6, 20.6), (18.4, 18), (18.4, 14.4)),
                  ((18.4, 14.4), (18.4, 10.2), (12, 3.2), (12, 3.2))])
        g.arc(8.6, 12.6, 15.4, 19.4, 60, 110)
    elif name == "page-numbers":
        g.line(10, 4, 8.4, 20); g.line(15.6, 4, 14, 20)
        g.line(4.6, 9.2, 19.6, 9.2); g.line(4, 14.8, 19, 14.8)
    elif name == "metadata":
        g.poly([4, 4, 12.5, 4, 20.5, 12, 12.5, 20, 4, 12], close=True)
        g.dot(8.2, 8.2, 1.7)
    elif name in ("protect", "lock"):
        g.arc(7.8, 3.8, 16.2, 12.2, 180, 180)
        g.line(7.8, 8, 7.8, 11); g.line(16.2, 8, 16.2, 11)
        g.rect(5.5, 10.8, 18.5, 20.5, 2)
        g.dot(12, 14.6, 1.7); g.line(12, 15.8, 12, 17.8)
    elif name == "unlock":
        g.arc(7.8, 3.2, 16.2, 11.6, 180, 155)
        g.line(7.8, 7.4, 7.8, 11)
        g.rect(5.5, 10.8, 18.5, 20.5, 2)
        g.dot(12, 14.6, 1.7); g.line(12, 15.8, 12, 17.8)
    elif name == "extract-text":
        g.line(4.5, 5.5, 19.5, 5.5); g.line(4.5, 10, 19.5, 10)
        g.line(4.5, 14.5, 12.5, 14.5)
        g.circle(16.8, 16.8, 3.4); g.line(19.3, 19.3, 21.5, 21.5)
    elif name == "info":
        g.circle(12, 12, 8.8); g.dot(12, 7.6, 1.5); g.line(12, 11, 12, 16.6)
    elif name == "repair":
        g.circle(12, 12, 3.6)
        for k in range(8):
            a = math.radians(k * 45)
            c, s = math.cos(a), math.sin(a)
            g.line(12 + 6.1 * c, 12 + 6.1 * s, 12 + 8.4 * c, 12 + 8.4 * s)
    elif name == "home":
        g.poly([4, 11, 12, 4, 20, 11])
        g.poly([6.2, 9.2, 6.2, 20, 17.8, 20, 17.8, 9.2])
        g.poly([10, 20, 10, 14.5, 14, 14.5, 14, 20])
    elif name == "grid":
        g.rect(4, 4, 10.6, 10.6, 1.8); g.rect(13.4, 4, 20, 10.6, 1.8)
        g.rect(4, 13.4, 10.6, 20, 1.8); g.rect(13.4, 13.4, 20, 20, 1.8)
    elif name == "clock":
        g.circle(12, 12, 8.8)
        g.poly([12, 7.2, 12, 12, 15.6, 14])
    else:
        g.doc(6.5, 3, 17.5, 21)
        g.line(9.5, 12.5, 14.5, 12.5)


# ------------------------------------------------------------------ icon
# Whitish background, red-coral gradient rounded square (soft shadow)
# with a white document glyph, small green shield badge bottom-right.

def _shield_silhouette(draw, cx, cy, r, fill):
    """Filled shield shape centred at (cx, cy), half-width r."""
    pts = []
    for i in range(21):  # right side curving to the bottom point
        t = i / 20
        x = cx + r * (1 - 0.12 * t) * math.cos(t * math.pi / 2) ** 0.7 \
            if t < 1 else cx
        y = cy - r * 0.55 + t * r * 1.75
        pts.append((x, y))
    left = [(2 * cx - x, y) for x, y in reversed(pts[:-1])]
    top = [(cx - r, cy - r * 0.72), (cx, cy - r * 1.18),
           (cx + r, cy - r * 0.72)]
    draw.polygon(top + pts + left, fill=fill)


def make_icon(size=1024, foreground_only=False):
    ss = 2  # supersample, downscale at the end
    n = size * ss
    if foreground_only:
        img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
        half = n * 0.24            # mark (incl. badge) inside the adaptive safe zone
    else:
        img = Image.new("RGBA", (n, n), BG + (255,))
        half = n * 0.30
    cx = cy = n / 2
    box = [cx - half, cy - half, cx + half, cy + half]
    radius = half * 0.52
    soft_shadow(img, box, radius, blur=n * 0.028, dy=n * 0.014,
                alpha=64, color=(190, 30, 25))
    d = paste_rounded(img, box, BRAND1, BRAND2, radius)
    # white document glyph
    inset = half * 0.42
    draw_glyph(d, "logo",
               (cx - half + inset, cy - half + inset,
                cx + half - inset, cy + half - inset),
               (255, 255, 255), 2.1)
    # green shield badge, bottom-right corner of the square
    bx, by = cx + half * 0.94, cy + half * 0.94
    br = half * 0.36
    ring = br * 1.16
    d.ellipse([bx - ring, by - ring, bx + ring, by + ring],
              fill=(255, 255, 255, 255))
    d = paste_circle(img, bx, by, br, GREEN2, GREEN)
    _shield_silhouette(d, bx, by + br * 0.04, br * 0.52, (255, 255, 255))
    draw_glyph(d, "check",
               (bx - br * 0.42, by - br * 0.42, bx + br * 0.42, by + br * 0.42),
               GREEN, 2.6)
    return img.resize((size, size), Image.LANCZOS)


def save_icons():
    master = make_icon(1024)
    os.makedirs(DOCS, exist_ok=True)
    doc_icon = master.resize((512, 512), Image.LANCZOS)
    doc_icon.putalpha(rounded_mask((512, 512), 112))
    doc_icon.save(os.path.join(DOCS, "icon.png"))
    densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for name, px in densities.items():
        folder = os.path.join(RES, f"mipmap-{name}")
        os.makedirs(folder, exist_ok=True)
        sq = master.resize((px, px), Image.LANCZOS)
        sq.putalpha(rounded_mask((px, px), int(px * 0.22)))
        sq.save(os.path.join(folder, "ic_launcher.png"))
        rnd = master.resize((px, px), Image.LANCZOS)
        mask = Image.new("L", (px, px), 0)
        ImageDraw.Draw(mask).ellipse([0, 0, px - 1, px - 1], fill=255)
        rnd.putalpha(mask)
        rnd.save(os.path.join(folder, "ic_launcher_round.png"))
    fg = make_icon(432, foreground_only=True)
    drawable = os.path.join(RES, "drawable-nodpi")
    os.makedirs(drawable, exist_ok=True)
    fg.save(os.path.join(drawable, "ic_launcher_foreground.png"))
    print("icons done")


# -------------------------------------------------------------- previews
# Phone canvas: 360x840dp, rendered at 6x and downscaled to 1080x2520.
# Layout numbers below are the Kotlin dp values x S.

S = 6
W, H = 360 * S, 840 * S
PAD = 20 * S
LW = max(2, int(0.7 * S))     # hairline outline width


def wrap(draw, text, fnt, max_w):
    words, lines, cur = text.split(), [], ""
    for word in words:
        trial = f"{cur} {word}".strip()
        if draw.textlength(trial, font=fnt) <= max_w or not cur:
            cur = trial
        else:
            lines.append(cur)
            cur = word
    if cur:
        lines.append(cur)
    return lines


def tool_tile(base, x, y, size_dp, radius_dp, glyph, c1, c2):
    size = size_dp * S
    d = paste_rounded(base, [x, y, x + size, y + size], c1, c2, radius_dp * S)
    g = int(size * 0.58)
    off = (size - g) // 2
    draw_glyph(d, glyph, (x + off, y + off, x + off + g, y + off + g),
               (255, 255, 255), 1.9)
    return d


def gradient_button(base, box, radius_dp, glyph, label):
    soft_shadow(base, box, radius_dp * S, blur=5 * S, dy=3 * S,
                alpha=70, color=(220, 45, 35))
    d = paste_rounded(base, box, BRAND1, BRAND2, radius_dp * S)
    x0, y0, x1, y1 = box
    fnt = font(16 * S)
    tw = d.textlength(label, font=fnt)
    total = tw + (30 * S if glyph else 0)
    gx = (x0 + x1) / 2 - total / 2
    if glyph:
        gs = 21 * S
        draw_glyph(d, glyph,
                   (gx, (y0 + y1) / 2 - gs / 2, gx + gs, (y0 + y1) / 2 + gs / 2),
                   (255, 255, 255), 2.0)
        gx += 30 * S
    d.text((gx, (y0 + y1) / 2), label, font=fnt, fill=(255, 255, 255),
           anchor="lm")
    return d


def white_button(base, box, radius_dp, glyph, label):
    d = shadow_card(base, box, radius_dp * S)
    x0, y0, x1, y1 = box
    fnt = font(15 * S)
    tw = d.textlength(label, font=fnt)
    gx = (x0 + x1) / 2 - (tw + 27 * S) / 2
    gs = 19 * S
    draw_glyph(d, glyph,
               (gx, (y0 + y1) / 2 - gs / 2, gx + gs, (y0 + y1) / 2 + gs / 2),
               INK, 2.0)
    d.text((gx + 27 * S, (y0 + y1) / 2), label, font=fnt, fill=INK,
           anchor="lm")
    return d


def bottom_nav(img):
    """Floating white pill navigation: Home / Tools / Recent / About."""
    y1 = H - 10 * S
    y0 = y1 - 60 * S
    d = shadow_card(img, [PAD, y0, W - PAD, y1], 30 * S)
    items = [("home", "Home"), ("grid", "Tools"),
             ("clock", "Recent"), ("info", "About")]
    item_w = (W - 2 * PAD) / 4
    for i, (glyph, label) in enumerate(items):
        cx = PAD + item_w * i + item_w / 2
        selected = i == 0
        if selected:
            d.rounded_rectangle(
                [cx - 33 * S, y0 + 8 * S, cx + 33 * S, y1 - 8 * S],
                22 * S, fill=(255, 233, 230))
        color = BRAND1 if selected else MUTED
        gs = 22 * S
        draw_glyph(d, glyph,
                   (cx - gs / 2, y0 + 11 * S, cx + gs / 2, y0 + 11 * S + gs),
                   color, 2.0)
        d.text((cx, y0 + 44 * S), label, font=font(10.5 * S),
               fill=color, anchor="mm")
    return d


def save_preview(img, name):
    img.convert("RGB").resize((1080, 2520), Image.LANCZOS).save(
        os.path.join(DOCS, name))
    print(name, "done")


QUICK_TOOLS = [
    ("Merge PDF", "merge", BRAND1, BRAND2),
    ("PDF to Word", "pdf-to-word", BLUE1, BLUE2),
    ("Protect", "protect", (255, 159, 10), (234, 88, 12)),
    ("Split", "split", (18, 194, 160), (7, 133, 111)),
]

# Matches the Kotlin home "Popular tools" grid order (first four visible).
POPULAR_TOOLS = [
    ("Merge PDF", "Combine files into one", "merge", BRAND1, BRAND2),
    ("PDF to Word", "Layout-aware DOCX", "pdf-to-word", BLUE1, BLUE2),
    ("Word to PDF", "DOCX to clean PDF", "word-to-pdf",
     (255, 77, 109), (201, 24, 74)),
    ("Protect PDF", "AES-256 password lock", "protect",
     (251, 122, 26), (194, 65, 12)),
]


def preview_home():
    img = Image.new("RGBA", (W, H), BG + (255,))
    d = ImageDraw.Draw(img)
    y = 16 * S

    # Top header: gradient logo tile + name + zero-upload pill
    d = tool_tile(img, PAD, y, 42, 13, "logo", BRAND1, BRAND2)
    d.text((PAD + 53 * S, y + 21 * S), "FerroPDF", font=font(18.5 * S),
           fill=INK, anchor="lm")
    pill_text = "0% Ads"
    pw = d.textlength(pill_text, font=font(11 * S)) + 33 * S
    px = W - PAD - pw
    d.rounded_rectangle([px, y + 6 * S, W - PAD, y + 36 * S], 15 * S,
                        fill=SURFACE, outline=STROKE, width=LW)
    d.ellipse([px + 10 * S, y + 17.5 * S, px + 17 * S, y + 24.5 * S],
              fill=GREEN2)
    d.text((px + 22 * S, y + 21 * S), pill_text, font=font(11 * S),
           fill=INK, anchor="lm")
    y += 42 * S + 14 * S

    # Greeting + headline
    d.text((PAD, y), "Good evening", font=font(13 * S, bold=False), fill=MUTED)
    y += 20 * S
    d.text((PAD, y), "Every PDF tool.", font=font(29 * S), fill=INK)
    d.text((PAD, y + 33 * S), "Zero uploads.", font=font(29 * S), fill=BRAND1)
    y += 66 * S + 10 * S

    # Hero gradient card
    hero_h = 146 * S
    soft_shadow(img, [PAD, y, W - PAD, y + hero_h], 28 * S,
                blur=6 * S, dy=4 * S, alpha=80, color=(220, 45, 35))
    d = paste_rounded(img, [PAD, y, W - PAD, y + hero_h],
                      BRAND1, BRAND2, 28 * S)
    # decorative translucent circles, clipped to the hero card
    deco = Image.new("RGBA", (W - 2 * PAD, hero_h), (0, 0, 0, 0))
    dd = ImageDraw.Draw(deco)
    hw = W - 2 * PAD
    dd.ellipse([hw - 92 * S, -70 * S, hw + 38 * S, 60 * S],
               fill=(255, 255, 255, 46))
    dd.ellipse([hw - 52 * S, -34 * S, hw + 30 * S, 48 * S],
               fill=(255, 255, 255, 40))
    dd.ellipse([hw - 128 * S, 62 * S, hw - 52 * S, 138 * S],
               fill=(255, 255, 255, 30))
    deco.putalpha(Image.composite(
        deco.split()[3], Image.new("L", deco.size, 0),
        rounded_mask(deco.size, 28 * S)))
    img.alpha_composite(deco, (PAD, y))
    d = ImageDraw.Draw(img)
    # glass shield circle + title
    gx, gy, gr = PAD + 18 * S, y + 16 * S, 23 * S
    glass = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(glass).ellipse(
        [gx, gy, gx + 2 * gr, gy + 2 * gr], fill=(255, 255, 255, 64),
        outline=(255, 255, 255, 130), width=LW)
    img.alpha_composite(glass)
    d = ImageDraw.Draw(img)
    gs = 26 * S
    draw_glyph(d, "shield",
               (gx + gr - gs / 2, gy + gr - gs / 2,
                gx + gr + gs / 2, gy + gr + gs / 2), (255, 255, 255), 1.9)
    tx = gx + 2 * gr + 14 * S
    d.text((tx, y + 18 * S), "Files stay on", font=font(18.5 * S),
           fill=(255, 255, 255))
    d.text((tx, y + 42 * S), "your own device", font=font(18.5 * S),
           fill=(255, 255, 255))
    d.text((PAD + 18 * S, y + 78 * S),
           "0% Ads • Rust on-device • No account",
           font=font(12 * S, bold=False), fill=(255, 235, 230))
    # translucent chips
    cx = PAD + 18 * S
    for chip in ("0% Ads", "AES-256", "Unlimited"):
        tw = d.textlength(chip, font=font(11 * S)) + 24 * S
        layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        ImageDraw.Draw(layer).rounded_rectangle(
            [cx, y + 102 * S, cx + tw, y + 126 * S], 12 * S,
            fill=(255, 255, 255, 52))
        img.alpha_composite(layer)
        d = ImageDraw.Draw(img)
        d.text((cx + tw / 2, y + 114 * S), chip, font=font(11 * S),
               fill=(255, 255, 255), anchor="mm")
        cx += tw + 8 * S
    y += hero_h

    # Floating search pill, overlapping the hero's bottom edge
    y -= 10 * S
    d = shadow_card(img, [PAD + 6 * S, y, W - PAD - 6 * S, y + 48 * S],
                    24 * S, outline=None)
    draw_glyph(d, "search",
               (PAD + 24 * S, y + 14 * S, PAD + 44 * S, y + 34 * S),
               MUTED, 2.0)
    d.text((PAD + 54 * S, y + 24 * S), "Search 15 tools…",
           font=font(15 * S, bold=False), fill=MUTED, anchor="lm")
    y += 48 * S + 14 * S

    # Quick tools: horizontal row of 4 compact cards
    d.text((PAD, y), "Quick tools", font=font(16.5 * S), fill=INK)
    y += 26 * S
    gap = 10 * S
    qw = (W - 2 * PAD - 3 * gap) / 4
    qh = 74 * S
    for i, (name, glyph, c1, c2) in enumerate(QUICK_TOOLS):
        qx = PAD + i * (qw + gap)
        d = shadow_card(img, [qx, y, qx + qw, y + qh], 18 * S)
        d = tool_tile(img, qx + (qw - 36 * S) / 2, y + 10 * S, 36, 12,
                      glyph, c1, c2)
        fsize = 11 * S
        while d.textlength(name, font=font(fsize)) > qw - 8 * S:
            fsize -= 1
        d.text((qx + qw / 2, y + 59 * S), name, font=font(fsize),
               fill=INK, anchor="mm")
    y += qh + 16 * S

    # Popular tools: 2-column cards
    d.text((PAD, y), "Popular tools", font=font(16.5 * S), fill=INK)
    d.text((W - PAD, y + 2 * S), "See all", font=font(12.5 * S),
           fill=BRAND1, anchor="ra")
    y += 26 * S
    gap = 12 * S
    cw = (W - 2 * PAD - gap) / 2
    ch = 120 * S
    for i, (name, sub, glyph, c1, c2) in enumerate(POPULAR_TOOLS):
        cx = PAD + (i % 2) * (cw + gap)
        cy = y + (i // 2) * (ch + gap)
        d = shadow_card(img, [cx, cy, cx + cw, cy + ch], 20 * S)
        d = tool_tile(img, cx + 14 * S, cy + 12 * S, 42, 14, glyph, c1, c2)
        d.text((cx + 14 * S, cy + 62 * S), name, font=font(15 * S), fill=INK)
        fsize = 12 * S
        while d.textlength(sub, font=font(fsize, bold=False)) > cw - 28 * S:
            fsize -= 1
        d.text((cx + 14 * S, cy + 84 * S), sub,
               font=font(fsize, bold=False), fill=MUTED)
        ry = cy + ch - 15 * S
        d.ellipse([cx + 14 * S, ry - 3 * S, cx + 20 * S, ry + 3 * S],
                  fill=RUST_DOT)
        d.text((cx + 25 * S, ry), "Rust", font=font(10.5 * S), fill=MUTED,
               anchor="lm")

    bottom_nav(img)
    save_preview(img, "ui-preview.png")


def dashed_rounded(draw, box, radius, color):
    width = int(1.6 * S)
    dash, gap = int(6 * S), int(4.5 * S)
    x0, y0, x1, y1 = box
    x = x0 + radius
    while x < x1 - radius:
        draw.line([x, y0, min(x + dash, x1 - radius), y0],
                  fill=color, width=width)
        draw.line([x, y1, min(x + dash, x1 - radius), y1],
                  fill=color, width=width)
        x += dash + gap
    y = y0 + radius
    while y < y1 - radius:
        draw.line([x0, y, x0, min(y + dash, y1 - radius)],
                  fill=color, width=width)
        draw.line([x1, y, x1, min(y + dash, y1 - radius)],
                  fill=color, width=width)
        y += dash + gap
    for cx, cy, a0 in ((x0 + radius, y0 + radius, 180),
                       (x1 - radius, y0 + radius, 270),
                       (x1 - radius, y1 - radius, 0),
                       (x0 + radius, y1 - radius, 90)):
        draw.arc([cx - radius, cy - radius, cx + radius, cy + radius],
                 a0, a0 + 90, fill=color, width=width)


def tool_header(img, pill_text):
    """Back circle button top-left, category pill top-right. Returns y."""
    y = 16 * S
    d = shadow_card(img, [PAD, y, PAD + 42 * S, y + 42 * S], 21 * S)
    draw_glyph(d, "chevron-left",
               (PAD + 10 * S, y + 10 * S, PAD + 32 * S, y + 32 * S), INK, 2.2)
    pw = d.textlength(pill_text, font=font(11 * S)) + 24 * S
    d.rounded_rectangle([W - PAD - pw, y + 7 * S, W - PAD, y + 35 * S],
                        14 * S, fill=SURFACE, outline=STROKE, width=LW)
    d.text((W - PAD - pw / 2, y + 21 * S), pill_text, font=font(11 * S),
           fill=MUTED, anchor="mm")
    return y + 42 * S


def tool_title_block(img, y, circle_dp=92):
    """Centered gradient circle + title + subtitle. Returns next y."""
    r = circle_dp * S / 2
    soft_shadow(img, [W / 2 - r, y, W / 2 + r, y + 2 * r], r,
                blur=6 * S, dy=4 * S, alpha=70, color=(27, 79, 216))
    d = paste_circle(img, W / 2, y + r, r, BLUE1, BLUE2)
    gs = circle_dp * 0.52 * S
    draw_glyph(d, "pdf-to-word",
               (W / 2 - gs / 2, y + r - gs / 2, W / 2 + gs / 2, y + r + gs / 2),
               (255, 255, 255), 1.9)
    y += circle_dp * S + 18 * S
    d.text((W / 2, y), "PDF to Word", font=font(25 * S), fill=INK,
           anchor="ma")
    y += 34 * S
    for line in wrap(d, "Layout-aware DOCX",
                     font(13.5 * S, bold=False), 270 * S):
        d.text((W / 2, y), line, font=font(13.5 * S, bold=False),
               fill=MUTED, anchor="ma")
        y += 19 * S
    return y


def preview_tool():
    img = Image.new("RGBA", (W, H), BG + (255,))
    y = tool_header(img, "Convert • Rust") + 22 * S
    y = tool_title_block(img, y) + 16 * S
    d = ImageDraw.Draw(img)

    # Dashed coral drop zone
    drop_h = 196 * S
    d.rounded_rectangle([PAD, y, W - PAD, y + drop_h], 24 * S,
                        fill=(255, 248, 245))
    dashed_rounded(d, [PAD, y, W - PAD, y + drop_h], 24 * S, (255, 183, 160))
    cx = W / 2
    d.ellipse([cx - 36 * S, y + 24 * S, cx + 36 * S, y + 96 * S],
              fill=(255, 232, 224))
    draw_glyph(d, "upload",
               (cx - 17 * S, y + 43 * S, cx + 17 * S, y + 77 * S), BRAND1, 1.9)
    d.text((cx, y + 110 * S), "Tap to choose a PDF", font=font(16.5 * S),
           fill=INK, anchor="ma")
    d.text((cx, y + 136 * S), "Processed on this phone — never uploaded",
           font=font(12.5 * S, bold=False), fill=MUTED, anchor="ma")
    tag = "PDF file"
    tw = d.textlength(tag, font=font(11 * S)) + 24 * S
    d.rounded_rectangle([cx - tw / 2, y + 162 * S, cx + tw / 2, y + 186 * S],
                        12 * S, fill=(255, 232, 224))
    d.text((cx, y + 174 * S), tag, font=font(11 * S), fill=BRAND1,
           anchor="mm")
    y += drop_h + 14 * S

    # Picked-file chip card
    d = shadow_card(img, [PAD, y, W - PAD, y + 62 * S], 16 * S)
    d.rounded_rectangle([PAD + 12 * S, y + 11 * S, PAD + 52 * S, y + 51 * S],
                        12 * S, fill=(234, 242, 255))
    draw_glyph(d, "file",
               (PAD + 20 * S, y + 19 * S, PAD + 44 * S, y + 43 * S),
               BLUE2, 2.0)
    d.text((PAD + 63 * S, y + 13 * S), "contract.pdf", font=font(14.5 * S),
           fill=INK)
    d.text((PAD + 63 * S, y + 35 * S), "2.4 MB",
           font=font(12 * S, bold=False), fill=MUTED)
    chk_cx, chk_cy, chk_r = W - PAD - 26 * S, y + 31 * S, 11 * S
    d.ellipse([chk_cx - chk_r, chk_cy - chk_r, chk_cx + chk_r, chk_cy + chk_r],
              fill=GREEN2)
    draw_glyph(d, "check",
               (chk_cx - 7 * S, chk_cy - 7 * S, chk_cx + 7 * S, chk_cy + 7 * S),
               (255, 255, 255), 2.6)
    y += 62 * S + 12 * S

    # Info strip
    d.rounded_rectangle([PAD, y, W - PAD, y + 40 * S], 14 * S,
                        fill=(238, 244, 255))
    label = "12 pages • PDF 1.7"
    tw = d.textlength(label, font=font(12.5 * S))
    ix = W / 2 - (tw + 26 * S) / 2
    draw_glyph(d, "info", (ix, y + 11 * S, ix + 18 * S, y + 29 * S), BLUE2, 2.0)
    d.text((ix + 26 * S, y + 20 * S), label, font=font(12.5 * S),
           fill=BLUE2, anchor="lm")
    y += 40 * S + 14 * S

    # Options card with password field
    opt_h = 112 * S
    d = shadow_card(img, [PAD, y, W - PAD, y + opt_h], 20 * S)
    d.text((PAD + 18 * S, y + 16 * S), "Options", font=font(15 * S), fill=INK)
    d.text((PAD + 18 * S, y + 44 * S), "P A S S W O R D", font=font(10 * S),
           fill=MUTED)
    fy = y + 60 * S
    d.rounded_rectangle([PAD + 18 * S, fy, W - PAD - 18 * S, fy + 38 * S],
                        12 * S, fill=SURFACE2, outline=STROKE, width=LW)
    draw_glyph(d, "lock",
               (PAD + 30 * S, fy + 10 * S, PAD + 48 * S, fy + 28 * S),
               MUTED, 2.0)
    d.text((PAD + 56 * S, fy + 19 * S), "Password (if protected)",
           font=font(13.5 * S, bold=False), fill=MUTED, anchor="lm")
    y += opt_h + 18 * S

    # Big gradient action button (no bottom nav on tool screens)
    gradient_button(img, [PAD, y, W - PAD, y + 56 * S], 16,
                    "pdf-to-word", "Convert to Word")

    save_preview(img, "ui-preview-tool.png")


def preview_success():
    img = Image.new("RGBA", (W, H), BG + (255,))
    y = tool_header(img, "Convert • Rust") + 20 * S
    y = tool_title_block(img, y, circle_dp=76) + 18 * S

    # Prominent success card
    card_h = 486 * S
    d = shadow_card(img, [PAD, y, W - PAD, y + card_h], 28 * S)
    cx = W / 2
    r = 52 * S
    cy = y + 38 * S + r
    soft_shadow(img, [cx - r, cy - r, cx + r, cy + r], r,
                blur=6 * S, dy=4 * S, alpha=70, color=(22, 163, 74))
    d = paste_circle(img, cx, cy, r, GREEN2, GREEN)
    gs = 54 * S
    draw_glyph(d, "check",
               (cx - gs / 2, cy - gs / 2, cx + gs / 2, cy + gs / 2),
               (255, 255, 255), 2.4)
    ty = cy + r + 24 * S
    d.text((cx, ty), "Done!", font=font(27 * S), fill=INK, anchor="ma")
    ty += 40 * S
    d.text((cx, ty), "contract-converted.docx", font=font(15.5 * S),
           fill=INK, anchor="ma")
    ty += 26 * S
    d.text((cx, ty), "248 KB • Saved to Downloads",
           font=font(13 * S, bold=False), fill=MUTED, anchor="ma")
    ty += 34 * S
    d.line([PAD + 24 * S, ty, W - PAD - 24 * S, ty], fill=STROKE, width=LW)
    ty += 24 * S
    gradient_button(img, [PAD + 24 * S, ty, W - PAD - 24 * S, ty + 54 * S],
                    16, "share", "Share")
    ty += 54 * S + 12 * S
    bw = (W - 2 * PAD - 48 * S - 12 * S) / 2
    d = white_button(img, [PAD + 24 * S, ty, PAD + 24 * S + bw, ty + 50 * S],
                     14, "file", "Open")
    d = white_button(img, [PAD + 24 * S + bw + 12 * S, ty,
                           W - PAD - 24 * S, ty + 50 * S],
                     14, "download", "Save")
    ty += 50 * S + 30 * S
    # Privacy line
    label = "Processed on this phone — nothing was uploaded"
    fsize = 12 * S
    while d.textlength(label, font=font(fsize, bold=False)) > 252 * S:
        fsize -= 1
    tw = d.textlength(label, font=font(fsize, bold=False))
    ix = cx - (tw + 26 * S) / 2
    draw_glyph(d, "shield", (ix, ty, ix + 18 * S, ty + 18 * S), GREEN, 2.0)
    d.text((ix + 26 * S, ty + 9 * S), label,
           font=font(fsize, bold=False), fill=MUTED, anchor="lm")

    save_preview(img, "ui-preview-success.png")


if __name__ == "__main__":
    save_icons()
    preview_home()
    preview_tool()
    preview_success()
