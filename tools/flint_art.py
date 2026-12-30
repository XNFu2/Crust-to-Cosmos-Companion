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

# Hand-drawn overlays. Dots leave the diagonal haft visible underneath.
HEADS = {
    'sword': [
        '..............ao',
        '............aado',
        '...........aecao',
        '..........adbao',
        '.........acbbo',
        '........aecao',
        '..aa...adbao',
        '..ado.acbbo',
        '...abedcao',
        '...oaobao',
        '....trhao',
        '.....toabo',
        '.......oao',
        '.aa.....oo',
        '.abo',
        '.oo',
    ],
    'pickaxe': [
        '', '',
        '.......aaaaa',
        '.....aedcdbatht',
        '......oooaacro',
        '..........thcao',
        '...........tbdo',
        '............oco',
        '............odo',
        '............oco',
        '.............ao',
        '.............o',
    ],
    'axe': [
        '',
        '.........aa',
        '........aedo',
        '.......aecbo',
        '......adcbatht',
        '.....adcbbarho',
        '.....oabatwaao',
        '......oo...obo',
        '...........oo',
    ],
    'shovel': [
        '', '',
        '............aaa',
        '..........aadeo',
        '.........adcbao',
        '........adcbbao',
        '........ohrcao',
        '.........twoo',
    ],
    'hoe': [
        '',
        '.......aaa',
        '......aeddba',
        '......oocbbatht',
        '........ooarho',
        '..........tbao',
        '...........oo',
    ],
    'shard': [
        '', '', '',
        '.........aa',
        '.......aado',
        '......aedbo',
        '.....adcbbao',
        '....acbaao',
        '...adcbbaao',
        '...abbbaccbo',
        '...oaaabcbao',
        '....oobbaao',
        '......oooo',
    ],
}


def sprite(kind):
    image = Image.new('RGBA', (16, 16))
    if kind != 'shard':
        for x in range(2, 6 if kind == 'sword' else 12):
            y = 16 - x
            image.putpixel((x, y), INK['w' if x in (2, 5, 9) else 'h'])
            image.putpixel((x, y - 1), INK['t'])
            if x > 2:
                image.putpixel((x, y + 1), INK['t'])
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
