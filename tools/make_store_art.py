# -*- coding: utf-8 -*-
"""Builds the Google Play art in store/: icon-512.png, feature-1024x500.png and screenshots/.

Run:  python tools/make_store_art.py
Sources are emulator captures (1080x2220) in store/raw. Screenshots drop the status bar, the
(test) ad banner and the navigation bar, and get an English caption on a sky header. The icon is
the launcher icon (res/drawable/ic_launcher_*.xml) re-drawn here at high resolution.
"""
import math
import os
import re
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
STORE = os.path.join(HERE, '..', 'store')
RAW = os.path.join(STORE, 'raw')
BOLD = 'C:/Windows/Fonts/seguibl.ttf'
SANS_B = 'C:/Windows/Fonts/segoeuib.ttf'

SKY_TOP = (58, 160, 232)
SKY_BOT = (22, 92, 70)
CREAM = (255, 250, 228)
GOLD = (255, 214, 92)

CAPTIONS = [
    ('flare', 'Every blast terraforms', 'Turn dry land into forests'),
    ('bomb', 'Water the land', 'Blue blasts create rivers'),
    ('combo', 'Big combos, big power', 'Turbines, Nature Bombs, Solar Flares'),
    ('magma', 'Cool the magma', 'Turn lava into stone, then break it'),
    ('win', 'Heal the planet', '60 levels with 3 stars each'),
    ('help', 'Easy to learn', 'Tap groups of 2 or more blocks'),
    ('menu', 'Eco-Blast: Terraforming', 'A relaxing, colorful puzzle'),
]


def vgrad(w, h, top, bot):
    img = Image.new('RGB', (w, h))
    d = ImageDraw.Draw(img)
    for y in range(h):
        t = y / max(1, h - 1)
        d.line([(0, y), (w, y)], fill=tuple(int(top[i] + (bot[i] - top[i]) * t) for i in range(3)))
    return img


def raw(name):
    return Image.open(os.path.join(RAW, name + '.png')).convert('RGB')


def rounded(img, r):
    m = Image.new('L', img.size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, img.size[0] - 1, img.size[1] - 1], r, fill=255)
    out = img.convert('RGBA')
    out.putalpha(m)
    return out


def paste_shadow(base, img, xy, r=40, blur=18):
    sh = Image.new('RGBA', (img.size[0] + blur * 4, img.size[1] + blur * 4), (0, 0, 0, 0))
    ImageDraw.Draw(sh).rounded_rectangle([blur * 2, blur * 2 + 10, blur * 2 + img.size[0], blur * 2 + img.size[1] + 10], r, fill=(0, 0, 0, 120))
    sh = sh.filter(ImageFilter.GaussianBlur(blur))
    base.paste(sh, (xy[0] - blur * 2, xy[1] - blur * 2), sh)
    base.paste(img, xy, img)


def outlined(d, xy, text, font, fill, outline=(20, 60, 40), w=5):
    d.text(xy, text, font=font, fill=fill, anchor='mm', stroke_width=w, stroke_fill=outline)


