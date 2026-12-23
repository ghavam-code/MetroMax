"""Fill empty/invalid English names in public seed CSVs. Does not change ids, coordinates or Persian names."""
from __future__ import annotations

import csv
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SEED = ROOT / "data" / "seed"

STATIONS = {
    # Karaj line 2 — Wikipedia / metro maps; names follow the product's Persian labels.
    204: "Chehel-o-Panj Metri Golshahr",
    205: "Mianjaddeh",
    206: "Dehghan Villa",
    207: "Rajaei Shahr",
    208: "Taleghani",
    209: "Mesbah Crossroads",
    210: "Imam Hossein Square",
    # Mashhad — MUROC / Wikipedia / published English maps.
    1001: "Hasheminejad Airport",
    1002: "Bustan-e Reyhaneh",
    1003: "Ghadir",
    1004: "Parvin Etesami",
    1005: "Hefdah-e Shahrivar",
    1006: "Basij",
    1007: "Imam Khomeini",
    1008: "Shariati",
    1009: "Ghaem",
    1010: "Taleghani",
    1011: "Felestin",
    1012: "Khayyam",
    1013: "Azadi",
    1014: "Mellat Park",
    1015: "Kowsar",
    1016: "Seyyed Razi",
    1017: "Danesh Amuz",
    1018: "Haft-e Tir",
    1019: "Sadaf",
    1020: "Sayyad Shirazi",
    1021: "Iqbal Lahouri",
    1022: "Namayeshgah",
    1023: "Kuhestan Park",
    1024: "Vakilabad",
    1025: "Shahid Fakouri",
    1026: "Shahid Kaveh",
    1027: "Kuhsangi",
    1028: "Alandasht",
    1029: "Saadi",
    1030: "Shohada",
    1031: "Rah Ahan",
    1032: "Shahid Mofatteh",
    1033: "Nabovat",
    1034: "Fajr",
    1035: "Velayat",
    1036: "Tabarsi",
    1037: "Bab ol-Javad",
    1038: "Imam Reza Passenger Terminal",
    # Isfahan — Wikipedia / published English maps; product Persian kept as the record.
    2001: "Defa-e Moqaddas",
    2002: "Kuy-e Imam",
    2003: "Kargar",
    2004: "Daneshgah",
    2005: "Azadi",
    2006: "Shariati",
    2007: "Si-o-se Pol",
    2008: "Enqelab",
    2009: "Imam Hossein",
    2010: "Takhti",
    2011: "Shohada",
    2012: "Shahid Bahonar",
    2013: "Shahid Chamran",
    2014: "Kaveh Terminal",
    2015: "Jaber",
    2016: "Shahid Alikhani",
    2017: "Shahid Mofatteh",
    2018: "Golestan Metro",
    2019: "Baharestan",
    2020: "Qods",
    # Shiraz — Wikipedia Line 1/2 lists; 3024 stays Edalat, matching the product name.
    3001: "Shahid Dastgheib",
    3002: "Shahid Doran",
    3003: "Forsat-e Shirazi",
    3004: "Janbazan",
    3005: "Ghadir",
    3006: "Razi",
    3007: "Fazilat",
    3008: "Kaveh",
    3009: "Valiasr",
    3010: "Vakil or-Roaya",
    3011: "Zandiyeh",
    3012: "Imam Hossein",
    3013: "Namazi",
    3014: "Shahid Avini",
    3015: "Shahid Motahari",
    3016: "Qasrodasht",
    3017: "Shahed",
    3018: "Mirza-ye Shirazi",
    3019: "Doctor Shariati",
    3020: "Ehsan",
    3021: "Amir Kabir",
    3022: "Rahmat",
    3023: "Dowlat",
    3024: "Edalat",
    3025: "Ghahramanan",
    # Tabriz — operator list / Wikipedia; 4003 is Golshahr in this product, not Imam Reza.
    4001: "El Goli",
    4002: "Sahand",
    4003: "Golshahr",
    4004: "Khayyam",
    4005: "29 Bahman",
    4006: "Ostad Shahriar",
    4007: "Daneshgah",
    4008: "Abresan",
    4009: "Qotb Square",
    4010: "Shahid Beheshti",
    4011: "Saat Square",
    4012: "Kohan Square",
    4013: "Garzan",
    4014: "Laleh",
    4015: "Imam Hossein Square",
    4016: "Shahid Bakeri",
    4017: "Nur",
}

