"""Generate hotel building art from the sushi pack + hand-drawn furniture.

Shell coordinates (pack floor strips, 1056x341):
  roof 0..96, beam 96..124, interior 125..301 (wall top 126, floor line 285),
  base planks 300..341. One game cell = CELL shell px wide.
Room images are interior-only: CELL*w x 176, floor line at y=160.

usage: python -I building_art.py <sushi Png dir> <out dir>
"""
import sys, os
from PIL import Image, ImageDraw
src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
F = lambda n: Image.open(os.path.join(src, 'Floors', n)).convert('RGBA')
CELL, IH, FY = 301, 176, 160          # cell width, interior height, floor y
lv1, lv10 = F('Floor_Lv1.png'), F('Floor_Lv10.png')
def save(im, name): im.save(os.path.join(out, name + '.png'), optimize=True)

# ---------------- shell pieces ----------------
clean_col = lv1.crop((600, 0, 601, 341))
save(lv1.crop((610, 0, 694, 97)), 'bld_roof_tile')                       # 3 roof stripes
save(clean_col.crop((0, 97, 1, 300)).resize((8, 203)), 'bld_body_tile')  # beam+wall+floor
save(lv1.crop((610, 300, 686, 341)), 'bld_base_tile')                    # 2 base planks
cap = lv1.crop((870, 0, 1056, 341))
save(cap, 'bld_cap_right')
save(cap.transpose(Image.FLIP_LEFT_RIGHT), 'bld_cap_left')
save(lv1.crop((136, 0, 334, 341)), 'bld_shaft')
save(lv1.crop((333, 36, 605, 104)), 'bld_roof_sign')

# ---------------- room drawing kit ----------------
S = 4
OUT = (52, 26, 12, 255); LW = int(2.6 * S)
WOOD, WOOD_L, WOOD_D = (150, 92, 56, 255), (178, 118, 74, 255), (112, 66, 40, 255)
SHEET, SHEET_S = (248, 242, 230, 255), (222, 210, 192, 255)
SKIN, HAIR = (240, 196, 160, 255), (92, 58, 40, 255)
wall_strip = clean_col.crop((0, 125, 1, 301))
lamp = lv1.crop((338, 125, 362, 186))


