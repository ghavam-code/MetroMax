"""The line medals -> the app's drawables (res/drawable-nodpi/line_medal_<name>[_locked].webp, 256 px):

  python tools/line_medals_build.py

Reads work/Metro_Max_Medals/{Unlocked,Locked}/*.png (the owner's art); a file of the same name under
work/medals_codex/out/ (the recoloured and added ones) takes its place.
"""

from pathlib import Path

from PIL import Image

REPO = Path(__file__).resolve().parents[1]
SOURCE = REPO / "work/Metro_Max_Medals"
OVERRIDES = REPO / "work/medals_codex/out"
TARGET = REPO / "android/app/src/main/res/drawable-nodpi"
# The cut square at its own size: no upscaling.
SIZE = 288
# The art sits in the middle of a 512 px canvas: the same square is cut from every file, so the medal fills its place.
CROP = (112, 112, 400, 400)
# Art with no line in the app: Karaj line 1 is not open.
UNUSED = {"karaj_1.png"}


def inside(box: tuple[int, int, int, int]) -> bool:
    return box[0] >= CROP[0] and box[1] >= CROP[1] and box[2] <= CROP[2] and box[3] <= CROP[3]


def main() -> None:
    written = 0
    for folder, suffix in (("Unlocked", ""), ("Locked", "_locked")):
        files = {f.name: f for f in (SOURCE / folder).glob("*.png")}
        files.update({f.name: f for f in (OVERRIDES / folder).glob("*.png")})
        for name, file in sorted(files.items()):
            if name in UNUSED:
                continue
            image = Image.open(file).convert("RGBA")
            assert inside(image.getbbox()), f"{file} draws outside the cut square"
            image = image.crop(CROP).resize((SIZE, SIZE), Image.LANCZOS)
            image.save(TARGET / f"line_medal_{Path(name).stem}{suffix}.webp", "WEBP", quality=90, method=6)
            written += 1
    print(f"{written} medals -> {TARGET}")


if __name__ == "__main__":
    main()