# Tehran BRT: terminals use the published English terminal names; other stops follow
# Tehran metro English where the Persian name matches, otherwise standard transliteration.
BRT = {
    5001: "Azadi Terminal",
    5002: "Ostad Moein",
    5003: "Sharif University of Technology",
    5004: "Behboudi",
    5005: "Navvab",
    5006: "Doctor Gharib",
    5007: "Enqelab Square",
    5008: "University of Tehran",
    5009: "Valiasr Crossroads",
    5010: "Ferdowsi",
    5011: "Darvazeh Dowlat",
    5012: "Doctor Shariati (Shemiran Bend)",
    5013: "Pol-e Choobi",
    5014: "Imam Hossein Square",
    5015: "Montazeri",
    5016: "Bu Ali",
    5017: "Fath Naei",
    5018: "Forudgah",
    5019: "Sabalan",
    5020: "Vahidiyeh",
    5021: "Pol",
    5022: "Ayat",
    5023: "Abu Reyhan",
    5024: "Khaghani",
    5025: "Dariush",
    5026: "Tehranpars Crossroads",
    5027: "Hashemi",
    5028: "Shahid Bakhtiari",
    5029: "Shamshiri Square",
    5030: "Azari Junction",
    5031: "Quran Cultural Centre",
    5032: "Ghapan Junction",
    5033: "Imamzadeh Masum",
    5034: "Keshavarz",
    5035: "Abbasi",
    5036: "Razi Square",
    5037: "Valiasr",
    5038: "Vahdat-e Eslami",
    5039: "Khayyam",
    5040: "Mohammadiyeh Square",
    5041: "Saadat",
    5042: "Molavi Crossroads",
    5043: "Ghiyam Square",
    5044: "Shahid Mashhadi Rahim",
    5045: "Ziba",
    5046: "Khorasan Square",
    5047: "Mokhber",
    5048: "Amir Soleymani",
    5049: "Nafis",
    5050: "Baskul",
    5051: "Atabak",
    5052: "Petrol Station",
    5053: "Khavaran Cultural Centre",
    5054: "Khavaran Terminal",
    5055: "Basij",
    5056: "Rahmani",
    5057: "Valiasr",
    5058: "Ashuri",
    5059: "Bist Metri-ye Afsariyeh",
    5060: "Ahang",
    5061: "Rahimi",
    5062: "Mahallati",
    5063: "Ghasr-e Firuzeh",
    5064: "Aemmeh Athar",
    5065: "Piroozi",
    5066: "Emamat",
    5067: "Niru-ye Havaei",
    5068: "Telefonkhaneh",
    5069: "Nabovat",
    5070: "Sarsabz",
    5071: "South Elm-o Sanat Terminal",
    5072: "Shahid Afshar",
    5073: "Tabnak Petrol Station",
    5074: "Tehran International Exhibition",
    5075: "Ati Saz Towers",
    5076: "Modiriyat Bridge",
    5077: "Molla Sadra",
    5078: "Kuy-e Nasr",
    5079: "Bagher Khan",
    5080: "Towhid",
    5081: "Azadi",
    5082: "Jomhuri - Urumiyeh",
    5083: "Azarbaijan",
    5084: "Imam Khomeini",
    5085: "Komeyl",
    5086: "Safdari",
    5087: "Beryanak",
    5088: "Qazvin",
    5089: "Helal Ahmar",
    5090: "Robat Karim",
    5091: "Javadiyeh Bridge",
    5092: "Ghalishuyi",
    5093: "Bahman Square",
    5094: "Shahid Emami",
    5095: "Shahid Rajaei",
    5096: "South Terminal",
    5097: "Roghan-e Nabati",
    5098: "Beyhaghi Terminal",
    5099: "Mosalla-ye Imam Khomeini",
    5100: "Behesht-e Madaran",
    5101: "Seyyed Khandan",
    5102: "Ostad Hasan Bana",
    5103: "Esna Ashari",
    5104: "Kerman",
    5105: "Resalat Square",
    5106: "Ayat",
    5107: "Shahid Afshar Terminal",
    5108: "Amaniyeh",
    5109: "Elahiyeh",
    5110: "Africa",
    5111: "Dastur",
    5112: "Bahar",
    5113: "Gheytariyeh",
    5114: "Dibaji",
    5115: "Ekhtiariyeh",
    5116: "Shahid Rajaei Town",
    5117: "Nobonyad",
    5118: "Golchin",
    5119: "Araj",
    5120: "Ozgol",
    5121: "Mini City",
    5122: "Iran Khodro",
    5123: "Shahid Mahallati Town",
    5124: "Forests and Rangelands Organization",
    5125: "Ahl-e Beyt University",
    5126: "Abuzar",
    5127: "Kowsar",
    5128: "Shahid Mahallati Telecom Centre",
    5129: "Kuy-e Yas",
    5130: "Laleh Terminal",
    5131: "Tajrish Terminal Rah Ahan Square",
    5132: "Kazemi",
    5133: "Bagh-e Ferdows",
    5134: "Pesyan",
    5135: "Homayuni",
    5136: "Mahmudiyeh",
    5137: "Parkway",
    5138: "Amaniyeh",
    5139: "Khabarnegaran",
    5140: "Mellat Park",
    5141: "Niayesh",
    5142: "Zafar",
    5143: "Mirdamad",
    5144: "Vanak Square",
    5145: "Hemmat Bridge",
    5146: "Tavanir",
    5147: "Si-o-dovom",
    5148: "Abshar",
    5149: "Third Step",
    5150: "First Step",
    5151: "Shahid Beheshti",
    5152: "Shahid Motahari",
    5153: "Qods",
    5154: "Valiasr Square",
    5155: "Dameshgh",
    5156: "Taleghani",
    5157: "Enqelab",
    5158: "Jomhuri",
    5159: "Jami",
    5160: "Imam Khomeini",
    5161: "Moniriyeh",
    5162: "Farhang",
    5163: "Amir Bahador Bridge",
    5164: "Modarres",
    5165: "Maghz ol-Soltan",
    5166: "Molavi North",
    5167: "Delkhah",
    5168: "Mokhtari",
    5169: "Rah Ahan Square",
    5170: "Shush",
    5171: "Moein Terminal",
    5172: "Besat Park",
    5173: "Hefdah-e Shahrivar",
    5174: "Shahed Town",
    5175: "Shahid Borujerdi Town",
    5176: "Laleh Terminal",
    5177: "Kowsar",
    5178: "Ghaem",
    5179: "Shahid Mahallati Town South",
    5180: "Shahid Mahallati Town North",
    5181: "Mini City",
    5182: "Payam-e Nur",
    5183: "Oshan",
    5184: "Ozgol",
    5185: "Araj",
    5186: "Golshan",
    5187: "Lavizan",
    5188: "Shiyan",
    5189: "Shabanlu",
    5190: "Mobarak Abad",
    5191: "Majidiyeh",
    5192: "Farjam",
    5193: "Fadak East",
    5194: "Heydari",
    5195: "Sabalan",
    5196: "Akbarnezhad",
    5197: "Madani",
    5198: "Damavand",
    5199: "Safa",
    5200: "Piroozi",
    5201: "Niknam",
    5202: "Unknown Martyr",
    5203: "Rajabi Park",
    5204: "Shahid Mahallati",
    5205: "Dulab",
    5206: "Khavaran",
    5207: "Ebrahimi",
    5208: "Rezaei",
    5209: "Tuska",
    5210: "Shahid Borujerdi",
    5211: "Madan",
    5212: "Shahid Torab",
    5213: "Ghayuri",
    5214: "Deylaman",
    5215: "Passport Office",
    5216: "Namaz Square",
    5217: "Javanmard-e Ghassab Metro Terminal",
    5218: "Islamic Azad University Science and Research",
    5219: "Mokhaberat",
    5220: "Alvand",
    5221: "Ashrafi Esfahani",
    5222: "Taleghani",
    5223: "Shahid Abshenasan",
    5224: "Judicial Complex",
    5225: "Punak",
    5226: "Mokhberi",
    5227: "Tirajeh",
    5228: "Bagh-e Feyz",
    5229: "Marzdaran",
    5230: "Jameh Mosque",
    5231: "Water Organization",
    5232: "Sadeghiyeh",
    5233: "Janah",
    5234: "Azadi Square",
    5235: "Butan",
    5236: "Moshiri Clinic",
    5237: "Moallem Boulevard",
    5238: "Education Department",
    5239: "District 18 Municipality",
    5240: "District 18 Municipality",
    5241: "Pazhavand",
    5242: "Soruri",
    5243: "Nemat Abad Metro",
    5244: "Azadegan Metro",
}