class Room:
    def __init__(self, cells):
        self.w = CELL * cells
        self.bg = wall_strip.resize((self.w, IH))
        self.lay = Image.new('RGBA', (self.w * S, IH * S), (0, 0, 0, 0))
        self.d = ImageDraw.Draw(self.lay)

    # primitives (coords in room px)
    def P(self, *v): return [int(c * S) for c in v]

    def rr(self, box, fill, r=3, w=None):
        x0, y0, x1, y1 = box
        box = (min(x0, x1), min(y0, y1), max(x0, x1), max(y0, y1))
        self.d.rounded_rectangle(self.P(*box), radius=r * S, fill=fill, outline=OUT,
                                 width=LW if w is None else int(w * S))

    def el(self, box, fill, w=None):
        self.d.ellipse(self.P(*box), fill=fill, outline=OUT, width=LW if w is None else int(w * S))

    def poly(self, pts, fill, w=None):
        self.d.polygon([tuple(int(c * S) for c in p) for p in pts], fill=fill, outline=OUT,
                       width=LW if w is None else int(w * S))

    def line(self, pts, fill=OUT, w=2):
        self.d.line([tuple(int(c * S) for c in p) for p in pts], fill=fill, width=int(w * S))

    def glow(self, cx, cy, r, col=(255, 226, 140)):
        g = Image.new('RGBA', self.lay.size, (0, 0, 0, 0))
        gd = ImageDraw.Draw(g)
        for i in range(12, 0, -1):
            rad = r * i / 12
            gd.ellipse(self.P(cx - rad, cy - rad, cx + rad, cy + rad), fill=col + (int(16 + 4 * (12 - i)),))
        self.lay = Image.alpha_composite(g, self.lay)
        self.d = ImageDraw.Draw(self.lay)

    def lamps(self, *xs):
        for x in xs:
            self.bg.alpha_composite(lamp, (int(x - 12), 0))

    def finish(self, name):
        im = self.bg.copy()
        im.alpha_composite(self.lay.resize((self.w, IH), Image.LANCZOS))
        save(im, name)

    # ---- furniture ----
    def nightstand(self, x, lit=False):
        if lit:
            self.glow(x + 14, FY - 52, 34)
        self.rr((x, FY - 30, x + 28, FY), WOOD)
        self.rr((x + 4, FY - 24, x + 24, FY - 14), WOOD_L, 2, 1.6)
        self.el((x + 12, FY - 21, x + 16, FY - 17), (240, 200, 90, 255), 1.2)
        self.rr((x + 8, FY - 35, x + 20, FY - 30), (90, 70, 60, 255), 1, 1.6)
        self.line([(x + 14, FY - 35), (x + 14, FY - 44)])
        shade = (255, 236, 150, 255) if lit else (236, 200, 120, 255)
        self.poly([(x + 6, FY - 44), (x + 22, FY - 44), (x + 19, FY - 58), (x + 9, FY - 58)], shade)

    def picture(self, x0, y0, x1, y1):
        self.rr((x0, y0, x1, y1), WOOD_D, 2)
        ix0, iy0, ix1, iy1 = x0 + 5, y0 + 5, x1 - 5, y1 - 5
        iw, ih = ix1 - ix0, iy1 - iy0
        art = Image.new('RGBA', (int(iw * S), int(ih * S)), (140, 205, 235, 255))
        a = ImageDraw.Draw(art)
        q = lambda *v: [int(c * S) for c in v]
        a.ellipse(q(-0.2 * iw, 0.55 * ih, 0.6 * iw, 1.5 * ih), fill=(90, 180, 110, 255))
        a.ellipse(q(0.3 * iw, 0.45 * ih, 1.3 * iw, 1.6 * ih), fill=(60, 150, 95, 255))
        a.ellipse(q(iw - 12, 3, iw - 4, 11), fill=(255, 220, 90, 255), outline=OUT, width=int(1.2 * S))
        self.lay.paste(art, (int(ix0 * S), int(iy0 * S)))
        self.d.rectangle(self.P(ix0, iy0, ix1, iy1), outline=OUT, width=int(1.6 * S))

    def bed(self, head_x, length, blanket, blanket_d, facing=1, height=1.0, state='clean'):
        f = facing
        hx0, hx1 = (head_x, head_x + 12) if f == 1 else (head_x - 12, head_x)
        foot = head_x + f * length
        top = FY - 58 * height
        lo, hi = sorted((head_x, foot))
        for lx in (lo + 6, hi - 10):
            self.rr((lx, FY - 8, lx + 5, FY), WOOD_D, 1, 1.6)
        self.rr((lo, FY - 26, hi, FY - 8), WOOD)
        self.rr((lo + 4, FY - 40, hi - 2, FY - 24), SHEET, 5)
        self.rr((hx0, top, hx1, FY - 4), WOOD, 5)
        self.rr((hx0 + 3, top + 6, hx1 - 3, FY - 30), WOOD_L, 3, 1.4)
        fx0, fx1 = (foot - 9, foot + 1) if f == 1 else (foot - 1, foot + 9)
        px = head_x + f * 14
        p0, p1 = sorted((px, px + f * 34))

        if state == 'dirty':
            # pillow knocked askew, blanket dragged half onto the floor
            self.poly([(p0 + 2, FY - 44), (p1 + 2, FY - 54), (p1 + 6, FY - 40), (p0 + 6, FY - 34)], SHEET)
            hang = foot + f * 4
            b_start = head_x + f * 30
            self.poly([(b_start, FY - 40), (foot - f * 30, FY - 46), (hang, FY - 30),
                       (hang + f * 10, FY + 1), (foot - f * 40, FY + 1), (foot - f * 46, FY - 22),
                       (b_start + f * 6, FY - 26)], blanket)
            self.line([(foot - f * 20, FY - 36), (foot - f * 8, FY - 8)], blanket_d, 1.6)
            self.line([(b_start + f * 30, FY - 38), (b_start + f * 50, FY - 28)], blanket_d, 1.6)
            self.rr((fx0, FY - 40, fx1, FY - 4), WOOD, 4)
            return

        self.rr((p0, FY - 52, p1, FY - 36), SHEET, 7)
        self.line([(p0 + 6, FY - 41), (p1 - 6, FY - 41)], SHEET_S, 2)

        if state == 'occupied':
            hx = px + f * 16
            self.el((hx - 9, FY - 60, hx + 9, FY - 42), SKIN, 2)
            self.d.chord(self.P(hx - 10, FY - 62, hx + 10, FY - 44), 180, 360,
                         fill=HAIR, outline=OUT, width=int(2 * S))
            self.line([(hx - f * 5, FY - 50), (hx - f * 1, FY - 50)], OUT, 1.4)   # closed eye
            b0, b1 = sorted((head_x + f * 26, foot - f * 6))
            self.poly([(b0, FY - 18), (b0, FY - 40), (b0 + (b1 - b0) * .25, FY - 50),
                       (b0 + (b1 - b0) * .7, FY - 46), (b1, FY - 44), (b1, FY - 18)], blanket)
            self.d.rectangle(self.P(b0 + 2, FY - 26, b1 - 2, FY - 20), fill=blanket_d)
            fe0, fe1 = (b0, b0 + 10) if f == 1 else (b1 - 10, b1)
            self.rr((fe0, FY - 46, fe1, FY - 18), SHEET, 4)
            self.rr((fx0, FY - 40, fx1, FY - 4), WOOD, 4)
            self.zzz(hx + f * 6, FY - 66)
            return

        b0, b1 = sorted((head_x + f * 52, foot - f * 6))
        self.rr((b0, FY - 44, b1, FY - 18), blanket, 6)
        self.d.rectangle(self.P(b0 + 2, FY - 26, b1 - 2, FY - 20), fill=blanket_d)
        fe0, fe1 = (b0, b0 + 10) if f == 1 else (b1 - 10, b1)
        self.rr((fe0, FY - 46, fe1, FY - 18), SHEET, 4)
        for i in range(1, 4):
            sx = b0 + (b1 - b0) * i / 4
            self.line([(sx, FY - 40), (sx, FY - 30)], blanket_d, 1.4)
        self.rr((fx0, FY - 40, fx1, FY - 4), WOOD, 4)

    def zzz(self, x, y):
        for i, s in enumerate((5, 7, 9)):
            xx, yy = x + i * 9, y - i * 11
            self.line([(xx, yy - s), (xx + s, yy - s), (xx, yy), (xx + s, yy)], (255, 255, 255, 255), 1.8)

    def clothes(self, x):
        self.poly([(x, FY), (x + 6, FY - 9), (x + 22, FY - 11), (x + 30, FY - 4), (x + 30, FY)], (90, 120, 200, 255), 1.8)
        self.poly([(x + 20, FY), (x + 28, FY - 6), (x + 44, FY - 5), (x + 48, FY)], (230, 210, 80, 255), 1.8)
        self.el((x - 26, FY - 7, x - 10, FY + 1), (240, 240, 240, 255), 1.8)   # towel ball

    def rug(self, x0, x1, col, col_d):
        self.el((x0, FY + 3, x1, FY + 13), col)
        self.el((x0 + 10, FY + 5.5, x1 - 10, FY + 10.5), col_d, 1.2)

    def wardrobe(self, x0, x1, top):
        self.rr((x0, top, x1, FY), WOOD)
        self.rr((x0 - 3, top - 6, x1 + 3, top + 2), WOOD_D, 2)
        mid = (x0 + x1) / 2
        self.rr((x0 + 4, top + 8, mid - 1, FY - 6), WOOD_L, 2, 1.6)
        self.rr((mid + 1, top + 8, x1 - 4, FY - 6), WOOD_L, 2, 1.6)
        for kx in (mid - 5, mid + 3):
            self.el((kx, top + 40, kx + 3, top + 46), (240, 200, 90, 255), 1.0)

    def plant(self, x, big=False):
        k = 1.3 if big else 1.0
        self.poly([(x, FY - 18 * k), (x + 18 * k, FY - 18 * k), (x + 15 * k, FY), (x + 3 * k, FY)], (196, 98, 62, 255))
        c = x + 9 * k
        for (tx, ty, bx) in [(-15, -40, -5), (15, -42, 5), (0, -52, 2), (-9, -48, -2), (11, -36, 3)]:
            self.poly([(c, FY - 18 * k), (c + tx * k, FY + ty * k), (c + bx * k, FY - 20 * k)], (70, 160, 90, 255), 1.8)

    def sofa(self, x0, x1, col, col_d):
        self.rr((x0, FY - 46, x1, FY - 20), col, 8)                    # back
        self.rr((x0 - 4, FY - 30, x0 + 14, FY - 6), col_d, 6)          # arms
        self.rr((x1 - 14, FY - 30, x1 + 4, FY - 6), col_d, 6)
        self.rr((x0 + 10, FY - 24, x1 - 10, FY - 8), col, 5)           # seat
        if x1 - x0 > 80:
            self.line([((x0 + x1) / 2, FY - 23), ((x0 + x1) / 2, FY - 9)], col_d, 1.6)
        for lx in (x0 + 4, x1 - 8):
            self.rr((lx, FY - 7, lx + 5, FY), WOOD_D, 1, 1.4)

    def coffee_table(self, x0, x1):
        self.rr((x0, FY - 20, x1, FY - 15), WOOD_D, 2)
        for lx in (x0 + 4, x1 - 8):
            self.rr((lx, FY - 15, lx + 4, FY), WOOD_D, 1, 1.4)
        self.rr((x0 + 10, FY - 27, x0 + 22, FY - 20), (240, 240, 240, 255), 2, 1.4)   # cup

    def tv(self, x0, x1):
        self.rr((x0, FY - 28, x1, FY), WOOD)
        self.rr((x0 + 6, FY - 22, (x0 + x1) / 2 - 2, FY - 6), WOOD_L, 2, 1.4)
        self.rr(((x0 + x1) / 2 + 2, FY - 22, x1 - 6, FY - 6), WOOD_L, 2, 1.4)
        tx0, tx1 = x0 + 14, x1 - 14
        self.rr(((tx0 + tx1) / 2 - 4, FY - 36, (tx0 + tx1) / 2 + 4, FY - 28), (60, 60, 60, 255), 1, 1.4)
        self.rr((tx0, FY - 92, tx1, FY - 36), (50, 50, 56, 255), 4)
        self.rr((tx0 + 5, FY - 87, tx1 - 5, FY - 41), (70, 120, 170, 255), 2, 1.2)
        self.line([(tx0 + 12, FY - 80), (tx0 + 30, FY - 80)], (150, 200, 235, 255), 2)

    def clock(self, cx, cy):
        self.el((cx - 13, cy - 13, cx + 13, cy + 13), (250, 245, 230, 255))
        self.line([(cx, cy), (cx, cy - 8)], OUT, 1.6)
        self.line([(cx, cy), (cx + 6, cy + 2)], OUT, 1.6)

    def window(self, x0, x1, y0=40, y1=110):
        self.rr((x0, y0, x1, y1), WOOD_D, 2)
        self.rr((x0 + 5, y0 + 5, x1 - 5, y1 - 5), (120, 200, 240, 255), 1, 1.6)
        mx = (x0 + x1) / 2
        self.line([(mx, y0 + 5), (mx, y1 - 5)], WOOD_D, 3)
        self.line([(x0 + 12, y0 + 14), (x0 + 22, y0 + 26)], (220, 245, 255, 255), 2)
        red = (196, 72, 60, 255)
        self.poly([(x0 - 6, y0 - 4), (x0 + 12, y0 - 4), (x0 + 6, y1 + 6), (x0 - 8, y1 + 6)], red, 1.8)
        self.poly([(x1 - 12, y0 - 4), (x1 + 6, y0 - 4), (x1 + 8, y1 + 6), (x1 - 6, y1 + 6)], red, 1.8)
        self.rr((x0 - 10, y0 - 8, x1 + 10, y0 - 3), WOOD_D, 2, 1.6)


