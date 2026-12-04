"""Generate the original pixel mascots and ASCII intro atlas. Requires Pillow."""

import math
from pathlib import Path
import random

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

OUTPUT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/neonpaws/textures'
OUTPUT.mkdir(parents=True, exist_ok=True)
WIDTH, HEIGHT, FRAMES = 384, 168, 32
PINK = (255, 110, 169)
MINT = (116, 255, 212)
PURPLE = (171, 130, 255)
WHITE = (255, 237, 247)
DARK = (40, 23, 55)


def mascot(accent, expression):
    image = Image.new('RGBA', (48, 48))
    draw = ImageDraw.Draw(image)
    outer = [(4, 23), (4, 5), (10, 5), (20, 15), (28, 15), (38, 5),
             (44, 5), (44, 23), (47, 28), (47, 36), (43, 41), (36, 44),
             (12, 44), (5, 41), (1, 36), (1, 28)]
    draw.polygon(outer, fill=accent)
    draw.polygon([(x + (1 if x < 24 else -1), y + (1 if y < 24 else -1))
                  for x, y in outer], fill=DARK)
    draw.polygon([(7, 24), (7, 8), (9, 8), (19, 18), (29, 18), (39, 8),
                  (41, 8), (41, 24), (44, 29), (44, 35), (40, 39), (35, 41),
                  (13, 41), (8, 39), (4, 35), (4, 29)], fill=(218, 198, 246))
    draw.polygon([(8, 25), (8, 11), (19, 21), (29, 21), (40, 11), (40, 25),
                  (43, 30), (43, 34), (39, 38), (31, 40), (15, 39), (8, 36),
                  (5, 32)], fill=WHITE)
    draw.polygon([(10, 12), (16, 20), (10, 19)], fill=accent)
    draw.polygon([(38, 12), (32, 20), (38, 19)], fill=accent)
    for index, x in enumerate((16, 32)):
        if expression == 1 or (expression == 3 and index == 1):
            draw.line([(x - 3, 29), (x, 26), (x + 3, 29)], fill=DARK, width=2)
        elif expression == 2:
            for dx, dy in [(-2, -2), (-1, -2), (1, -2), (2, -2), (-2, -1),
                           (-1, -1), (0, -1), (1, -1), (2, -1), (-1, 0), (0, 0), (1, 0), (0, 1)]:
                draw.rectangle((x + dx, 27 + dy, x + dx, 27 + dy), fill=DARK)
        else:
            shift = 1 if index == 0 else -1
            draw.rounded_rectangle((x - 2 + shift, 24, x + 2 + shift, 29), radius=1, fill=DARK)
            draw.point((x + shift - 1, 25), fill=WHITE)
    draw.line([(20, 35), (22, 36), (24, 34), (26, 36), (28, 35)], fill=DARK, width=1)
    draw.line([(10, 32), (14, 33)], fill=accent)
    draw.line([(34, 33), (38, 32)], fill=accent)
    return image


sheet = Image.new('RGBA', (192, 96))
for row, accent in enumerate((PINK, MINT)):
    for column in range(4):
        sheet.paste(mascot(accent, column), (48 * column, 48 * row))
sheet.save(OUTPUT / 'mascots.png')
mascot(PINK, 3).resize((96, 96), Image.Resampling.NEAREST).save(OUTPUT / 'icon.png')

rng = random.Random(3861)
stars = [(rng.randrange(WIDTH), rng.randrange(HEIGHT), rng.random(), rng.choice('·+*:.'),
          rng.choice((PINK, MINT, PURPLE))) for _ in range(84)]
font = ImageFont.load_default(size=9)


def smooth(value):
    t = min(1, max(0, value))
    return t * t * (3 - 2 * t)


def frame(index):
    image = Image.new('RGBA', (WIDTH, HEIGHT))
    draw = ImageDraw.Draw(image)
    open_eye = smooth((index + 2) / 7)
    warp = smooth((index - 12) / 13)
    reveal = smooth((index - 21) / 9)
    for x, y, beat, glyph, color in stars:
        twinkle = .45 + .55 * math.sin(index * .17 + beat * 6.28) ** 2
        factor = 1 + .22 * warp
        sx, sy = 192 + (x - 192) * factor, 84 + (y - 84) * factor
        draw.text((sx, sy), glyph, fill=(*color, int((55 + 90 * warp) * twinkle)), font=font)
    for y in range(-9, 10):
        for x in range(-27, 28):
            cx, cy = x / 27, y / 9
            limit = (1 - abs(cx) ** 1.65) * .85 * open_eye
            if abs(cy) > limit or abs(cy) > .92:
                continue
            radial = math.hypot((cx - .09) * 2.45, cy * 1.2)
            if radial < .31:
                if (x + 2) ** 2 + (y + 3) ** 2 > 8:
                    continue
                color, glyph = WHITE, '*'
            elif radial < .87:
                color = PINK if (x - y) % 4 else PURPLE
                glyph = 'oO0#:='[(x + 3 * y + index // 3) % 6]
            else:
                color = WHITE if abs(cy) < limit * .83 else PURPLE
                glyph = '.:;+=-'[(3 * x + y + index // 4) % 6]
            angle = math.atan2(y * 6, x * 6)
            factor = 1 - .6 * warp
            px = 190 + x * 6 * factor + math.cos(angle + 1.3) * warp * (56 + abs(x) * 2)
            py = 81 + y * 6 * factor + math.sin(angle + 1.3) * warp * (31 + abs(y) * 2)
            strength = (1 - warp) * (.79 + .17 * math.sin(x * 1.3 + y * .2 + index * .26))
            draw.text((px, py), glyph, fill=(*color, round(255 * strength)), font=font)
    if reveal:
        art = mascot(PINK, 3 if index < 31 else 0).resize((108, 108), Image.Resampling.NEAREST)
        art.putalpha(ImageChops.multiply(art.getchannel('A'), Image.new('L', art.size, round(255 * reveal))))
        image.alpha_composite(art, (138, 30))
        draw = ImageDraw.Draw(image)
        for x, y, glyph, color in [(114, 55, '+', MINT), (263, 65, '♥', PINK),
                                   (253, 117, '+', PURPLE), (107, 114, '*', PINK)]:
            draw.text((x, y), glyph, fill=(*color, round(235 * reveal)), font=font)
    halo = Image.new('RGBA', image.size, (198, 69, 188))
    halo.putalpha(image.getchannel('A').filter(ImageFilter.GaussianBlur(5)))
    return Image.alpha_composite(halo, image)


atlas = Image.new('RGBA', (WIDTH * 4, HEIGHT * 8))
for i in range(FRAMES):
    atlas.paste(frame(i), (WIDTH * (i % 4), HEIGHT * (i // 4)))
atlas.save(OUTPUT / 'intro.png', optimize=True)
