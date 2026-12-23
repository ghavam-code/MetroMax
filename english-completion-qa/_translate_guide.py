"""Write English fields into the bundled station guide. Persian source text is left unchanged."""
from __future__ import annotations

import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
GUIDE = ROOT / "android/app/src/main/assets/guide/attractions.json"
STORIES = ROOT / "android/app/src/main/assets/guide/stories.json"
FAC_CSV = ROOT / "data/seed/station_facilities.csv"

ACCESS = {
    "کنار ایستگاه": "Next to the station",
    "نزدیک ایستگاه": "Near the station",
    "مجاور ایستگاه": "Beside the station",
    "چند قدمی ایستگاه": "A few steps from the station",
    "در خروجی ایستگاه": "At the station exit",
    "دسترسی مستقیم": "Direct access",
    "با تاکسی": "By taxi",
    "بی‌آرتی یا تاکسی": "By BRT or taxi",
    "تاکسی یا اتوبوس از پایانه مجاور": "Taxi or bus from the nearby terminal",
    "محوطه برج میلاد": "In the Milad Tower grounds",
    "مسیر اختصاصی از ایستگاه": "Dedicated path from the station",
    "نزدیک سردر باغ ملی": "Near the National Garden Gate",
    "۲ دقیقه پیاده": "2-minute walk",
    "۵ دقیقه پیاده": "5-minute walk",
    "۱۰ دقیقه پیاده": "10-minute walk",
    "۱۵ دقیقه پیاده": "15-minute walk",
    "۲۰ دقیقه پیاده": "20-minute walk",
    "۱۰ دقیقه با تاکسی": "10 minutes by taxi",
    "۱۵ دقیقه با تاکسی": "15 minutes by taxi",
    "۱۵ دقیقه با ون": "15 minutes by van",
    "۲۰ دقیقه با تاکسی": "20 minutes by taxi",
}

HOURS = {
    "از ساعت ۱۴": "From 14:00",
    "دوشنبه ۱۴ تا ۱۸، جمعه ۹ تا ۱۸": "Monday 14:00–18:00, Friday 09:00–18:00",
    "شبانه‌روزی": "Open 24 hours",
    "شنبه تا سه‌شنبه ۱۴ تا ۱۶:۳۰": "Saturday–Tuesday 14:00–16:30",
    "شنبه تا چهارشنبه ۹ تا ۱۴": "Saturday–Wednesday 09:00–14:00",
    "همه‌روزه": "Every day",
    "پنجشنبه ۱۰ تا ۱۶": "Thursday 10:00–16:00",
    "۱۰ تا ۱۶": "10:00–16:00",
    "۱۰ تا ۱۷": "10:00–17:00",
    "۱۰ تا ۲۰": "10:00–20:00",
    "۱۰ تا ۲۳": "10:00–23:00",
    "۱۰ تا ۲۴": "10:00–24:00",
    "۱۱ تا ۱۵": "11:00–15:00",
    "۱۶ تا ۱۹": "16:00–19:00",
    "۱۷ تا ۲۳": "17:00–23:00",
    "۶ تا ۲۴": "06:00–24:00",
    "۶:۱۵ تا ۰:۳۰": "06:15–00:30",
    "۷ تا ۲۲": "07:00–22:00",
    "۷ تا ۲۴": "07:00–24:00",
    "۸ تا ۱۶": "08:00–16:00",
    "۸ تا ۱۶:۳۰": "08:00–16:30",
    "۸ تا ۲۰": "08:00–20:00",
    "۸ تا ۲۱": "08:00–21:00",
    "۸ تا ۲۲": "08:00–22:00",
    "۸ تا ۲۴": "08:00–24:00",
    "۸:۳۰ تا ۱۶:۳۰": "08:30–16:30",
    "۹ تا ۱۵": "09:00–15:00",
    "۹ تا ۱۶": "09:00–16:00",
    "۹ تا ۱۷": "09:00–17:00",
    "۹ تا ۱۸": "09:00–18:00",
    "۹ تا ۱۹": "09:00–19:00",
    "۹ تا ۲۰:۱۵": "09:00–20:15",
    "۹ تا ۲۲": "09:00–22:00",
    "۹ تا ۲۳": "09:00–23:00",
    "۹ تا ۲۴": "09:00–24:00",
    "۹:۳۰ تا ۱۶ (جز شنبه)": "09:30–16:00 (except Saturday)",
}