ROUTE_FILES = [
    SEED / "karaj" / "routes.csv",
    SEED / "cities" / "mashhad" / "routes.csv",
    SEED / "cities" / "isfahan" / "routes.csv",
    SEED / "cities" / "shiraz" / "routes.csv",
    SEED / "cities" / "tabriz" / "routes.csv",
    SEED / "brt" / "routes.csv",
]
STATION_FILES = [
    SEED / "karaj" / "stations.csv",
    SEED / "cities" / "mashhad" / "stations.csv",
    SEED / "cities" / "isfahan" / "stations.csv",
    SEED / "cities" / "shiraz" / "stations.csv",
    SEED / "cities" / "tabriz" / "stations.csv",
    SEED / "brt" / "stations.csv",
]


def read_csv(path: Path) -> tuple[list[str], list[dict[str, str]]]:
    with path.open(encoding="utf-8-sig", newline="") as f:
        reader = csv.DictReader(f)
        return list(reader.fieldnames or []), list(reader)


def write_csv(path: Path, fields: list[str], rows: list[dict[str, str]]) -> None:
    with path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=fields, lineterminator="\n")
        writer.writeheader()
        writer.writerows(rows)


def fill_stations() -> dict[int, str]:
    names = {**STATIONS, **BRT}
    missing = []
    for path in STATION_FILES:
        fields, rows = read_csv(path)
        for row in rows:
            sid = int(row["id"])
            en = names.get(sid)
            if not en:
                missing.append((path.name, sid, row["name_fa"]))
                continue
            row["name_en"] = en
        write_csv(path, fields, rows)
    if missing:
        raise SystemExit(f"missing English names: {missing}")
    # Tehran names stay; return the full id -> English map including Tehran.
    _, tehran = read_csv(SEED / "stations.csv")
    for row in tehran:
        names[int(row["id"])] = row["name_en"]
    return names


