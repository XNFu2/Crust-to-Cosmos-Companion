"""Audit actual IE OBJ and UVs. Run python tools/ie_reference/audit_ie.py <IE.jar>.
Uses Pillow. Only writes inspection files to the ignored build directory.
"""
import argparse
from collections import Counter, defaultdict
import csv
from functools import lru_cache
from io import BytesIO
import json
from pathlib import Path, PurePosixPath
from zipfile import ZipFile

from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parents[2] / 'build/ie-reference/ie-study'
IE = 'assets/immersiveengineering/'
BASE = 'multiblock_base'
COMP = 'multiblock_components'


def models(z):
    for path in sorted(z.namelist()):
        if not path.startswith(IE+'models/') or not path.endswith('.json'):
            continue
        if 'mirrored' in path or not ('/dynamic/' in path or path.endswith('_split.json')):
            continue
        obj = json.loads(z.read(path))
        model = obj.get('inner_model', obj)
        src = model.get('model', '')
        if not any(key in src for key in ('/metal_multiblock/', '/stone_multiblocks/', '/blastfurnace_advanced.obj',
                                          '/blastfurnace_preheater.obj', '/blastfurnace_fan.obj')):
            continue
        yield PurePosixPath(path).stem.removesuffix('_split'), model, path


def mtl(z, path):
    materials = {}
    for line in z.read(path).decode().splitlines():
        args = line.split()
        if args and args[0] == 'newmtl':
            name = args[1]
        if args and args[0] == 'map_Kd':
            materials[name] = args[1]
    return materials


def audit(z):
    @lru_cache(None)
    def dimensions(texture):
        if not texture.startswith('immersiveengineering:'):
            return None
        tex = texture.split(':')[-1]
        path = IE+'textures/'+tex+'.png'
        if path in z.namelist():
            w, h = Image.open(BytesIO(z.read(path))).size
            if path+'.mcmeta' in z.namelist():
                anim = json.loads(z.read(path+'.mcmeta')).get('animation')
                if anim is not None:
                    if 'width' not in anim and 'height' not in anim:
                        return (min(w, h),)*2
                    return anim.get('width', w), anim.get('height', h)
            return w, h

    for name, definition, path in models(z):
        src = IE+definition['model'].split(':')[-1]
        flip = definition.get('flip_v', definition['loader'] == 'immersiveengineering:ie_obj')
        vertices, uv = [], []
        mat, group = '', ''
        materials = {}
        # Sawmill references UVs declared in its next group.
        lines = z.read(src).decode().splitlines()
        for line in lines:
            if line.startswith('vt '):
                u, v = map(float, line.split()[1:3])
                uv.append((u, 1-v if flip else v))
            elif line.startswith('v '):
                vertices.append(tuple(float(a)*16 for a in line.split()[1:4]))
        vc = tc = 0
        for lineno, line in enumerate(lines, 1):
            words = line.split()
            if not words:
                continue
            key, *args = words
            if key == 'mtllib':
                materials.update(mtl(z, str(PurePosixPath(src).parent/args[0])))
            elif key in ('g', 'o'):
                group = ' '.join(args)
            elif key == 'usemtl':
                mat = args[0]
            elif key == 'vt':
                tc += 1
            elif key == 'v':
                vc += 1
            elif key == 'f':
                texture = materials.get(mat, mat)
                if texture.startswith('#'):
                    texture = definition.get('textures', {}).get(texture[1:], texture)
                size = dimensions(texture)
                xyz, pixels = [], []
                for vertex in args:
                    idx = vertex.split('/')
                    i = int(idx[0])
                    xyz.append(vertices[i-1 if i > 0 else vc+i])
                    if size and len(idx) > 1 and idx[1]:
                        t = int(idx[1])
                        u, v = uv[t-1 if t > 0 else tc+t]
                        pixels.append((u*size[0], v*size[1]))
                limits = ()
                if pixels:
                    us, vs = zip(*pixels)
                    limits = tuple(round(x, 2) for x in (min(us), min(vs), max(us)-min(us), max(vs)-min(vs)))
                def fmt(points):
                    return ';'.join(','.join(f'{v:.3f}' for v in pt) for pt in points)
                yield dict(model=name, group=group, obj=src, line=lineno, material=mat, texture=texture,
                           dimension=size, uvwh=limits, points=fmt(pixels), xyz16=fmt(xyz),
                           flip_v=flip, definition=path)


def export(records):
    with (OUT/'faces.csv').open('w', encoding='utf-8-sig', newline='') as file:
        writer = csv.DictWriter(file, list(records[0]))
        writer.writeheader()
        writer.writerows(records)
    grouped = defaultdict(Counter)
    for r in records:
        grouped[(r['texture'], r['uvwh'])][r['model']] += 1
    with (OUT/'regions.csv').open('w', encoding='utf-8-sig', newline='') as file:
        writer = csv.writer(file)
        writer.writerow(['texture', 'u', 'v', 'w', 'h', 'faces', 'models'])
        for (tex, uvwh), names in sorted(grouped.items()):
            writer.writerow([tex, *(uvwh or ('',)*4), sum(names.values()),
                             '; '.join(f'{m} x{n}' for m, n in names.items())])


