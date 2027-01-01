"""Check six sprites and their models (Pillow). --write updates PNGs only.
Use --preview FILE --before DIR for a comparison with an archived set.
"""
import argparse
import colorsys
import json
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/crust_to_cosmos'
FLINT = 'oabcde'
INK = {key: tuple(bytes.fromhex(value)) + (255,)
       for key, value in zip(FLINT + 'twhr', (
           '181719', '302e30', '464648', '686a6d', '999b9c', 'c0c0ba',
           '42291c', '87512b', 'ba803f', 'ebbc71'), strict=True)}

# Vanilla 1.21.1 minecraft:textures/item/flint.png, opaque bounding box 13x13
# (x/y 2..14). Digits are its seven grey levels, darkest 0 to lightest 6.
# Reference for the dark flint body and its knapped ridges. The approved shard
# is an 8x8 opaque pixel-art chunk (49 opaque pixels, 4 shades only): every
# outline pixel uses the same near-black o; the interior is just lit body b
# and shadow a, with ALL highlights removed. B adds exactly ONE highlight:
# a 4-pixel diagonal e stroke in the upper-left face at (8,5)..(5,8) in
# texture coordinates (local rows 1..4, cols 4..1). No c/d transition colors.
VANILLA_FLINT = (
    '................',
    '................',
    '........111.....',
    '.......13210....',
    '......133340....',
    '.....12344540...',
    '....123446430...',
    '...13334633120..',
    '..132245332120..',
    '..1222533211140.',
    '..1223232111350.',
    '..013222112350..',
    '...0222223340...',
    '....01123330....',
    '.....000000.....',
    '................',
)

# Complete 16x16 sprites. The five tools are the exact vanilla Minecraft tool
# templates (sword, pickaxe, axe, shovel, hoe) recoloured pixel-for-pixel to
# the shared flint ramp and existing flint-tool wood palette. No custom haft
# is drawn here anymore: every outline, head, neck and handle pixel is explicit.
# 'shard' remains the approved 8x8 clean base with a single diagonal highlight.
HEADS = {
    'sword': [
        '.............aaa',
        '............aeeo',
        '...........aeceo',
        '..........aeceo.',
        '.........aecco..',
        '........aecco...',
        '..aa...accco....',
        '..aaa.accco.....',
        '...abocbco......',
        '...abbaco.......',
        '....aaao........',
        '...wwoaao.......',
        '..wrt.ooao......',
        'aawt....oo......',
        'aao.............',
        'ooo.............',
    ],
    'pickaxe': [
        '................',
        '................',
        '......aaaaa.....',
        '.....aecbbcaww..',
        '......aooobbrt..',
        '..........wcbo..',
        '.........wwtbco.',
        '........wht.obo.',
        '.......wwt..obo.',
        '......wht...oco.',
        '.....wwt....oeo.',
        '....wht......o..',
        '...wwt..........',
        '..wht...........',
        '..tt............',
        '................',
    ],
    'axe': [
        '................',
        '.........aa.....',
        '........aeea....',
        '.......aebca....',
        '......aebbbww...',
        '......oecbbbt...',
        '.......oowbbbo..',
        '........wwtbbo..',
        '.......wrt.oo...',
        '......wwt.......',
        '.....wwt........',
        '....wht.........',
        '...wwt..........',
        '..wht...........',
        '..tt............',
        '................',
    ],
    'shovel': [
        '................',
        '................',
        '...........aao..',
        '..........aeebo.',
        '.........aecbeo.',
        '........aecbceo.',
        '.........wbceo..',
        '........wrteo...',
        '.......wht.o....',
        '......wwt.......',
        '.....wht........',
        '....wwt.........',
        '..wwht..........',
        '..wht...........',
        '...tt...........',
        '................',
    ],
    'hoe': [
        '................',
        '.......aaa......',
        '......aecca.....',
        '.......oobcatw..',
        '.........obbro..',
        '..........tcbo..',
        '.........twoo...',
        '........tho.....',
        '.......two......',
        '......tho.......',
        '.....two........',
        '....tho.........',
        '...two..........',
        '..tho...........',
        '..oo............',
        '................',
    ],
    'shard': [
        '................',
        '................',
        '................',
        '................',
        '.......ooo......',
        '......obeo......',
        '.....obebao.....',
        '....obebbaao....',
        '....oebbaaao....',
        '....obbaaaao....',
        '....oaaaaao.....',
        '.....ooooo......',
        '................',
        '................',
        '................',
        '................',
    ],
}