def screenshots():
    out = os.path.join(STORE, 'screenshots')
    os.makedirs(out, exist_ok=True)
    W, H = 1080, 1920
    for i, (name, title, sub) in enumerate(CAPTIONS, 1):
        body = raw(name).crop((0, 72, 1080, 1918))  # no status bar, no banner, no nav bar
        canvas = vgrad(W, H, SKY_TOP, SKY_BOT)
        d = ImageDraw.Draw(canvas)
        outlined(d, (W / 2, 112), title, ImageFont.truetype(BOLD, 66), CREAM)
        d.text((W / 2, 196), sub, font=ImageFont.truetype(SANS_B, 40), fill=GOLD, anchor='mm')
        scale = (H - 290) / body.size[1]
        shot = body.resize((int(body.size[0] * scale), int(body.size[1] * scale)), Image.LANCZOS)
        paste_shadow(canvas, rounded(shot, 36), ((W - shot.size[0]) // 2, 262))
        canvas.save(os.path.join(out, '%d_%s.png' % (i, name)))


# ---------------------------------------------------------------- vector icon renderer
def _hex(c):
    c = c.lstrip('#')
    a = int(c[0:2], 16)
    return (int(c[2:4], 16), int(c[4:6], 16), int(c[6:8], 16), a)


def _subpaths(data):
    """Parses the small path subset used by the launcher icon into polygons (lists of points)."""
    toks = re.findall(r'[MmCcLlHhVvZzAa]|-?\d*\.?\d+', data)
    i, cmd, x, y, sx, sy = 0, None, 0.0, 0.0, 0.0, 0.0
    polys, cur = [], []

    def num():
        nonlocal i
        v = float(toks[i]); i += 1
        return v
    while i < len(toks):
        if re.match(r'[A-Za-z]', toks[i]):
            cmd = toks[i]; i += 1
            if cmd in 'Zz':
                if cur: polys.append(cur)
                cur = []; x, y = sx, sy
                continue
        if cmd in 'Mm':
            nx, ny = num(), num()
            if cmd == 'm': nx, ny = x + nx, y + ny
            if cur: polys.append(cur)
            x, y, sx, sy = nx, ny, nx, ny
            cur = [(x, y)]
            cmd = 'L' if cmd == 'M' else 'l'
        elif cmd in 'Ll':
            nx, ny = num(), num()
            if cmd == 'l': nx, ny = x + nx, y + ny
            x, y = nx, ny; cur.append((x, y))
        elif cmd in 'Hh':
            v = num(); x = x + v if cmd == 'h' else v; cur.append((x, y))
        elif cmd in 'Vv':
            v = num(); y = y + v if cmd == 'v' else v; cur.append((x, y))
        elif cmd in 'Cc':
            p = [num() for _ in range(6)]
            if cmd == 'c': p = [p[0] + x, p[1] + y, p[2] + x, p[3] + y, p[4] + x, p[5] + y]
            for k in range(1, 25):
                t = k / 24; u = 1 - t
                cur.append((u**3 * x + 3 * u * u * t * p[0] + 3 * u * t * t * p[2] + t**3 * p[4],
                            u**3 * y + 3 * u * u * t * p[1] + 3 * u * t * t * p[3] + t**3 * p[5]))
            x, y = p[4], p[5]
        elif cmd in 'Aa':  # only full circles "a r,r 0,1 0,2r 0" pairs are used
            rx, ry, _, _, _, dx, dy = [num() for _ in range(7)]
            cx, cy = x + dx / 2, y + dy / 2
            a0 = math.atan2(y - cy, x - cx)
            for k in range(1, 49):
                a = a0 + math.pi * k / 48
                cur.append((cx + rx * math.cos(a), cy + rx * math.sin(a)))
            x, y = x + dx, y + dy
    if cur: polys.append(cur)
    return polys


class Icon:
    def __init__(self, size, view=108.0, zoom=1.0):
        self.S = size; self.k = size / view * zoom; self.off = (view - view / zoom) / 2
        self.img = Image.new('RGBA', (size, size), (0, 0, 0, 0))

    def pt(self, p):
        return ((p[0] - self.off) * self.k, (p[1] - self.off) * self.k)

    def mask(self, data):
        m = Image.new('L', (self.S, self.S), 0)
        d = ImageDraw.Draw(m)
        polys = _subpaths(data)
        for poly in polys:
            if len(poly) > 2: d.polygon([self.pt(p) for p in poly], fill=255)
        return m

    def fill(self, data, paint, clip=None):
        m = self.mask(data)
        if clip is not None:
            from PIL import ImageChops
            m = ImageChops.multiply(m, clip)
        layer = paint if isinstance(paint, Image.Image) else Image.new('RGBA', (self.S, self.S), paint)
        a = layer.getchannel('A')
        from PIL import ImageChops
        layer = layer.copy(); layer.putalpha(ImageChops.multiply(a, m))
        self.img = Image.alpha_composite(self.img, layer)

    def stroke(self, data, color, width, closed=True):
        layer = Image.new('RGBA', (self.S, self.S), (0, 0, 0, 0))
        d = ImageDraw.Draw(layer)
        for poly in _subpaths(data):
            pts = [self.pt(p) for p in poly] + ([self.pt(poly[0])] if closed else [])
            d.line(pts, fill=color, width=max(1, int(width * self.k)), joint='curve')
            r = width * self.k / 2
            for p in (pts[0], pts[-1]):
                d.ellipse([p[0] - r, p[1] - r, p[0] + r, p[1] + r], fill=color)
        self.img = Image.alpha_composite(self.img, layer)

    def radial(self, cx, cy, r, stops):
        out = Image.new('RGBA', (self.S, self.S))
        px = out.load()
        ccx, ccy = self.pt((cx, cy)); rr = r * self.k
        for yy in range(self.S):
            for xx in range(0, self.S):
                t = min(1.0, math.hypot(xx - ccx, yy - ccy) / rr)
                px[xx, yy] = _lerp_stops(stops, t)
        return out

    def linear(self, x0, y0, x1, y1, stops):
        out = Image.new('RGBA', (self.S, self.S))
        px = out.load()
        a = self.pt((x0, y0)); b = self.pt((x1, y1))
        dx, dy = b[0] - a[0], b[1] - a[1]; L2 = dx * dx + dy * dy
        for yy in range(self.S):
            for xx in range(self.S):
                t = max(0.0, min(1.0, ((xx - a[0]) * dx + (yy - a[1]) * dy) / L2))
                px[xx, yy] = _lerp_stops(stops, t)
        return out


def _lerp_stops(stops, t):
    if len(stops) == 3:
        stops = [(0, stops[0]), (0.5, stops[1]), (1, stops[2])]
    else:
        stops = [(0, stops[0]), (1, stops[1])]
    for (t0, c0), (t1, c1) in zip(stops, stops[1:]):
        if t <= t1:
            u = (t - t0) / (t1 - t0) if t1 > t0 else 0
            return tuple(int(c0[i] + (c1[i] - c0[i]) * u) for i in range(4))
    return stops[-1][1]


def icon():
    S = 1024  # drawn at 2x, then downsampled
    ic = Icon(S)
    # background
    ic.fill('M0,0h108v108h-108z', ic.radial(54, 40, 80, [_hex('#FF9BF27A'), _hex('#FF2FB36A'), _hex('#FF0E5E46')]))
    ic.fill('M54,54L46,0h16z M54,54L108,46v16z M54,54L62,108h-16z M54,54L0,62v-16z M54,54L88,4l12,10z '
            'M54,54L104,88l-10,12z M54,54L20,104l-12,-10z M54,54L4,20l10,-12z', _hex('#22FFFFFF'))
    # foreground, zoomed so the globe fills the store icon like the launcher's safe zone does
    fg = Icon(S, zoom=1.28)
    globe = 'M28,54a26,26 0,1 0,52 0a26,26 0,1 0,-52 0z'
    fg.fill('M20,54a34,34 0,1 0,68 0a34,34 0,1 0,-68 0z', fg.radial(54, 54, 34, [_hex('#66FFFFFF'), _hex('#00FFFFFF')]))
    fg.fill(globe, fg.radial(46, 44, 34, [_hex('#FF8FEAFF'), _hex('#FF35A9EC'), _hex('#FF1658B8')]))
    clip = fg.mask(globe)
    for d in ('M34,44C40,36 52,38 54,46C56,54 46,56 44,62C42,68 34,66 31,58C29,52 30,48 34,44z',
              'M58,34C66,30 76,36 78,44C80,50 72,52 66,50C60,48 56,40 58,34z',
              'M56,62C62,58 72,60 74,68C76,76 66,82 60,78C54,74 52,66 56,62z'):
        fg.fill(d, _hex('#FF5CCB4E'), clip)
    fg.fill('M36,58C38,54 44,55 44,60C44,64 38,65 36,58z M64,40C67,38 72,40 71,44C70,47 65,45 64,40z', _hex('#FF2F9A3E'), clip)
    fg.fill('M36,44C38,34 48,29 56,30C50,33 42,38 40,48C39,51 35,49 36,44z', _hex('#59FFFFFF'))
    fg.stroke(globe, _hex('#CCFFFFFF'), 1.6)
    fg.fill('M60,82C62,68 72,60 86,58C86,72 78,82 60,82z', fg.linear(86, 58, 60, 82, [_hex('#FFB6F56A'), _hex('#FF2E9E3F')]))
    fg.stroke('M62,80C68,72 74,66 84,60', _hex('#FF1E6B2E'), 1.4, closed=False)
    fg.fill('M31,25L33,31L39,33L33,35L31,41L29,35L23,33L29,31z', _hex('#FFFFE36B'))
    fg.fill('M80,26L81.3,30L85,31.3L81.3,32.6L80,36.6L78.7,32.6L75,31.3L78.7,30z', _hex('#FFFFFFFF'))
    out = Image.alpha_composite(ic.img, fg.img).convert('RGB').resize((512, 512), Image.LANCZOS)
    out.save(os.path.join(STORE, 'icon-512.png'))
    return out


def feature(icon_img):
    W, H = 1024, 500
    img = vgrad(W, H, SKY_TOP, (40, 150, 90))
    d = ImageDraw.Draw(img)
    cx, cy = 250, 250
    for k in range(16):  # sunburst
        a = k * math.pi / 8
        d.polygon([(cx, cy), (cx + 900 * math.cos(a - 0.09), cy + 900 * math.sin(a - 0.09)),
                   (cx + 900 * math.cos(a + 0.09), cy + 900 * math.sin(a + 0.09))], fill=(110, 190, 240))
    d.ellipse([-120, 380, 700, 760], fill=(92, 170, 70))
    d.ellipse([380, 400, 1200, 800], fill=(70, 150, 60))
    ic = rounded(icon_img.resize((300, 300), Image.LANCZOS), 66)
    paste_shadow(img, ic, (100, 100), r=66)
    d = ImageDraw.Draw(img)
    outlined(d, (700, 170), 'ECO-BLAST', ImageFont.truetype(BOLD, 92), (140, 230, 90), (15, 70, 30), 7)
    outlined(d, (700, 255), 'TERRAFORMING', ImageFont.truetype(BOLD, 46), CREAM, (15, 70, 30), 5)
    d.text((700, 330), 'Blast blocks. Heal the planet.', font=ImageFont.truetype(SANS_B, 32), fill=(255, 255, 255), anchor='mm',
           stroke_width=3, stroke_fill=(20, 70, 50))
    img.save(os.path.join(STORE, 'feature-1024x500.png'))


if __name__ == '__main__':
    screenshots()
    feature(icon())
    print('store art written to', os.path.abspath(STORE))
