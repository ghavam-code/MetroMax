"""Turns the 100 rank-medal SVGs into the app's medal images.

Each SVG (001.svg .. 100.svg, one per rank) is drawn with the PC's headless Chrome on a transparent background at twice the
final size, then scaled down and saved as WebP into android/app/src/main/res/drawable-nodpi/medal_NNN.webp. The Kotlin list
that maps a rank to its image (profile/RankMedals.kt) is written with it. Run it again whenever a medal SVG changes.

    python tools/medals_build.py "D:/ALL_Code/26_Mobile_APP_Metro/work/codexdesign/destination-vectors"
    python tools/medals_build.py <folder> --width 288          # final width in pixels (height keeps the 480:520 ratio)
"""
import argparse
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from PIL import Image

REPO = Path(__file__).resolve().parents[1]
RES = REPO / "android" / "app" / "src" / "main" / "res" / "drawable-nodpi"
CATALOG = REPO / "android" / "app" / "src" / "main" / "java" / "ir" / "metromax" / "profile" / "RankMedals.kt"
CHROME = Path(r"C:\Program Files\Google\Chrome\Application\chrome.exe")
RATIO = 520 / 480          # the SVGs' viewBox is 480 x 520
COUNT = 100
QUALITY = 82


def render(svg: Path, png: Path, width: int, height: int) -> None:
    """Draws [svg] into [png] (transparent background) at exactly width x height."""
    subprocess.run(
        [str(CHROME), "--headless=new", "--disable-gpu", "--hide-scrollbars", "--default-background-color=00000000",
         f"--window-size={width},{height}", f"--screenshot={png}", svg.resolve().as_uri()],
        capture_output=True, check=True, timeout=120)
    if not png.exists():
        raise RuntimeError(f"Chrome drew nothing for {svg.name}")


def build_one(svg: Path, number: int, width: int, work: Path) -> tuple[int, int]:
    height = round(width * RATIO)
    big = work / f"{number:03d}.png"
    render(svg, big, width * 2, height * 2)
    with Image.open(big) as image:
        small = image.convert("RGBA").resize((width, height), Image.LANCZOS)
        out = RES / f"medal_{number:03d}.webp"
        small.save(out, "WEBP", quality=QUALITY, method=6)
    return number, out.stat().st_size


def write_catalog() -> None:
    entries = ",\n        ".join(f"R.drawable.medal_{n:03d}" for n in range(1, COUNT + 1))
    CATALOG.write_text(
        "package ir.metromax.profile\n\n"
        "import ir.metromax.R\n\n"
        "/**\n"
        " * The medal image of each of the 100 ranks (rank n = index n - 1). Written by tools/medals_build.py from the\n"
        " * medal SVGs; the references are explicit so the resource shrinker keeps every image.\n"
        " */\n"
        "internal object RankMedals {\n"
        "    val drawables: IntArray = intArrayOf(\n        " + entries + ",\n    )\n}\n",
        encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("folder", type=Path, help="the folder with 001.svg .. 100.svg")
    parser.add_argument("--width", type=int, default=288, help="final width in pixels")
    args = parser.parse_args()
    svgs = {int(p.stem): p for p in args.folder.glob("*.svg") if p.stem.isdigit()}
    missing = [n for n in range(1, COUNT + 1) if n not in svgs]
    if missing:
        print("missing medals:", missing)
        return 1
    RES.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp, ThreadPoolExecutor(max_workers=4) as pool:
        results = list(pool.map(lambda n: build_one(svgs[n], n, args.width, Path(tmp)), range(1, COUNT + 1)))
    write_catalog()
    total = sum(size for _, size in results)
    print(f"{len(results)} medals, {args.width}x{round(args.width * RATIO)} px, {total / 1024 / 1024:.2f} MB in total "
          f"(largest {max(size for _, size in results) / 1024:.0f} KB)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
