import sys, os
from PIL import Image, ImageDraw
src, res = sys.argv[1], sys.argv[2]
P = lambda *p: os.path.join(src, *p)
nodpi = os.path.join(res, 'drawable-nodpi'); xx = os.path.join(res, 'drawable-xxhdpi')
os.makedirs(nodpi, exist_ok=True); os.makedirs(xx, exist_ok=True)

bg = Image.open(P('Backgrounds', 'Backgrounds.png')).convert('RGBA')
# City strip: from just above the skyline down to the grass verge (drop the dirt).
strip = bg.crop((0, 1900, bg.width, 2740))
strip.save(os.path.join(nodpi, 'city_skyline.png'), optimize=True)
clouds = Image.open(P('Backgrounds', 'Clouds.png'))
clouds.save(os.path.join(nodpi, 'city_clouds.png'), optimize=True)
print('sky top', bg.getpixel((5, 0)), 'sky horizon', bg.getpixel((5, 1900)))

# Title-screen background: landscape, sky gradient + clouds + mirrored skyline.
W, H = 2400, 1200
menu = Image.new('RGBA', (W, H))
top, hor = bg.getpixel((5, 0)), bg.getpixel((5, 1900))
d = ImageDraw.Draw(menu)
sy = H - strip.height
for y in range(sy + 1):
    t = y / max(1, sy)
    d.line([(0, y), (W, y)], fill=tuple(int(a + (b - a) * t) for a, b in zip(top, hor)))
flip = strip.transpose(Image.FLIP_LEFT_RIGHT)
x, i = 0, 0
while x < W:
    menu.alpha_composite(strip if i % 2 == 0 else flip, (x, sy)); x += strip.width; i += 1
menu.alpha_composite(clouds, (180, 120)); menu.alpha_composite(clouds.resize((560, 200)), (1500, 260))
menu.convert('RGB').save(os.path.join(nodpi, 'menu_background.jpg'), quality=88)

def ninepatch(img, scale, stretch_x, stretch_y, pad_x, pad_y, name):
    """stretch/pad given as (start, end) in ORIGINAL pixels; image scaled first."""
    w, h = int(img.width * scale), int(img.height * scale)
    im = img.resize((w, h), Image.LANCZOS)
    s = lambda r: (int(r[0] * scale), int(r[1] * scale))
    out = Image.new('RGBA', (w + 2, h + 2), (0, 0, 0, 0))
    out.paste(im, (1, 1))
    blk = (0, 0, 0, 255); o = out.load()
    a, b = s(stretch_x); [o.__setitem__((1 + x, 0), blk) for x in range(a, b)]
    a, b = s(stretch_y); [o.__setitem__((0, 1 + y), blk) for y in range(a, b)]
    a, b = s(pad_x);     [o.__setitem__((1 + x, h + 1), blk) for x in range(a, b)]
    a, b = s(pad_y);     [o.__setitem__((w + 1, 1 + y), blk) for y in range(a, b)]
    out.save(os.path.join(xx, name + '.9.png'), optimize=True)

ui = lambda n: Image.open(P('Ui and PopUp', n)).convert('RGBA')
# Big chunky buttons (568x201). Corners ~40px, bottom lip ~35px, drop shadow.
for n, out in [('Btn_Orange.png', 'ui_btn_orange'), ('Btn_Orange_Pressed.png', 'ui_btn_orange_pressed'),
               ('Btn_Blue.png', 'ui_btn_blue')]:
    im = ui(n)
    sc = 140 / im.height
    w, h = im.size
    ninepatch(im, sc, (60, w - 60), (int(h * .35), int(h * .6)), (50, w - 50), (25, h - 45), out)
# HUD bars
hud = ui('HudCoinBar.png')            # 310x81 orange pill
ninepatch(hud, 1.4, (30, 280), (28, 52), (22, 288), (10, 66), 'ui_hud_bar')
req = ui('RequermentBox.png')         # 259x59 maroon bar
ninepatch(req, 1.9, (20, 239), (20, 40), (16, 243), (8, 52), 'ui_hud_bar_dark')
ui('CoinIcon.png').resize((84, 80), Image.LANCZOS).save(os.path.join(xx, 'ui_coin.png'), optimize=True)
ui('PopUp_Box.png').save(os.path.join(nodpi, 'ui_popup_preview.png')) if False else None
print('done')
