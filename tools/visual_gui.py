from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'src/main/resources/assets/forbidden_hex/textures'


def effects():
    for name in ('doom', 'sanity_restore', 'unnameable'):
        image = Image.new('RGBA', (18, 18))
        d = ImageDraw.Draw(image)
        if name == 'doom':
            d.polygon(((5, 3), (12, 3), (14, 6), (13, 10), (11, 12), (11, 15), (6, 15), (6, 12), (3, 9), (3, 6)), fill='#b4b09e')
            d.rectangle((5, 7, 7, 9), fill='#383637')
            d.rectangle((10, 7, 12, 9), fill='#383637')
            d.line((8, 10, 8, 12), fill='#716354')
            d.line((7, 14, 10, 14), fill='#5b4748')
            d.point((4, 3), fill='#9c5456')
        elif name == 'sanity_restore':
            d.arc((3, 3, 14, 14), 35, 325, fill='#87a294', width=2)
            d.polygon(((12, 1), (16, 5), (11, 6)), fill='#c7c19d')
            d.line((7, 13, 7, 7, 10, 4), fill='#c7c19d')
            d.polygon(((7, 7), (4, 4), (6, 4), (8, 6)), fill='#83aa83')
            d.polygon(((8, 10), (11, 6), (12, 7), (10, 10)), fill='#a7c19d')
        else:
            d.polygon(((1, 8), (5, 4), (12, 4), (16, 8), (12, 12), (5, 12)), outline='#9c799e')
            d.rectangle((7, 5, 10, 10), fill='#635878')
            d.line((8, 5, 8, 10), fill='#d8c7ba')
            d.line((2, 14, 6, 14, 8, 16, 12, 14, 16, 14), fill='#78658b')
            d.point((3, 2), fill='#a18f9c')
            d.point((14, 2), fill='#a18f9c')
        image.save(ASSETS / 'mob_effect' / (name + '.png'))


if __name__ == '__main__':
    effects()
    print('Authored three 18x18 effect icons.')