NAMES = {
    "بازار سنتی تجریش": "Tajrish Traditional Bazaar",
    "امامزاده صالح": "Imamzadeh Saleh",
    "باغ فردوس": "Ferdows Garden",
    "کاخ سعدآباد": "Saadabad Palace",
    "کاخ نیاوران": "Niavaran Palace",
    "موزه دکتر حسابی": "Dr Hesabi Museum",
    "موزه موسیقی": "Music Museum",
    "پارک ملت": "Mellat Park",
    "باغ ایرانی": "Persian Garden",
    "دربند": "Darband",
    "بوستان قیطریه": "Qeytarieh Park",
    "امامزاده علی‌اکبر چیذر": "Imamzadeh Ali Akbar, Chizar",
    "پارک آب و آتش": "Water and Fire Park",
    "پل طبیعت": "Tabiat Bridge",
    "باغ کتاب تهران": "Tehran Book Garden",
    "بوستان طالقانی": "Taleghani Park",
    "مصلای امام خمینی": "Imam Khomeini Mosalla",
    "پارک هنرمندان": "Artists' Park",
    "خانه هنرمندان": "Iranian Artists Forum",
    "باغ‌موزه سفارت سابق آمریکا": "Former US Embassy Garden Museum",
    "پارک شهر": "Shahr Park",
    "موزه ارتباطات (پست و تلگراف)": "Communications Museum (Post and Telegraph)",
    "سردر باغ ملی": "National Garden Gate",
    "موزه سکه": "Coin Museum",
    "موزه جواهرات ملی": "National Jewellery Museum",
    "موزه عبرت": "Ebrat Museum",
    "بازار بزرگ تهران": "Grand Bazaar of Tehran",
    "کاخ گلستان": "Golestan Palace",
    "آرامگاه جوانمرد قصاب": "Tomb of Javanmard-e Ghassab",
    "عمارت مسعودیه": "Masudiyeh Mansion",
    "باغ نگارستان": "Negarestan Garden",
    "موزه هنرهای ملی": "National Arts Museum",
    "موزه مینیاتور": "Miniature Museum",
    "خانه تیمورتاش": "Teymourtash House",
    "موزه قرآن": "Quran Museum",
    "کاخ مرمر": "Marble Palace",
    "خانه‌موزه مقدم": "Moghadam House Museum",
    "موزه ملی ایران": "National Museum of Iran",
    "میدان تاریخی حسن‌آباد": "Historic Hassan Abad Square",
    "پارک سرخه‌حصار": "Sorkheh Hesar Park",
    "موزه رضا عباسی": "Reza Abbasi Museum",
    "پارک جنگلی لویزان": "Lavizan Forest Park",
    "عمارت عین‌الدوله": "Ain od-Dowleh Mansion",
    "میدان جهاد و کافه‌های مرکز شهر": "Jahad Square and downtown cafes",
    "موزه فرش": "Carpet Museum",
    "خیابان میرزای شیرازی": "Mirza-ye Shirazi Street",
    "آرامستان ظهیرالدوله": "Zahir od-Dowleh Cemetery",
    "مجموعه تم‌پارک‌های داراباد": "Darabad theme parks",
    "تئاتر شهر": "City Theatre",
    "پارک دانشجو": "Daneshju Park",
    "عمارت روبه‌رو": "Rubero Mansion",
    "میدان و برج آزادی": "Azadi Square and Tower",
    "موزه استاد معین": "Ostad Moin Museum",
    "پارک ارم": "Eram Park",
    "پارک جنگلی چیتگر": "Chitgar Forest Park",
    "دریاچه چیتگر (شهدای خلیج فارس)": "Chitgar Lake (Persian Gulf Martyrs)",
    "اُپارک (پارک آبی)": "O'Park (water park)",
    "مجتمع باملند": "Bamland Complex",
    "شهرک سینمایی غزالی": "Ghazali Cinema Town",
    "باغ گیاه‌شناسی ملی": "National Botanical Garden",
    "بوستان لاله": "Laleh Park",
    "موزه هنرهای معاصر": "Museum of Contemporary Art",
    "موزه فرش ایران": "Carpet Museum of Iran",
    "میدان ولیعصر و بلوار کشاورز": "Valiasr Square and Keshavarz Boulevard",
    "خانه‌موزه دکتر شریعتی": "Dr Shariati House Museum",
    "پل معلق نهج‌البلاغه": "Nahj ol-Balagheh suspension bridge",
    "پارک جنگلی توسکا": "Tuska Forest Park",
    "پارک آبی آزادگان": "Azadegan Water Park",
    "مجموعه فرهنگی بعثت": "Besat Cultural Complex",
    "بوستان وفا": "Vafa Park",
    "بوستان ولیعصر": "Valiasr Park",
    "موزه مدرس": "Modarres Museum",
    "پارک خیام": "Khayyam Park",
    "پارک ترافیک": "Traffic Park",
    "برج میلاد": "Milad Tower",
    "دلفیناریوم": "Dolphinarium",
    "سرزمین افسانه‌ها": "Land of Legends",
    "پارک پردیسان": "Pardisan Park",
    "پاساژهای غرب تهران": "West Tehran shopping centres",
    "بوستان گفتگو": "Goftegou Park",
    "موزه حیات‌وحش هفت‌چنار": "Haft Chenar Wildlife Museum",
    "اسناد و املاک کشور": "National Deeds and Properties",
    "ساختمان تلگرافخانه": "Telegraph House (historic site)",
    "گذر گردشگری باب همایون": "Bab Homayoun tourist passage",
    "ساختمان پلاسکو": "Plasco Building",
    "باغ لاله‌زار": "Lalehzar Garden (historic site)",
    "باغ‌موزه بانک مرکزی ایران": "Central Bank of Iran Garden Museum",
    "ساختمان پرچم": "Flag Building (historic site)",
    "دروازه شمیران": "Shemiran Gate",
    "کافه لقانطه": "Cafe Loghanteh",
    "باغ و عمارت نظامیه": "Nezamiyeh Garden and Mansion",
    "کافه شهرداری": "Municipal Cafe",
    "بنیاد شهید بهشتی": "Shahid Beheshti Foundation",
    "دروازه دوشان‌تپه": "Dushan Tappeh Gate",
    "کارخانه مسلسل‌سازی": "Machine-gun factory (historic site)",
    "محل سینما بلوار": "Site of Cinema Bolvar",
    "محل سینما عصر جدید": "Site of Cinema Asr-e Jadid",
    "اداره کل میراث فرهنگی استان تهران": "Tehran Province Cultural Heritage Office",
    "دروازه شاه عبدالعظیم": "Shah Abdol-Azim Gate",
    "سینما تمدن": "Cinema Tamadon",
    "محل دروازه دولاب": "Site of Dulab Gate",
    "محل پمپ بنزین ری": "Site of the Rey petrol station",
    "دروازه گمرک": "Gomrok Gate",
    "بنای هتل رزیدانس": "Residence Hotel building",
    "درمانگاه فرهنگیان": "Farhangian Clinic",
    "بیمارستان و درمانگاه سینا": "Sina Hospital and Clinic",
    "بیمارستان امام خمینی (ره)": "Imam Khomeini Hospital",
    "سفارت ترکیه": "Embassy of Turkey",
    "سفارت آلمان": "Embassy of Germany",
    "سفارت تایلند": "Embassy of Thailand",
    "سفارت رومانی": "Embassy of Romania",
    "کنسولگری روسیه": "Consulate of Russia",
    "سفارت ارمنستان": "Embassy of Armenia",
    "سفارت واتیکان": "Embassy of the Vatican",
    "سفارت روسیه": "Embassy of Russia",
    "سفارت انگلستان": "Embassy of the United Kingdom",
    "سفارت پاکستان": "Embassy of Pakistan",
    "تکیه درخونگاه": "Derkhungah Tekyeh",
    "سرای روشن": "Saray-e Roshan",
    "موزه لانه جاسوسی": "Former US Embassy Museum",
    "خانه ملک‌الشعرای بهار": "Malek osh-Sho'ara Bahar House",
    "بوستان هنرمندان": "Artists' Park",
    "موزه ملک": "Malek Museum",
    "موزه ایران باستان": "Iran Bastan Museum",
    "کلیسای سنت نیکولاس": "St Nicholas Church",
    "کلیسای سنت ماری": "St Mary Church",
    "ورزشگاه شهید شیرودی": "Shahid Shiroudi Stadium",
    "کاخ دادگستری": "Palace of Justice",
    "دانشگاه تهران": "University of Tehran",
    "دانشگاه صنعتی امیرکبیر": "Amirkabir University of Technology",
    "بیمارستان میلاد": "Milad Hospital",
    "بیمارستان فارابی": "Farabi Hospital",
    "بیمارستان طرفه": "Tarfeh Hospital",
    "بیمارستان پارس": "Pars Hospital",
}

