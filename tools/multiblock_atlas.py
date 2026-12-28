"""Build contact sheets from this run's Bridge screenshots. Requires Pillow."""
import argparse
from pathlib import Path

from PIL import Image, ImageDraw, ImageOps


def sheet(files, name, cols, width, height, scale=0):
    if not files:
        return
    rows = (len(files) + cols - 1) // cols
    canvas = Image.new("RGB", (width * cols, (height + 20) * rows), "#1a1c21")
    draw = ImageDraw.Draw(canvas)
    for i, path in enumerate(files):
        x, y = (i % cols) * width, (i // cols) * (height + 20)
        draw.text((x + 6, y + 3), path.stem[4:], fill="#ffcd70")
        with Image.open(path) as image:
            # Crop the surroundings, leaving the whole machine or inventory in frame.
            if name == "gui":
                unit = scale or min(image.width // 320, image.height // 240) or 1
                w = min(image.width, unit * 240)
                h = min(image.height, unit * 248)
            else:
                w,h = int(image.width*0.73), int(image.height*0.95)
            x0,y0 = (image.width-w)//2, (image.height-h)//2
            crop = image.crop((x0, y0, x0+w, y0+h))
            view = ImageOps.contain(crop, (width, height), Image.Resampling.LANCZOS)
            canvas.paste(view, (x + (width - view.width) // 2, y + 20))
    canvas.save(files[0].with_name(f"ctc-atlas-{name}.png"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gui-scale", type=int, default=0)
    parser.add_argument("files", nargs="+", type=Path)
    args = parser.parse_args()
    files = args.files
    sheet([p for p in files if not p.stem.endswith("-gui")], "views", 5, 340, 248)
    sheet([p for p in files if p.stem.endswith("-gui")], "gui", 3, 480, 496, args.gui_scale)