def fill_routes(names: dict[int, str]) -> None:
    stops_files = {
        SEED / "karaj" / "routes.csv": SEED / "karaj" / "route_stops.csv",
        SEED / "cities" / "mashhad" / "routes.csv": SEED / "cities" / "mashhad" / "route_stops.csv",
        SEED / "cities" / "isfahan" / "routes.csv": SEED / "cities" / "isfahan" / "route_stops.csv",
        SEED / "cities" / "shiraz" / "routes.csv": SEED / "cities" / "shiraz" / "route_stops.csv",
        SEED / "cities" / "tabriz" / "routes.csv": SEED / "cities" / "tabriz" / "route_stops.csv",
        SEED / "brt" / "routes.csv": SEED / "brt" / "route_stops.csv",
    }
    for route_path, stops_path in stops_files.items():
        fields, routes = read_csv(route_path)
        _, stops = read_csv(stops_path)
        by_route: dict[str, list[tuple[int, int]]] = {}
        for stop in stops:
            by_route.setdefault(stop["route_id"], []).append((int(stop["seq"]), int(stop["station_id"])))
        for route in routes:
            seq = sorted(by_route.get(route["id"], []))
            if route["id"] == "karaj-2-r":
                route["name_en"] = "Karaj Line 2"
                continue
            if not seq:
                raise SystemExit(f"route without stops: {route['id']}")
            terminus = seq[-1][1]
            en = names.get(terminus)
            if not en:
                raise SystemExit(f"no English terminus for {route['id']} station {terminus}")
            route["name_en"] = f"towards {en}"
        write_csv(route_path, fields, routes)


def main() -> None:
    names = fill_stations()
    fill_routes(names)
    print(f"filled {len(STATIONS)} metro and {len(BRT)} BRT station names")


if __name__ == "__main__":
    main()