RED = ((206, 72, 58, 255), (168, 50, 42, 255))
TEAL = ((60, 150, 160, 255), (40, 112, 124, 255))
PURPLE = ((132, 92, 170, 255), (100, 66, 136, 255))


def bedroom1(state):
    r = Room(1)
    r.lamps(230)
    r.picture(70, 46, 128, 84)
    r.nightstand(14, lit=state == 'occupied')
    r.bed(50, 150, *TEAL, state=state)
    r.plant(236)
    r.rug(60, 210, (70, 130, 170, 255), (120, 175, 205, 255))
    if state == 'dirty':
        r.clothes(240)
    r.finish('room_bedroom1_' + state)


def bedroom2(state):
    r = Room(2)
    r.lamps(250, 540)
    r.picture(100, 42, 180, 88)
    r.window(390, 480)
    r.nightstand(16, lit=state == 'occupied')
    r.bed(54, 196, *RED, state=state)
    r.wardrobe(290, 348, 64)
    r.sofa(405, 465, (220, 150, 80, 255), (190, 120, 60, 255))
    r.plant(540)
    r.rug(70, 270, (196, 92, 60, 255), (226, 142, 80, 255))
    if state == 'dirty':
        r.clothes(500)
    r.finish('room_bedroom2_' + state)


def bedroom3(state):
    r = Room(3)
    r.lamps(270, 620, 790)
    r.picture(96, 38, 196, 92)
    r.window(420, 520)
    r.clock(662, 50)
    r.nightstand(16, lit=state == 'occupied')
    r.bed(54, 214, *PURPLE, state=state)
    r.nightstand(276, lit=state == 'occupied')
    r.wardrobe(330, 392, 60)
    r.sofa(430, 580, (90, 140, 200, 255), (64, 108, 166, 255))
    r.coffee_table(470, 540)
    r.plant(610, big=True)
    r.tv(690, 860)
    r.rug(60, 290, (132, 92, 170, 255), (180, 140, 210, 255))
    r.rug(420, 600, (90, 140, 200, 255), (150, 190, 230, 255))
    if state == 'dirty':
        r.clothes(330)
        r.clothes(660)
    r.finish('room_bedroom3_' + state)