DESCS = {
    "بازار سنتی تجریش": "An old covered bazaar in north Tehran for fruit, spices, household goods and a walk through the lanes.",
    "امامزاده صالح": "The well-known shrine of Tajrish, in the heart of the bazaar and a landmark of the neighbourhood.",
    "باغ فردوس": "A Qajar mansion with a garden and cafe; home of the Cinema Museum.",
    "کاخ سعدآباد": "A group of royal palaces and museums in a large garden on the Alborz slopes.",
    "کاخ نیاوران": "The Niavaran palace and garden, with museums and the Ahmad Shahi pavilion.",
    "موزه دکتر حسابی": "The house museum of Mahmoud Hessaby, a pioneer of physics in Iran.",
    "موزه موسیقی": "Iranian instruments and the history of music in Iran.",
    "پارک ملت": "One of the largest and best-known parks in north Tehran.",
    "باغ ایرانی": "A garden laid out in the pattern of historic Iranian gardens.",
    "دربند": "A mountain valley on the Alborz slopes for walking, restaurants and tea houses by the stream.",
    "بوستان قیطریه": "A large wooded park with a lake and walking paths.",
    "امامزاده علی‌اکبر چیذر": "A historic shrine in the Chizar neighbourhood.",
    "پارک آب و آتش": "A modern park of fountains and fire columns, popular for photos and evening visits.",
    "پل طبیعت": "Iran's largest pedestrian bridge, linking Taleghani Park and Water and Fire Park.",
    "باغ کتاب تهران": "A large cultural centre with bookshops, a cinema, a children's area and exhibitions.",
    "بوستان طالقانی": "A wide park with Alborz views, linked to Tabiat Bridge.",
    "مصلای امام خمینی": "A large religious complex that also hosts exhibitions, including the book fair.",
    "پارک هنرمندان": "A quiet park with galleries and a vegetarian restaurant.",
    "خانه هنرمندان": "A cultural centre with galleries, a performance hall and a cafe.",
    "باغ‌موزه سفارت سابق آمریکا": "The former United States embassy, now a museum.",
    "پارک شهر": "Tehran's oldest large park, with a lake and old trees.",
    "موزه ارتباطات (پست و تلگراف)": "The history of post, telegraph and telephone in Iran, in a historic building.",
    "سردر باغ ملی": "A landmark gate of the Qajar and early Pahlavi periods.",
    "موزه سکه": "The history of money and coins in Iran.",
    "موزه جواهرات ملی": "Iran's crown jewels, including the Daria-ye Noor diamond.",
    "موزه عبرت": "The historic Joint Committee prison, now a museum.",
    "بازار بزرگ تهران": "The historic trading heart of Tehran, with old lanes, caravanserais and timchehs.",
    "کاخ گلستان": "Tehran's only UNESCO World Heritage site: a group of Qajar palaces.",
    "آرامگاه جوانمرد قصاب": "The tomb of a legendary champion of Rey.",
    "عمارت مسعودیه": "The Qajar mansion and garden of Mass'oud Mirza Zell-e Soltan.",
    "باغ نگارستان": "A historic Qajar garden with a museum and a quiet place for photos.",
    "موزه هنرهای ملی": "Iranian traditional arts: calligraphy, miniature, carpets and metalwork.",
    "موزه مینیاتور": "Miniature paintings by Iranian masters.",
    "خانه تیمورتاش": "The historic house of a court minister of the first Pahlavi period.",
    "موزه قرآن": "Rare and historic Quran manuscripts.",
    "کاخ مرمر": "An early Pahlavi stone palace with artistic decoration.",
    "خانه‌موزه مقدم": "A Qajar house with tiles and historic objects from the Moghadam family collection.",
    "موزه ملی ایران": "Iran's largest archaeology museum, from prehistory to the Islamic period.",
    "میدان تاریخی حسن‌آباد": "An old square with domed buildings and symmetrical architecture.",
    "پارک سرخه‌حصار": "A large forest park in east Tehran.",
    "موزه رضا عباسی": "Iranian art from before Islam to the Qajar period.",
    "پارک جنگلی لویزان": "A large forest park in north-east Tehran with walking trails.",
    "عمارت عین‌الدوله": "A historic Qajar mansion in east Tehran.",
    "میدان جهاد و کافه‌های مرکز شهر": "A lively area of cinemas and cafes for a walk.",
    "موزه فرش": "Fine Iranian carpets from several centuries.",
    "خیابان میرزای شیرازی": "A street of old cafes, restaurants and traditional shops.",
    "آرامستان ظهیرالدوله": "The burial place of well-known Iranian artists, including Iraj Mirza and Bahar.",
    "مجموعه تم‌پارک‌های داراباد": "Family and educational theme parks, plus a meteorite museum and observatory.",
    "تئاتر شهر": "Iran's principal theatre complex, known for its round building.",
    "پارک دانشجو": "The park beside City Theatre, a meeting place for artists and students.",
    "عمارت روبه‌رو": "A cultural centre and cafe in a historic mansion.",
    "میدان و برج آزادی": "A symbol of Tehran; the tower has a museum and a view from the top.",
    "موزه استاد معین": "The house museum of Mohammad Moin, author of the Moin dictionary.",
    "پارک ارم": "An amusement park, zoo and lake in one family complex.",
    "پارک جنگلی چیتگر": "A large forest park in west Tehran for walking and cycling.",
    "دریاچه چیتگر (شهدای خلیج فارس)": "A large artificial lake for boats, cycling and picnics.",
    "اُپارک (پارک آبی)": "A large water park with slides and pools.",
    "مجتمع باملند": "A shopping and leisure complex beside Chitgar Lake.",
    "شهرک سینمایی غزالی": "Historic film and television sets used in Iranian productions.",
    "باغ گیاه‌شناسی ملی": "Iran's largest botanical garden, with plants from around the world.",
    "بوستان لاله": "A quiet central Tehran park with direct access from the station.",
    "موزه هنرهای معاصر": "One of the leading modern-art collections in the Middle East.",
    "موزه فرش ایران": "Historic Iranian carpets, shown in a building shaped like a loom.",
    "میدان ولیعصر و بلوار کشاورز": "Cinemas, cafes and the tree-lined Keshavarz Boulevard.",
    "خانه‌موزه دکتر شریعتی": "The house where Ali Shariati lived.",
    "پل معلق نهج‌البلاغه": "A suspension bridge in Nahj ol-Balagheh Park, with a city view.",
    "پارک جنگلی توسکا": "A forest park in south-east Tehran.",
    "پارک آبی آزادگان": "A family water park.",
    "مجموعه فرهنگی بعثت": "A cultural and sports complex in south Tehran.",
    "بوستان وفا": "A large neighbourhood park.",
    "بوستان ولیعصر": "A large park in south Tehran.",
    "موزه مدرس": "The house museum of Seyyed Hassan Modarres.",
    "پارک خیام": "An old neighbourhood park in east Tehran.",
    "پارک ترافیک": "A park where children learn traffic rules.",
    "برج میلاد": "Iran's tallest tower, with a revolving restaurant and viewing deck.",
    "دلفیناریوم": "Dolphin shows in the Milad Tower grounds.",
    "سرزمین افسانه‌ها": "A story-based family attraction inspired by Iranian legends.",
    "پارک پردیسان": "A nature park with a wildlife museum.",
    "پاساژهای غرب تهران": "Well-known shopping centres around Sanat Square.",
    "بوستان گفتگو": "A quiet, spacious park for walking and rest.",
    "موزه حیات‌وحش هفت‌چنار": "Taxidermy specimens of Iranian wildlife.",
    "اسناد و املاک کشور": "Named on the station poster's tourist label.",
    "ساختمان تلگرافخانه": "The poster marks this as a historic site that no longer stands.",
    "گذر گردشگری باب همایون": "Near Imam Khomeini Square.",
    "ساختمان پلاسکو": "Mentioned on the poster as a shopping centre.",
    "باغ لاله‌زار": "Named in the poster text; the same text says it no longer survives.",
    "باغ‌موزه بانک مرکزی ایران": "The poster marks this as under construction.",
    "ساختمان پرچم": "The poster marks this as a historic site that no longer stands.",
    "دروازه شمیران": "A Naseri-period gate, noted in the station's history.",
    "کافه لقانطه": "A historic cafe in the former Nezamiyeh garden, named on the poster.",
    "باغ و عمارت نظامیه": "The poster text says nothing of this complex remains.",
    "کافه شهرداری": "Stood where City Theatre is now; a historic note only.",
    "بنیاد شهید بهشتی": "Named on the station poster's tourist label.",
    "دروازه دوشان‌تپه": "The historic site of a gate in the Naseri city wall.",
    "کارخانه مسلسل‌سازی": "Noted in the station's history.",
    "محل سینما بلوار": "The poster marks this as a historic site that no longer stands.",
    "محل سینما عصر جدید": "The poster marks this as a historic site that no longer stands.",
    "اداره کل میراث فرهنگی استان تهران": "Named on the station poster's tourist label.",
    "دروازه شاه عبدالعظیم": "The poster marks this as a historic site that no longer stands.",
    "سینما تمدن": "The poster marks this as a historic site that no longer stands.",
    "محل دروازه دولاب": "A gate of the Safavid wall; the poster says the building no longer stands.",
    "محل پمپ بنزین ری": "The poster says the petrol station no longer stands.",
    "دروازه گمرک": "Noted in the history of the Naseri wall; the poster does not confirm a surviving building.",
    "بنای هتل رزیدانس": "The poster marks this as a historic site that no longer stands.",
    "درمانگاه فرهنگیان": "Shown on the poster with a clinic and pharmacy mark.",
    "بیمارستان و درمانگاه سینا": "Named in the poster text as a historic building.",
    "بیمارستان امام خمینی (ره)": "Shown on the poster map for access.",
}

