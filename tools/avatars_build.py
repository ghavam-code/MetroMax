"""Downloads Fluent Emoji 3D images (MIT), writes WebP drawables and AvatarCatalog.kt.

Usage: python tools/avatars_build.py <fluent git tree json> <res/drawable-nodpi> <AvatarCatalog.kt>
(tree json: https://api.github.com/repos/microsoft/fluentui-emoji/git/trees/main?recursive=1)
"""
import io, json, os, sys, urllib.parse, urllib.request
from PIL import Image

tree_file, res_dir, kt_file = sys.argv[1:4]
tree = json.load(open(tree_file))['tree']
paths = [x['path'] for x in tree if x['path'].endswith('.png') and '/3D/' in x['path']]


def find(name, skin=None):
    m = [p for p in paths if p.split('/')[1] == name]
    if skin:
        s = [p for p in m if f'/{skin}/3D/' in p]
        if s:
            return s[0]
    d = [p for p in m if '/Default/3D/' in p]
    return (d or m)[0]


def fetch(path, out, size):
    url = 'https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/' + urllib.parse.quote(path)
    img = Image.open(io.BytesIO(urllib.request.urlopen(url, timeout=60).read())).convert('RGBA')
    img = img.resize((size, size), Image.LANCZOS)
    img.save(os.path.join(res_dir, out + '.webp'), 'WEBP', quality=88, method=6)