def lobby():
    r = Room(2)
    r.lamps(280, 540)
    # glass entrance door on the far left (guests walk in from that side)
    r.rr((10, 30, 74, FY), (120, 130, 140, 255), 2)
    for x0 in (15, 43):
        r.rr((x0, 36, x0 + 26, FY - 2), (150, 210, 235, 255), 1, 1.6)
        r.line([(x0 + 6, 46), (x0 + 14, 60)], (220, 245, 255, 255), 2)
    r.rr((36, 90, 40, 110), (230, 200, 100, 255), 1, 1.2)
    r.rr((48, 90, 52, 110), (230, 200, 100, 255), 1, 1.2)
    r.clock(150, 52)
    r.sofa(96, 214, (196, 72, 60, 255), (160, 50, 42, 255))
    r.plant(226, big=True)
    # key board behind reception
    r.rr((370, 36, 500, 92), WOOD_D, 3)
    for i in range(6):
        for j in range(2):
            kx, ky = 382 + i * 20, 46 + j * 22
            r.el((kx, ky, kx + 4, ky + 4), (60, 40, 30, 255), 1.0)
            r.rr((kx, ky + 4, kx + 4, ky + 14), (240, 200, 90, 255), 1, 1.0)
    # reception desk
    r.rr((330, FY - 52, 560, FY - 44), WOOD_D, 3)
    r.rr((336, FY - 46, 554, FY), WOOD)
    for x0 in (344, 416, 488):
        r.rr((x0, FY - 38, x0 + 60, FY - 8), WOOD_L, 2, 1.6)
    r.el((370, FY - 62, 386, FY - 50), (240, 200, 90, 255), 1.8)                     # bell
    r.rr((376, FY - 66, 380, FY - 62), (240, 200, 90, 255), 1, 1.2)
    r.rr((470, FY - 64, 510, FY - 52), (250, 250, 245, 255), 1, 1.6)                   # guest book
    r.line([(490, FY - 63), (490, FY - 53)], SHEET_S, 1.2)
    r.plant(570)
    r.rug(250, 600, (196, 72, 60, 255), (230, 170, 90, 255))
    r.finish('room_lobby')