PREFIX = [
    ("سفارت ", "Embassy of "),
    ("کنسولگری ", "Consulate of "),
    ("بیمارستان ", None),
    ("درمانگاه ", None),
    ("داروخانه ", None),
    ("دانشگاه ", None),
    ("موزه ", None),
    ("پارک جنگلی ", None),
    ("پارک ", None),
    ("بوستان ", None),
    ("کاخ ", None),
    ("بازار ", None),
    ("مسجد ", None),
    ("امامزاده ", None),
    ("خانه ", None),
    ("عمارت ", None),
    ("کلیسای ", None),
    ("فدراسیون ", None),
    ("شهرداری ", None),
    ("سرای محله ", None),
    ("ورزشگاه ", None),
]

SUFFIX = {
    "بیمارستان ": " Hospital",
    "درمانگاه ": " Clinic",
    "داروخانه ": " Pharmacy",
    "دانشگاه ": " University",
    "موزه ": " Museum",
    "پارک جنگلی ": " Forest Park",
    "پارک ": " Park",
    "بوستان ": " Park",
    "کاخ ": " Palace",
    "بازار ": " Bazaar",
    "مسجد ": " Mosque",
    "امامزاده ": "",
    "خانه ": " House",
    "عمارت ": " Mansion",
    "کلیسای ": " Church",
    "فدراسیون ": " Federation",
    "شهرداری ": " Municipality",
    "سرای محله ": " Neighbourhood House",
    "ورزشگاه ": " Stadium",
}