# (title, group, character, skin, emblem)
F, IR, WO, SP, WK, CR = 'FREE', 'IRAN', 'WORLD', 'SPORT', 'WORK', 'CREATURE'
A = [
    ('مسافر', F, 'Man', None, None),
    ('بانوی مسافر', F, 'Woman', None, None),
    # Shahnameh and Persian legend
    ('رستم دستان', IR, 'Man superhero', 'Medium-Dark', 'Leopard'),
    ('رخش', IR, 'Horse face', None, 'Fire'),
    ('آرش کمانگیر', IR, 'Man superhero', 'Medium', 'Bow and arrow'),
    ('کاوه آهنگر', IR, 'Factory worker', 'Medium', 'Hammer'),
    ('سیمرغ', IR, 'Eagle', None, 'Sparkles'),
    ('گردآفرید', IR, 'Woman superhero', 'Medium-Light', 'Crossed swords'),
    ('تهمینه', IR, 'Princess', 'Medium', 'Gem stone'),
    ('سهراب', IR, 'Prince', 'Medium-Light', 'Dagger'),
    ('اسفندیار رویین‌تن', IR, 'Man superhero', 'Light', 'Shield'),
    ('کوروش بزرگ', IR, 'Person with crown', 'Medium', 'Sun'),
    ('جمشید', IR, 'Person with crown', 'Light', 'Crystal ball'),
    ('فریدون', IR, 'Prince', 'Medium-Dark', 'Crossed swords'),
    ('کیخسرو', IR, 'Person with crown', 'Medium-Dark', 'Glowing star'),
    ('زال', IR, 'Man mage', 'Light', 'Feather'),
    ('رودابه', IR, 'Princess', 'Light', 'Rose'),
    ('منیژه', IR, 'Woman with headscarf', 'Medium', 'Tulip'),
    ('بیژن', IR, 'Man elf', 'Medium', 'Crescent moon'),
    ('گیو', IR, 'Guard', 'Medium-Dark', 'Horse'),
    ('پوریای ولی', IR, 'Person lifting weights', 'Medium', 'Military medal'),
    ('گرشاسب', IR, 'Man superhero', 'Dark', 'Dragon face'),
    ('ضحاک ماردوش', IR, 'Man supervillain', 'Medium', 'Snake'),
    ('دیو سپید', IR, 'Ogre', None, 'Cloud'),
    ('اژدهای هفت‌خوان', IR, 'Dragon', None, 'Fire'),
    ('هما', IR, 'Dove', None, 'Crown'),
    ('سام نریمان', IR, 'Man mage', 'Medium-Dark', 'Mountain'),
    ('گُردیه', IR, 'Woman superhero', 'Medium-Dark', 'Bow and arrow'),
    ('شیرین', IR, 'Princess', 'Medium-Dark', 'Sparkles'),
    ('فرهاد کوه‌کن', IR, 'Construction worker', 'Medium', 'Mountain'),
    ('مهر', IR, 'Woman mage', 'Medium', 'Sun'),
    ('آناهیتا', IR, 'Woman fairy', 'Light', 'Water wave'),
    # World archetypes (no trademarked characters)
    ('ابرقهرمان', WO, 'Man superhero', None, 'High voltage'),
    ('بانوی ابرقهرمان', WO, 'Woman superhero', None, 'High voltage'),
    ('ابرشرور', WO, 'Man supervillain', None, 'Comet'),
    ('بانوی ابرشرور', WO, 'Woman supervillain', None, 'Comet'),
    ('جادوگر', WO, 'Man mage', None, 'Magic wand'),
    ('بانوی جادوگر', WO, 'Woman mage', None, 'Magic wand'),
    ('غول چراغ', WO, 'Man genie', None, None),
    ('بانوی چراغ', WO, 'Woman genie', None, None),
    ('خون‌آشام', WO, 'Man vampire', None, 'Crescent moon'),
    ('کنتس خون‌آشام', WO, 'Woman vampire', None, 'Crescent moon'),
    ('الف جنگل', WO, 'Man elf', None, 'Bow and arrow'),
    ('بانوی الف', WO, 'Woman elf', None, 'Sparkles'),
    ('پری', WO, 'Woman fairy', None, 'Sparkles'),
    ('پری‌مرد', WO, 'Man fairy', None, 'Sparkles'),
    ('زامبی', WO, 'Man zombie', None, None),
    ('بانوی زامبی', WO, 'Woman zombie', None, None),
    ('نینجا', WO, 'Ninja', None, 'Dagger'),
    ('فضانورد', WO, 'Astronaut', None, 'Rocket'),
    ('فضانورد کهکشان', WO, 'Astronaut', 'Dark', 'Shooting star'),
    ('کارآگاه', WO, 'Detective', None, 'Key'),
    ('خلبان', WO, 'Pilot', None, 'Compass'),
    ('جنتلمن', WO, 'Person in tuxedo', None, 'Rose'),
    ('شعبده‌باز', WO, 'Person juggling', None, 'Magic wand'),
    ('ترول', WO, 'Troll', None, None),
    # Sport
    ('وزنه‌بردار', SP, 'Person lifting weights', 'Dark', 'Sports medal'),
    ('دونده', SP, 'Person running', None, 'High voltage'),
    ('شناگر', SP, 'Person swimming', None, 'Water wave'),
    ('دوچرخه‌سوار', SP, 'Person biking', None, None),
    ('کوهنورد', SP, 'Person climbing', None, 'Mountain'),
    ('اسکی‌باز', SP, 'Skier', None, None),
    ('شمشیرباز', SP, 'Person fencing', None, None),
    ('سوارکار', SP, 'Horse racing', None, None),
    ('موج‌سوار', SP, 'Person surfing', None, None),
    ('قایقران', SP, 'Person rowing boat', None, None),
    ('بسکتبالیست', SP, 'Person bouncing ball', None, None),
    ('واترپلوباز', SP, 'Person playing water polo', None, None),
    ('بوکسور', SP, 'Man', 'Medium-Dark', 'Boxing glove'),
    ('فوتبالیست', SP, 'Man', 'Medium', 'Soccer ball'),
    ('ژیمناست', SP, 'Person cartwheeling', None, None),
    ('قهرمان المپیک', SP, 'Woman', 'Medium', 'Sports medal'),
    # Everyday heroes
    ('آتش‌نشان', WK, 'Firefighter', None, 'Fire'),
    ('پلیس', WK, 'Police officer', None, 'Shield'),
    ('امدادگر', WK, 'Health worker', None, None),
    ('دانشمند', WK, 'Scientist', None, 'Crystal ball'),
    ('برنامه‌نویس', WK, 'Technologist', None, 'Gear'),
    ('هنرمند', WK, 'Artist', None, None),
    ('خواننده', WK, 'Singer', None, None),
    ('سرآشپز', WK, 'Cook', None, None),
    ('معلم', WK, 'Teacher', None, 'Scroll'),
    ('قاضی', WK, 'Judge', None, None),
    ('کشاورز', WK, 'Farmer', None, None),
    ('مکانیک', WK, 'Mechanic', None, 'Gear'),
    # Legendary creatures
    ('شیر', CR, 'Lion', None, 'Crown'),
    ('ببر', CR, 'Tiger face', None, None),
    ('پلنگ', CR, 'Leopard', None, None),
    ('گرگ', CR, 'Wolf', None, 'Crescent moon'),
    ('روباه', CR, 'Fox', None, None),
    ('عقاب', CR, 'Eagle', None, None),
    ('جغد', CR, 'Owl', None, 'Crescent moon'),
    ('تک‌شاخ', CR, 'Unicorn', None, 'Sparkles'),
    ('تی‌رکس', CR, 'T-rex', None, None),
    ('دایناسور', CR, 'Sauropod', None, None),
    ('ماموت', CR, 'Mammoth', None, None),
    ('کرگدن', CR, 'Rhinoceros', None, None),
    ('گوریل', CR, 'Gorilla', None, None),
    ('کوسه', CR, 'Shark', None, None),
    ('ربات', CR, 'Robot', None, 'High voltage'),
    ('بیگانه', CR, 'Alien', None, 'Shooting star'),
]
assert len(A) == 100, len(A)