def restaurant():
    im = lv10.crop((336, 125, 879, 301)).resize((CELL * 2, IH), Image.LANCZOS)
    save(im, 'room_restaurant')


def bar():
    r = Room(2)
    r.lamps(100, 500)
    shelf = lv10.crop((672, 130, 752, 186))
    for x in (150, 330):
        r.bg.alpha_composite(shelf.resize((120, 84)), (x, 36))
    r.rr((270, 44, 330, 70), (60, 30, 50, 255), 4)
    r.line([(280, 57), (290, 50), (300, 64), (310, 50), (320, 57)], (255, 120, 180, 255), 2.4)
    r.rr((110, FY - 56, 500, FY - 48), WOOD_D, 3)
    r.rr((118, FY - 50, 492, FY), (120, 54, 50, 255))
    for x0 in range(130, 480, 60):
        r.rr((x0, FY - 42, x0 + 46, FY - 8), (150, 70, 64, 255), 2, 1.6)
    for gx in (170, 260, 400):
        r.poly([(gx, FY - 70), (gx + 14, FY - 70), (gx + 9, FY - 60), (gx + 5, FY - 60)], (200, 235, 250, 255), 1.6)
        r.line([(gx + 7, FY - 60), (gx + 7, FY - 56)], OUT, 1.6)
    for sx in (150, 250, 350, 450):
        r.line([(sx + 10, FY - 26), (sx + 10, FY)], (80, 80, 84, 255), 3)
        r.rr((sx + 2, FY - 2, sx + 18, FY + 1), (80, 80, 84, 255), 1, 1.4)
        r.rr((sx - 2, FY - 32, sx + 22, FY - 24), (206, 72, 58, 255), 3)
    r.plant(540, big=True)
    r.plant(40)
    r.finish('room_bar')


