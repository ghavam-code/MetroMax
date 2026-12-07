"""The tour's pictures from the owner's logos (Dec 2026).

    python tools/tour_scenes_build.py "work/logo & baner/New folder/MetroMax-WebP-Lower-Layout"

Writes res/drawable-nodpi/scene_<id>.webp: the upper half of each picture, the landmarks without the train, for the
tour at the first start and in «درباره ما» (ui/intro/AppTour.kt, ui/about/AboutScreen.kt). The app's own logo stays
the plain train (the selectable logos were dropped, owner Dec 2026).
"""
import os
import sys

from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "android", "app", "src", "main", "res", "drawable-nodpi")
# file name in the owner's folder -> scene id (the first pages, the city page and the tour)
PICTURES = {
    "MetroMax-00-All-Cities": "all_cities",
    "01-MetroMax-Tehran-Azadi-Milad": "tehran_azadi",
    "02-MetroMax-Tehran-Tabiat-Bridge": "tehran_tabiat",
    "05-MetroMax-Isfahan-Si-o-se-pol": "isfahan_siosepol",
    "06-MetroMax-Isfahan-Naqsh-e-Jahan": "isfahan_naqsh",
    "07-MetroMax-Shiraz-Hafezieh": "shiraz_hafezieh",
    "10-MetroMax-Tabriz-Blue-Mosque": "tabriz_kabud",
    "11-MetroMax-Alborz-Karaj-Shah-Abbasi-Bridge": "karaj_bridge",
    "03-MetroMax-Mashhad-Imam-Reza-Shrine": "mashhad_shrine",
    "04-MetroMax-Mashhad-Koohsangi": "mashhad_koohsangi",
    "08-MetroMax-Shiraz-Karim-Khan-Citadel": "shiraz_arg",
    "09-MetroMax-Tabriz-El-Goli": "tabriz_elgoli",
    "12-MetroMax-Alborz-Hashtgerd-Mehestan-Metro": "hashtgerd_mehestan",
}
SCENE = (960, 480)


def main(folder: str) -> None:
    for name, ident in PICTURES.items():
        path = os.path.join(folder, name + ".webp")
        if not os.path.exists(path):
            sys.exit(f"missing: {path}")
        im = Image.open(path).convert("RGB")
        w, h = im.size
        # The landmarks fill the upper half; the train starts below it.
        im.crop((0, 0, w, h // 2)).resize(SCENE, Image.LANCZOS).save(os.path.join(OUT, f"scene_{ident}.webp"), quality=82, method=6)
        print(ident)


if __name__ == "__main__":
    main(sys.argv[1])