# 10 rank tiers: one centerpiece each.
TIERS = ['3rd place medal', '2nd place medal', '1st place medal', 'Sports medal', 'Military medal',
         'Trophy', 'Gem stone', 'Crown', 'Comet', 'Glowing star']

for f in os.listdir(res_dir):
    if f.startswith(('av_', 'rank_', 'em_')):
        os.remove(os.path.join(res_dir, f))

chars, emblems = {}, {}
for title, group, char, skin, emblem in A:
    key = (char, skin)
    if key not in chars:
        chars[key] = f'avc_{len(chars) + 1:03d}'
        fetch(find(char, skin), chars[key], 192)
    if emblem and emblem not in emblems:
        emblems[emblem] = 'em_' + emblem.lower().replace(' ', '_').replace('-', '_')
        fetch(find(emblem), emblems[emblem], 96)
for i, name in enumerate(TIERS):
    fetch(find(name), f'tier_{i + 1:02d}', 160)

# Older PNGs: same images, smaller as WebP.
for f in os.listdir(res_dir):
    if f.endswith('.png'):
        p = os.path.join(res_dir, f)
        Image.open(p).convert('RGBA').resize((160, 160), Image.LANCZOS).save(p[:-4] + '.webp', 'WEBP', quality=88, method=6)
        os.remove(p)

lines = []
for i, (title, group, char, skin, emblem) in enumerate(A):
    em = f'R.drawable.{emblems[emblem]}' if emblem else '0'
    lines.append(f'        Avatar({i + 1}, "{title}", AvatarGroup.{group}, R.drawable.{chars[(char, skin)]}, {em}),')
tiers = ', '.join(f'R.drawable.tier_{i + 1:02d}' for i in range(len(TIERS)))
open(kt_file, 'w', encoding='utf-8').write(f'''package ir.metromax.profile

import ir.metromax.R

// Generated by tools/avatars_build.py: 100 avatars and the 10 rank tier images,
// Microsoft Fluent Emoji 3D (MIT). Edit the table there and regenerate.
internal object AvatarCatalog {{
    val all = listOf(
{chr(10).join(lines)}
    )

    val tierImages = intArrayOf({tiers})
}}
''')
print('characters', len(chars), 'emblems', len(emblems))