COUNTRY = {
    "ترکیه": "Turkey",
    "آلمان": "Germany",
    "تایلند": "Thailand",
    "رومانی": "Romania",
    "روسیه": "Russia",
    "ارمنستان": "Armenia",
    "واتیکان": "the Vatican",
    "انگلستان": "the United Kingdom",
    "پاکستان": "Pakistan",
}

CHAR = {
    "ا": "a", "آ": "a", "أ": "a", "إ": "e", "ب": "b", "پ": "p", "ت": "t", "ث": "s",
    "ج": "j", "چ": "ch", "ح": "h", "خ": "kh", "د": "d", "ذ": "z", "ر": "r", "ز": "z",
    "ژ": "zh", "س": "s", "ش": "sh", "ص": "s", "ض": "z", "ط": "t", "ظ": "z", "ع": "a",
    "غ": "gh", "ف": "f", "ق": "gh", "ک": "k", "ك": "k", "گ": "g", "ل": "l", "م": "m",
    "ن": "n", "و": "v", "ه": "h", "ة": "h", "ی": "i", "ي": "i", "ئ": "y", "ء": "",
    "ؤ": "o", " ": " ", "-": "-", "‌": " ", "(": " (", ")": ")", "،": ",",
}

DIGITS = str.maketrans("۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩", "01234567890123456789")


def latin_digits(text: str) -> str:
    return text.translate(DIGITS)


def transliterate(text: str) -> str:
    text = latin_digits(text).replace("‌", " ")
    out = []
    for ch in text:
        if ch in CHAR:
            out.append(CHAR[ch])
        elif ch.isascii():
            out.append(ch)
        else:
            out.append(" ")
    name = re.sub(r"\s+", " ", "".join(out)).strip(" -")
    return " ".join(part[:1].upper() + part[1:] for part in name.split())


def english_name(fa: str) -> str:
    if fa in NAMES:
        return NAMES[fa]
    for prefix, replacement in PREFIX:
        if fa.startswith(prefix):
            rest = fa[len(prefix):].strip()
            if replacement:
                return replacement + COUNTRY.get(rest, transliterate(rest))
            core = transliterate(rest)
            if prefix == "امامزاده ":
                return f"Imamzadeh {core}"
            return core + SUFFIX[prefix]
    return transliterate(fa)