def illustrations(z, records):
    @lru_cache(None)
    def atlas(key):
        p = IE+'textures/block/multiblocks/'+key+'.png'
        return Image.open(BytesIO(z.read(p))).convert('RGBA')

    def cut(key, x, y, w, h):
        return atlas(key).crop((x, y, x+w, y+h))

    def font(n):
        for name in ('arial.ttf', 'DejaVuSans.ttf'):
            try:
                return ImageFont.truetype(name, n)
            except OSError:
                pass
        return ImageFont.load_default()

    paper = '#1b1f26'
    ivory = '#eee8db'
    gold = '#efb05c'
    blue = '#80c9df'

    def page(name, w, h, title):
        nonlocal im, draw
        im = Image.new('RGB', (w, h), paper)
        draw = ImageDraw.Draw(im)
        draw.text((24, 18), title, font=font(25), fill=ivory)
        draw.text((24, h-34), name, font=font(15), fill=blue)

    def paste(src, x, y, scale):
        view = src.resize((src.width*scale, src.height*scale), Image.Resampling.NEAREST)
        im.paste(view, (x, y), view)

    def label(x, y, text, color=gold):
        draw.text((x, y), text, font=font(17), fill=color)

    im, draw = None, None
    page('IE  |  Original PNG pixels, origin at top left. Gold outlines mark UV regions used by source OBJ faces.',
         1420, 790, '01    Material coordinates    /    128 px shared atlases')
    for i, key in enumerate([BASE, COMP]):
        left = 56+700*i
        top = 100
        label(left, 58, key)
        paste(atlas(key), left, top, 5)
        for a in range(0, 129, 16):
            label(left+a*5-8, top-22, str(a), blue)
            label(left-35, top+a*5-8, str(a), blue)
        for r in records:
            if not r['texture'].endswith('/'+key):
                continue
            u, v, w, h = r['uvwh']
            if w < 14 or h < 8 or w*h < 240:
                continue
            draw.rectangle((left+5*u, top+5*v, left+5*(u+w)-1, top+5*(v+h)-1), outline=gold)
    im.save(OUT/'01-atlas.png')

    def row(*tiles):
        result = Image.new('RGBA', (sum(t.width for t in tiles), max(t.height for t in tiles)))
        x = 0
        for t in tiles:
            result.paste(t, (x, 0))
            x += t.width
        return result

    def stack(*tiles):
        result = Image.new('RGBA', (max(t.width for t in tiles), sum(t.height for t in tiles)))
        y = 0
        for t in tiles:
            result.paste(t, (0, y))
            y += t.height
        return result

    page('IE  |  Left: companion sampling at start of audit. Right: 1:1 alternatives. No borders, filters or rescaling inside each sample.',
         1160, 825, '02    Repeated cap vs. continuous panel    /    6x and 8x crops')
    for x, txt in ((24, 'Per-cell repetition'), (598, 'Component-scale mapping')):
        label(x, 59, txt)
    lid = cut(BASE, 96, 96, 16, 16)
    paste(stack(*([row(*([lid]*5))]*3)), 24, 92, 6)
    paste(cut(BASE, 0, 48, 80, 48), 598, 92, 6)
    label(24, 389, 'BASE 96,96   /   16 x 16 repeated 15 times', ivory)
    label(598, 389, 'BASE 0,48   /   80 x 48 once', ivory)
    paste(row(*([cut(BASE, 0, 96, 16, 16)]*5)), 24, 448, 6)
    paste(stack(cut(BASE, 0, 88, 80, 8), cut(BASE, 0, 96, 80, 8)), 598, 448, 6)
    label(24, 555, 'BASE 0,96   /   two unrelated profiles', ivory)
    label(598, 555, 'BASE 0,88 + 0,96   /   sill and 8 px vent', ivory)
    for x, u in ((24, 96), (598, 99)):
        paste(row(cut(COMP, u, 0, 16, 16), cut(COMP, u, 16, 16, 16)), x, 609, 8)
        label(x+274, 644, f'COMP {u},0 and {u},16')
        label(x+274, 672, '3 px rail on left' if u == 96 else 'Centered sockets', ivory)
    im.save(OUT/'02-corrections.png')

    samples = [
        (BASE, 0, 0, 80, 48, 'Crusher upper deck'),
        (BASE, 80, 0, 48, 48, 'Squeezer upper deck'),
        (BASE, 80, 48, 48, 48, 'Squeezer underside'),
        (BASE, 0, 96, 80, 8, 'Crusher long rail'),
        (BASE, 0, 112, 48, 8, 'Squeezer short rail'),
        (BASE, 112, 96, 16, 16, 'Small cabinet side'),
        (COMP, 0, 0, 48, 24, 'Crusher electrical cabinet'),
        (COMP, 0, 24, 48, 24, 'Cabinet back'),
        (COMP, 0, 48, 48, 16, 'Cabinet top'),
        (COMP, 48, 80, 16, 24, 'Squeezer front'),
        (COMP, 16, 80, 16, 24, 'Squeezer outer side'),
        (COMP, 0, 80, 16, 24, 'Squeezer vent'),
        (COMP, 0, 64, 16, 16, 'Power contact'),
        (COMP, 96, 48, 16, 16, 'Redstone panel'),
        (COMP, 48, 32, 16, 16, 'Sawmill outlet'),
        ('metal_press', 0, 12, 48, 16, 'Press crossbeam'),
        ('metal_press', 0, 56, 48, 8, 'Press foundation'),
        ('diesel_generator', 0, 24, 16, 16, 'Diesel cover'),
        ('squeezer', 22, 0, 26, 26, 'Piston head'),
        ('autoworkbench', 48, 20, 16, 30, 'Workbench post'),
        ('diesel_generator', 72, 40, 28, 28, 'Radiator grille'),
    ]
    page('IE  |  B = multiblock_base, C = multiblock_components. Bounds are U, V, width, height.',
         1200, 1610, '03    Native component samples    /    OBJ UV bounds')
    for i, (key, u, v, w, h, text) in enumerate(samples):
        x = 24 + i%3*394
        y = 64 + i//3*214
        scale = min(350//w, 148//h, 7)
        paste(cut(key, u, v, w, h), x, y+(148-h*scale)//2, scale)
        label(x, y+151, text)
        alias = {BASE: 'B', COMP: 'C'}.get(key, key)
        label(x, y+174, f'{alias}   {u}, {v}, {w}, {h}', ivory)
    im.save(OUT/'03-samples.png')


def companion(z):
    """Check exported companion geometry, including partially occluded and moving faces."""
    root = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/crust_to_cosmos'

    @lru_cache(None)
    def source(tile):
        if tile.startswith('ctc/'):
            png = root / 'textures/block' / (tile[4:]+'.png')
            return Image.open(png).convert('RGBA') if png.exists() else None
        png = IE+'textures/block/'+tile+'.png'
        return Image.open(BytesIO(z.read(png))).convert('RGBA') if png in z.namelist() else None

    with (OUT/'companion.csv').open('w', encoding='utf-8-sig', newline='') as file:
        writer = csv.writer(file)
        writer.writerow(['machine', 'cell_or_motion', 'side', 'texture', 'u', 'v', 'w', 'h', 'notes'])
        for p in sorted((root/'models/block').glob('*.json')):
            model = json.loads(p.read_bytes())
            if model.get('loader') != 'crust_to_cosmos:multiblock_part':
                continue
            groups = [(str(cell), group['faces']) for group in model['parts'] for cell in group['cells']]
            groups.extend(model['motion'].items())
            counts = Counter()
            for key, faces in groups:
                for side, x, y, z0, x1, y1, z1, tile, u, v in faces:
                    w = z1-z0 if side in ('east','west') else x1-x
                    h = z1-z0 if side in ('up','down') else y1-y
                    image = source(tile)
                    issue = ''
                    if image is None:
                        issue = 'not in IE'
                    elif min(u, v) < 0 or u+w > image.width or v+h > image.height:
                        issue = 'out of bounds'
                    elif tile != 'window_glass' and image.crop((u, v, u+w, v+h)).getchannel('A').getextrema()[0] < 255:
                        issue = 'alpha'
                    elif tile.endswith('/'+BASE) and (u, v, w, h) == (96, 96, 16, 16):
                        issue = 'recessed cap'
                    elif tile.endswith('/'+BASE) and (u, v, w, h) == (0, 96, 16, 16):
                        issue = 'double rail'
                    elif tile.endswith('/'+COMP) and (u, v, w, h) in ((96, 0, 16, 16), (96, 16, 16, 16)):
                        issue = 'offset 3 px'
                    counts[issue] += 1
                    writer.writerow([p.stem, key, side, tile, u, v, w, h, issue])
            print(p.stem, sum(counts.values()), {k: v for k, v in counts.items() if k})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('jar', type=Path)
    args = parser.parse_args()
    OUT.mkdir(exist_ok=True, parents=True)
    with ZipFile(args.jar) as z:
        records = list(audit(z))
        export(records)
        illustrations(z, records)
        companion(z)
        print(len(set(r['model'] for r in records)), 'models', len(records), 'faces')
        print('No pixel bounds:', Counter(r['texture'] for r in records if not r['uvwh']))


if __name__ == '__main__':
    main()