def lift_doors():
    """Steel lift doors that sit inside the shaft on every floor (130 x 176)."""
    r = Room(1)
    r.w = 130
    r.bg = Image.new('RGBA', (130, IH), (0, 0, 0, 0))
    r.lay = Image.new('RGBA', (130 * S, IH * S), (0, 0, 0, 0))
    r.d = ImageDraw.Draw(r.lay)
    steel, steel_l, steel_d = (150, 152, 158, 255), (196, 200, 206, 255), (110, 112, 118, 255)
    r.rr((8, 34, 122, FY), steel, 4)                       # frame
    r.rr((18, 44, 64, FY), steel_l, 2, 1.8)                # left door
    r.rr((66, 44, 112, FY), steel_l, 2, 1.8)               # right door
    r.line([(26, 54), (40, 76)], (235, 240, 245, 255), 2)  # shine
    r.line([(74, 54), (88, 76)], (235, 240, 245, 255), 2)
    r.rr((40, 12, 90, 30), (40, 40, 44, 255), 3)           # floor indicator
    r.poly([(52, 25), (58, 17), (64, 25)], (120, 230, 120, 255), 1.2)
    r.poly([(68, 17), (74, 25), (80, 17)], (240, 160, 60, 255), 1.2)
    r.rr((114, 92, 120, 110), steel_d, 2, 1.4)             # call button
    r.el((115, 95, 119, 99), (255, 220, 90, 255), 1.0)
    r.finish('bld_lift_doors')


lift_doors()
for st in ('clean', 'occupied', 'dirty'):
    bedroom1(st)
    bedroom2(st)
    bedroom3(st)
lobby()
restaurant()
bar()
print('ok')