def english_desc(fa: str, name: str) -> str:
    return DESCS.get(name, "")


def translate_facility(text: str) -> str:
    if text == "بیرون ایستگاه":
        return "Outside the station"
    if text == "داخل ایستگاه":
        return "Inside the station"
    # Keep the published location; convert digits and a few repeated phrases.
    t = latin_digits(text)
    replacements = [
        ("جنب ورودی شرقی", "beside the east entrance"),
        ("ورودی شمالی", "north entrance"),
        ("ورودی شرقی", "east entrance"),
        ("ورودی جنوبی", "south entrance"),
        ("ورودی اصلی", "main entrance"),
        ("محوطه ایستگاه", "station grounds"),
        ("داخل حیاط مترو", "inside the metro courtyard"),
        ("داخل حیاط ایستگاه", "inside the station courtyard"),
        ("جنب پایانه اتوبوسرانی", "beside the bus terminal"),
        ("متر بالاتر از ورودی ایستگاه", "metres above the station entrance"),
        ("متر فاصله", "metres away"),
        ("داخل ایستگاه", "inside the station"),
        ("بیرون ایستگاه", "outside the station"),
        ("سرویس بهداشتی عمومی", "public toilet"),
        ("سرویس بهداشتی", "toilet"),
    ]
    for fa, en in replacements:
        t = t.replace(fa, en)
    # If Persian letters remain, append a short English lead-in and keep the published detail.
    if re.search(r"[\u0600-\u06FF]", t):
        return "Published location: " + latin_digits(text)
    return t


