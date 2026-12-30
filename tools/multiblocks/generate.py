"""Regenerate the shipped templates and models or verify them with --check."""
import argparse
from collections import Counter
from pathlib import Path

from workshop import press, assembler, vessel, bank
from plant import plant
from mesh import ROOT
from refining import separator, tower, components
from refining_assets import assembly_tool, textures
from refining_connected import atlases


def station_numbers():
    """Small stamped brass digits on a steel crosshead. Keep the atlas mip-aligned."""
    from PIL import Image, ImageDraw
    import io
    digits = ["75557", "26227", "71747", "71717", "55711",
              "74717", "74757", "71122", "75757", "75717"]
    atlas = Image.new("RGB", (128,32), "#444344")
    draw = ImageDraw.Draw(atlas)
    for index in range(10):
        x, y = index%5*16, index//5*16
        draw.rectangle((x,y,x+15,y+15),fill="#39383a")
        draw.rectangle((x,y+1,x+15,y+14),fill="#535152")
        draw.rectangle((x,y+2,x+15,y+13),fill="#464446")
        for u,v in [(1,2),(14,2),(1,12),(14,12)]:
            draw.point((x+u,y+v+1),fill="#302f31")
            draw.point((x+u,y+v),fill="#777374")
        draw.rectangle((x+2,y+4,x+13,y+11),fill="#343234")
        draw.rectangle((x+3,y+5,x+12,y+10),fill="#2a292a")
        for i, digit in enumerate(f"{index+1:02}"):
            for row, bits in enumerate(digits[int(digit)]):
                for col in range(3):
                    if int(bits) & (4 >> col):
                        draw.point((x+4+4*i+col,y+5+row),fill="#d7aa68" if row<4 else "#ae7e49")
    out = io.BytesIO()
    atlas.save(out, format="PNG")
    return out.getvalue()


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--check", action="store_true", help="compare against the checked-in assets")
    cli.add_argument("--textures", type=Path, help="IE textures/block directory, for UV and opacity checks")
    cli.add_argument("--preview", type=Path, help="render orthographic views to this directory")
    cli.add_argument("--refining-only", action="store_true", help="limit output to the separator and tower")
    cli.add_argument("--vanilla", type=Path, help="local client JAR for the optional comparison sheet")
    cli.add_argument("--materials", action="store_true", help="list component counts for each machine")
    args = cli.parse_args()
    if args.preview and not args.textures and not args.refining_only:
        cli.error("--preview requires --textures when including the original five machines")
    if args.vanilla and not args.preview:
        cli.error("--vanilla requires --preview")
    stale = []

    def emit(path, contents):
        if args.check:
            if not path.is_file() or path.read_bytes() != contents:
                stale.append(path.name)
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(contents)

    factories = (separator, tower)
    if not args.refining_only:
        numbers = ROOT / "assets/crust_to_cosmos/textures/block/station_numbers.png"
        emit(numbers, station_numbers())
        factories = (press, assembler, vessel, bank, plant) + factories
    for resources in (assembly_tool, textures, atlases, components):
        for path, contents in resources():
            emit(path, contents)
    for factory in factories:
        m = factory()
        if factory in (separator, tower):
            emit(ROOT / f"data/crust_to_cosmos/structure/multiblocks/{m.name}.nbt", m.nbt())
        else:
            if args.textures:
                from preview import inspect_model
                inspect_model(m, args.textures, args.preview)
            for path, contents in m.assets():
                emit(path, contents)
        print(f"{m.name:24} {str(m.size):14} {len(m.cells):4} blocks")
        if args.materials:
            counts = Counter(c.material for c in m.cells.values())
            for key, count in sorted(counts.items()):
                name = key if ":" in key else "immersiveengineering:" + key
                print(f"  {count:3} {name}")
    if stale:
        raise SystemExit("Regenerate stale assets: " + ", ".join(stale))
    if args.preview:
        from refining_preview import render
        render(args.preview)
        if args.vanilla:
            from refining_pixel_review import audit, previews
            from refining_assets import images
            from zipfile import ZipFile
            atlas = dict(images())
            audit(atlas, args.preview)
            with ZipFile(args.vanilla) as jar:
                previews(atlas, jar, args.preview)


if __name__ == "__main__":
    main()