def sprite(kind):
    image = Image.new('RGBA', (16, 16))
    for y, row in enumerate(HEADS[kind]):
        for x, key in enumerate(row):
            if key != '.':
                image.putpixel((x, y), INK[key])
    return image


def preview(path, before, images):
    sheet = Image.new('RGB', (1120, 480), '#24262b')
    draw = ImageDraw.Draw(sheet)
    for i, (kind, image) in enumerate(images.items()):
        x = 26 + i * 182
        draw.text((x, 6), kind.upper())
        old = Image.open(before / f'flint_{kind}.png').convert('RGBA')
        for y, art in [(26, old), (204, image)]:
            tile = art.resize((160, 160), Image.Resampling.NEAREST)
            draw.rectangle((x, y, x+159, y+159), '#8b8b8b')
            sheet.paste(tile, (x, y), tile)
        for j in range(10, 160, 10):
            grid = ImageDraw.Draw(sheet, 'RGBA')
            grid.line((x+j, 204, x+j, 363), (0, 0, 0, 40))
            grid.line((x, 204+j, x+159, 204+j), (0, 0, 0, 40))
        for dx, art, size in [(0, old, 32), (40, image, 32), (90, image, 48)]:
            tile = art.resize((size, size), Image.Resampling.NEAREST)
            draw.rectangle((x+dx, 390, x+dx+size-1, 389+size), '#8b8b8b')
            sheet.paste(tile, (x+dx, 390), tile)
    draw.text((26, 452), 'TOP: BEFORE   /   GRID: NEW 10x   /   SLOTS: BEFORE 2x, NEW 2x, NEW 3x')
    sheet.save(path)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write', action='store_true')
    parser.add_argument('--before', type=Path)
    parser.add_argument('--preview', type=Path)
    args = parser.parse_args()
    if args.preview and not args.before:
        parser.error('--preview requires --before')
    if len(VANILLA_FLINT) != 16 or any(len(row) != 16 or set(row) - set('0123456.') for row in VANILLA_FLINT):
        raise SystemExit('Invalid vanilla flint reference')
    images = {kind: sprite(kind) for kind in HEADS}
    for kind, image in images.items():
        name = 'flint_' + kind
        png = ROOT / 'textures/item' / (name + '.png')
        model = ROOT / 'models/item' / (name + '.json')
        parent = 'generated' if kind == 'shard' else 'handheld'
        if json.loads(model.read_text(encoding='utf8')) != {
            'parent': 'minecraft:item/' + parent,
            'textures': {'layer0': 'crust_to_cosmos:item/' + name},
        }:
            raise SystemExit('Unexpected model: ' + name)
        if args.write:
            image.save(png)
        with Image.open(png) as saved:
            if saved.size != image.size or saved.convert('RGBA').tobytes() != image.tobytes():
                raise SystemExit('Mismatched art: ' + name)
        colors = image.getcolors()
        stone = [colorsys.rgb_to_hsv(*(v/255 for v in pixel[:3]))
                 for count, pixel in colors if pixel in {INK[k] for k in FLINT}
                 for _ in range(count)]
        saturation = sum(c[1] for c in stone)/len(stone)
        value = sum(c[2] for c in stone)/len(stone)
        if {rgba[3] for _, rgba in colors} != {0, 255} or len(colors)-1 > 12 or saturation > .10:
            raise SystemExit('Palette mismatch: ' + name)
        print(f'{name}: {len(colors)-1} colors, flint S={saturation:.1%} V={value:.1%}')
    if args.preview:
        preview(args.preview, args.before, images)


if __name__ == '__main__':
    main()