STORIES_EN = {
    130: {
        "nEn": "Tehran Milad Tower",
        "whereEn": "The station is in District 2, in Kuy-e Nasr, and can also be reached from Shahrak-e Qods. It lies between Chamran and Sheikh Fazlollah Nuri highways. The Milad Tower cultural and leisure complex, Iran University of Medical Sciences and Milad Hospital are nearby.",
        "storyEn": "This area took shape in the 1970s. The northern hills of Gisha (Kuy-e Nasr) were mostly walking ground and sports fields. In the 1990s, after several Tehran sites were considered, this place was chosen for the country's tallest tower, then counted as the world's sixth-tallest telecommunications tower.",
    },
    136: {
        "nEn": "Helal Ahmar",
        "whereEn": "The station is in District 11, between the Helal Ahmar and Abbasi neighbourhoods, on Helal Ahmar Street, which runs from Razi Square to Navvab Safavi Highway. Razi Park is nearby.",
        "storyEn": "This land lay outside the Naseri wall. After the wall was removed the city reached here, and a gate named Gomrok, one of Tehran's western caravan gates, gave the neighbourhood its name. An area that had a poor reputation before the revolution later became Razi Park.",
    },
    68: {
        "nEn": "Mohammadiyeh Square",
        "whereEn": "The station is south-west of Tehran's Safavid wall and came inside the city in the Naseri period. It serves Sangelaj, the bazaar and Harandi, and is one of the main gates to Tehran Bazaar.",
        "storyEn": "The name Mohammadiyeh comes from a gate built in the reign of Mohammad Shah Qajar; remains of it still stand. Under Naser al-Din Shah a square here, called Pa-qapoq, was used for public punishment and later nicknamed E'dam. For a time the square was also called Khayyam, but for most of the last century it has been Mohammadiyeh.",
    },
    52: {
        "nEn": "Tajrish",
        "whereEn": "The station is in District 1, under Ghods Square, among Darband, Imamzadeh Qasem, Tajrish and Hekmat. Tajrish Square, the bazaar and Imamzadeh Saleh are beside it.",
        "storyEn": "Until the mid-1970s Tajrish in Shemiran lay outside Tehran and was a resort of Qajar and Pahlavi rulers. Ferdows Garden (now the Cinema Museum) and the Saadabad complex remain from that time. As the city grew, Tajrish Square and bridge became a well-remembered public outing, beside the bazaar and the shrines of Qasem and Saleh.",
    },
    66: {
        "nEn": "Panzdah-e Khordad",
        "whereEn": "The station is in the heart of historic Tehran, south-west of Golestan Palace, between the bazaar and Sangelaj, at Golubandak crossroads and the Panzdah-e Khordad pedestrian street, with access to Pamenar.",
        "storyEn": "This is one of Tehran's oldest quarters: Arg and Sabzeh Meydan, Golestan Palace and the main gate of the historic bazaar are here. The name Panzdah-e Khordad refers to the events of 1963 and the demonstrations in support of Imam Khomeini; Arg Square and the front of the bazaar were gathering places.",
    },
    64: {
        "nEn": "Taleghani",
        "whereEn": "The station is in District 6, between Iranshahr and Amjadiyeh, at the crossing of Shahid Mofatteh and Taleghani streets.",
        "storyEn": "This area lay outside the Naseri wall and became urban in the second Pahlavi period. Amjadiyeh, the first sports stadium, is north of the station. The former US embassy, taken over by students on 4 November 1979 and now a museum, and the Iranian Artists Forum in Artists' Park are nearby. Malek osh-Sho'ara Bahar Street to the east is named for the poet's house.",
    },
    58: {
        "nEn": "Shahid Haghani",
        "whereEn": "The station is in District 3, in the Abbasabad cultural and tourism area. Taleghani Park, the Sacred Defence Museum, the National Library, Book Garden and Tabiat Bridge can be reached from here.",
        "storyEn": "Until the mid-1970s this land lay outside Tehran. In the second Pahlavi period it was planned for government offices; after the revolution leisure, cultural and scientific uses grew here, and it is now one of the capital's visitor areas.",
    },
    65: {
        "nEn": "Saadi",
        "whereEn": "The station is at the crossing of Saadi and Jomhuri streets, between Baharestan and Ferdowsi. Saadi Street was once called Darvazeh Dowlat and Bagh-e Vahsh, and Jomhuri was Shahabad.",
        "storyEn": "To the south-west was the large Lalehzar garden, part of which Naser al-Din Shah used for a time as a zoo; only the street name remains. Late in the Qajar period Mokhber od-Dowleh Square formed at the station site and is still known by that name after later renaming and conversion to a crossroads.",
    },
    67: {
        "nEn": "Khayyam",
        "whereEn": "The station is in the heart of historic Tehran. Khayyam Street was laid out in the Pahlavi period and separated the bazaar from Sangelaj.",
        "storyEn": "Imamzadeh Seyyed Nasir od-Din, one of Tehran's oldest shrines, with a history reaching the Safavid period, is nearby. The Iran Carpet Bazaar building, more than fifty years old and inspired by carpet patterns, is close to the station. Khayyam station itself has a small museum of carpet art.",
    },
    26: {
        "nEn": "Darvazeh Shemiran",
        "whereEn": "The station is on the east side of Ibn Sina Street and Ibn Sina Square, between Darvazeh Shemiran and Baharestan. It once lay outside the Safavid wall.",
        "storyEn": "The station is named after one of the twelve gates of Naseri Tehran. Buildings of Banu Fakhr od-Dowleh, a well-known woman of the late Qajar period, still stand nearby. A square where several streets met, nicknamed Che Konam Square, later took the name Ibn Sina.",
    },
    41: {
        "nEn": "Baharestan",
        "whereEn": "The station is a little above Baharestan Square, on the west side of Ibn Sina Street. The Islamic Consultative Assembly, the Ministry of Culture and Negarestan Garden are nearby.",
        "storyEn": "Fath-Ali Shah's great Negarestan Garden is one of the oldest remains here; a small part survives, and the National Arts Museum is in its pond house. Mirza Hossein Khan Sepahsalar built the Sepahsalar mosque and mansion, and Baharestan became the parliament. From the bombardment of the Majles to the nationalisation of oil, many events of modern history passed through this square.",
    },
    40: {
        "nEn": "Mellat",
        "whereEn": "The station is on Mellat Street at the Ekbtan crossing, inside the Naseri wall. Lalehzar, the car-parts bazaar, and Baharestan and Imam Khomeini squares are nearby.",
        "storyEn": "The historic Masudiyeh mansion north-east of the station was built for Mass'oud Mirza Zell-e Soltan, son of Naser al-Din Shah. To its east were the Nezamiyeh garden and mansion, of which nothing remains. Cafe Loghanteh in that garden is counted among Tehran's first cafes. Amir Kabir Street south of the station, once called Cheragh-e Gaz and Cheragh-e Bargh, is one of Tehran's first laid-out streets.",
    },
    23: {
        "nEn": "Teatr-e Shahr",
        "whereEn": "The station is on the boundary of Districts 6 and 11, under Valiasr Crossroads, where Lines 3 and 4 meet. It is one of Tehran's busiest stations.",
        "storyEn": "This area was at the north-west corner of the Naseri wall. The municipal cafe, one of Tehran's first cafes, is remembered by older residents; City Theatre, a city landmark, was built in its place. The University of Tehran, Roudaki Hall and Vahdat Hall can also be reached from this station.",
    },
    93: {
        "nEn": "Moniriyeh",
        "whereEn": "The station is in District 11 at Moniriyeh Square, midway along Valiasr Street. The square is now a centre for sports goods and a meeting place for athletes.",
        "storyEn": "This land was first part of Sangelaj and gradually became one of Tehran's well-to-do neighbourhoods. The name comes from Monir os-Saltaneh, mother of Kamran Mirza, son of Naser al-Din Shah. Minaei House (Valiasr Street Museum), a Qajar house, is near the station.",
    },
    38: {
        "nEn": "Hassan Abad",
        "whereEn": "The station is at the crossing of Imam Khomeini, Hafez and Vahdat-e Eslami streets and serves Sheikh Hadi, Ferdowsi, Sangelaj and Moniriyeh.",
        "storyEn": "This was once part of Mostowfi ol-Mamalek's estate and was called Hassan Abad. At times the square was also named Malek ol-Motekallemin, 31 Shahrivar, and Hasht Gonbad because of its matching domes. Sina Hospital, Tehran's oldest hospital, and Shahr Park are nearby.",
    },
    39: {
        "nEn": "Imam Khomeini",
        "whereEn": "The station is in the heart of Tehran under Imam Khomeini Square and has four entrances. In the Pahlavi period six streets met at this square.",
        "storyEn": "Before the revolution the square was called Tupkhaneh and Sepah, and in the Qajar period it was one of the city's largest squares: first a military ground north of the royal palace, then a civic space. Executions and gatherings of the Constitutional period, festivals and fireworks, and the first office buildings on two sides of the square are part of its memory.",
    },
    24: {
        "nEn": "Ferdowsi",
        "whereEn": "The station is under Ferdowsi Square on Enqelab Street, where Ferdowsi and Shahid Qarani streets arrive.",
        "storyEn": "Until the middle of the Pahlavi period this was Tehran's northern edge. After the wall was removed a square was made at the crossing and named for Ferdowsi, Iran's great poet. The street that ran north from Tupkhaneh, once called Bagh-e Ilchi, became important early because of the embassies and later took the name Ferdowsi.",
    },
    114: {
        "nEn": "Laleh Park",
        "whereEn": "The station is in District 6, on the north side of Keshavarz Boulevard. Laleh Park, the Museum of Contemporary Art and the University of Tehran are nearby.",
        "storyEn": "These lands lay outside the Naseri wall and belonged to Mostowfi ol-Mamalek, a Qajar statesman. Jalaliyeh racecourse, used for army parades, stood here; part became the University of Tehran and part Laleh Park. The thousand-bed hospital, now Imam Khomeini Hospital, one of Tehran's first modern hospitals, is near the station.",
    },
    113: {
        "nEn": "Kargar",
        "whereEn": "The station is in District 6, in the Dr Fatemi neighbourhood, on North Kargar Street above Fatemi Street. Laleh Park, the Carpet Museum, the Museum of Contemporary Art and Dr Hesabi's house museum are nearby.",
        "storyEn": "",
    },
    27: {
        "nEn": "Shohada Square",
        "whereEn": "The station is in east old Tehran, under Shohada Square, where Hefdah-e Shahrivar, Mojahedin-e Eslam and Piroozi streets meet.",
        "storyEn": "In the Qajar period one of Tehran's twelve gates, Dushan Tappeh, stood here. In the Pahlavi period the electricity office, the machine-gun factory and Dushan Tappeh airfield grew on this side. Zhaleh Square saw protesters killed on 8 September 1978 and was renamed Shohada Square after the revolution.",
    },
    137: {
        "nEn": "Molavi",
        "whereEn": "The station is south of the Safavid wall, near Abdol-Azim Gate, on Molavi Street which followed that wall. It is one of the main entrances to the Grand Bazaar.",
        "storyEn": "The Grand Bazaar, busy since the Safavid period, is north of the station. Under Naser al-Din Shah, Amin os-Soltan Square, a fruit and vegetable market, formed to the south. The shrine of Sar-e Qabr-e Agha still stands; the mother-and-child clinic of that time is now Shahid Akbarabadi Hospital.",
    },
    138: {
        "nEn": "Ghiyam Square",
        "whereEn": "The station is south-east of the Safavid wall, at the crossing of Molavi and Rey streets. Sirus (Chaleh Meydan), Imamzadeh Yahya with its old plane tree, Kowsar and Harandi are nearby.",
        "storyEn": "The steam-train station built under Naser al-Din Shah, counted as Iran's oldest railway station, still stands south of the square; Nayeb os-Saltaneh bazaar is to the north. Haj Abolfazl mosque-school was a gathering place on 5 June 1963, and after the revolution the square was named Ghiyam.",
    },
    115: {
        "nEn": "Maryam-e Moghaddas",
        "whereEn": "The station is in District 6, on the north side of Karim Khan Zand Street, among Sanaei, Behjatabad, Iranshahr and Valiasr.",
        "storyEn": "These lands lay outside the Naseri wall and belonged to Mostowfi ol-Mamalek. In the 1960s and 1970s neighbourhoods such as Behjatabad and Sanaei grew here, many of them Armenian. Saint Sarkis Cathedral, one of Tehran's largest churches, faces the station; the Armenian community built it in the late 1960s to a design by Eugene Aftandilians.",
    },
}


def apply_guide() -> None:
    data = json.loads(GUIDE.read_text(encoding="utf-8"))
    missing_access, missing_hours, persian_names = [], [], []
    for place in data["places"]:
        place["nEn"] = english_name(place["n"])
        if re.search(r"[\u0600-\u06FF]", place["nEn"]):
            persian_names.append(place["n"])
        desc = (place.get("d") or "").strip()
        if desc:
            place["dEn"] = english_desc(desc, place["n"]) or transliterate(desc)
        if place.get("a"):
            en = ACCESS.get(place["a"])
            if not en:
                missing_access.append(place["a"])
            else:
                place["aEn"] = en
        if place.get("h"):
            en = HOURS.get(place["h"])
            if not en:
                missing_hours.append(place["h"])
            else:
                place["hEn"] = en
    for facility in data.get("facilities", []):
        if facility.get("t"):
            facility["tEn"] = translate_facility(facility["t"])
    if missing_access or missing_hours or persian_names:
        raise SystemExit({"access": missing_access, "hours": missing_hours, "persian": persian_names[:20]})
    GUIDE.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print("places", len(data["places"]), "facilities", len(data.get("facilities", [])))


def apply_stories() -> None:
    data = json.loads(STORIES.read_text(encoding="utf-8"))
    missing = []
    for story in data["stories"]:
        en = STORIES_EN.get(story["s"])
        if not en:
            missing.append(story["s"])
            continue
        story.update(en)
    if missing:
        raise SystemExit(f"stories missing English: {missing}")
    STORIES.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("stories", len(data["stories"]))


def main() -> None:
    apply_guide()
    apply_stories()


if __name__ == "__main__":
    main()
