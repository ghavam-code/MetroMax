"""Builds docs/proposals/access-roles.html: the app's sections and actions as a clustered graph, coloured by
the lowest role that may use them. The roles and the feature list are READ FROM THE KOTLIN SOURCE
(profile/AccessPolicy.kt), so the graph can never disagree with the app.

  python tools/gen_access_html.py
"""

import html
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
POLICY = ROOT / "android/app/src/main/java/ir/metromax/profile/AccessPolicy.kt"
OUT = ROOT / "docs/proposals/access-roles.html"

LEVELS = ["NONE", "PRO", "KYC1", "KYC2", "KYC3", "PRO_KYC1"]
LEVEL_FA = {
    "NONE": "رایگان",
    "PRO": "فقط اشتراک",
    "KYC1": "احراز ۱",
    "KYC2": "احراز ۲",
    "KYC3": "احراز ۳",
    "PRO_KYC1": "اشتراک + احراز ۱",
}
LEVEL_HOW = {
    "NONE": "بدون اشتراک و بدون احراز هویت",
    "PRO": "اشتراک پرو (احراز هویت لازم نیست)",
    "KYC1": "تأیید موبایل با کد پیامکی + تطبیق کد ملی (شاهکار)؛ اشتراک لازم نیست",
    "KYC2": "احراز ۱ + تصویر کارت ملی (دست‌فروش)",
    "KYC3": "احراز ۲ + تصویر جواز کسب (فروشگاه)",
    "PRO_KYC1": "هم اشتراک پرو و هم احراز ۱",
}
# (Pro, verification level) of each need: a person meets a need when they have at least both.
NEED = {"NONE": (False, 0), "PRO": (True, 0), "KYC1": (False, 1), "KYC2": (False, 2), "KYC3": (False, 3), "PRO_KYC1": (True, 1)}
# The table's columns: what a person has.
HOLDERS = [("بدون هیچ", False, 0), ("فقط اشتراک", True, 0), ("فقط احراز ۱", False, 1), ("اشتراک + احراز ۱", True, 1),
           ("احراز ۲", False, 2), ("احراز ۳", False, 3)]


def meets(pro: bool, kyc: int, need: str) -> bool:
    np, nk = NEED[need]
    return (pro or not np) and kyc >= nk


GROUP_FA = {
    "RIDE": "سفر",
    "CITY": "شهر و ایستگاه‌ها",
    "PEOPLE": "مسافران",
    "MISSIONS": "ماموریت‌ها",
    "SELLERS": "فروشندگان",
    "APP": "برنامه",
}
FEATURE_FA = {
    "LIVE": "زنده (تشخیص ایستگاه و مبدأ)", "TRIP": "مسیریابی", "TRIP_TRACKING": "دنبال‌کردن سفر (هشدار مقصد و تعویض خط)", "LIVE_TRAINS": "حرکت زندهٔ همهٔ قطارها",
    "FAVOURITE_TRIPS": "سفرهای منتخب", "TRAVEL_ANALYSIS": "آنالیز سفرهای من", "RANKED": "رقابت واقعی، امتیاز و جایزه",
    "GUIDE": "معرفی ایستگاه‌ها", "SHOPS": "دیدن فروشگاه‌ها", "SHOP_DISCOUNT_BADGE": "دیدن تخفیف کیف پول",
    "PROFILE": "پروفایل", "INBOX": "اعلان‌ها", "COMPETITION": "رقابت قهرمانان", "CHAT_VIEW": "دیدن گفتگو", "CHAT_SEND": "شرکت در گفتگو", "GAMES_VIEW": "دیدن بازی", "GAMES_PLAY": "شرکت در بازی",
    "PRO_AVATARS": "آواتارهای ویژه", "WALLET": "کیف پول", "WALLET_PAY": "پرداخت با کیف پول",
    "INVITE_FRIENDS": "دعوت دوستان",
    "MISSIONS": "صفحهٔ ماموریت‌ها", "MISSION_CHAT": "ماموریت: پیام در گفتگو", "MISSION_GAME": "ماموریت: بازی",
    "MISSION_WALLET_PAY": "ماموریت: پرداخت با کیف پول", "MISSION_INVITE_SELLER": "ماموریت: دعوت فروشنده",
    "MISSION_REPORT_SHOP": "ماموریت: گزارش فروشگاه ثبت‌نشده",
    "REGISTER_VENDOR": "ثبت‌نام دست‌فروش", "VENDOR_DISCOUNT": "تخفیف دست‌فروش",
    "REGISTER_SHOP": "ثبت‌نام فروشگاه", "SHOP_DISCOUNT": "تخفیف فروشگاه",
    "SURVEY": "ثبت داده", "FEEDBACK": "پیشنهادها", "SETTINGS": "تنظیمات",
}
# Apart from the needs: the person who visits and approves.
ADMIN_NODES = [
    ("ADMIN_VENDOR", "تأیید حضوریِ دست‌فروش"),
    ("ADMIN_SHOP", "تأیید حضوریِ فروشگاه"),
    ("ADMIN_REPORT", "بررسی گزارش فروشگاه جدید"),
]
EDGES = [  # (feature, admin node, label)
    ("REGISTER_VENDOR", "ADMIN_VENDOR"),
    ("REGISTER_SHOP", "ADMIN_SHOP"),
    ("MISSION_INVITE_SELLER", "ADMIN_SHOP"),
    ("MISSION_REPORT_SHOP", "ADMIN_REPORT"),
]
# one colour per need (they are not one ladder any more)
RAMP = {"NONE": "#d9ead3", "PRO": "#f6d27a", "KYC1": "#8ebfe9", "KYC2": "#4f93d1", "KYC3": "#14416d", "PRO_KYC1": "#c27ba0"}
INK_ON = {"NONE": "#10243a", "PRO": "#10243a", "KYC1": "#10243a", "KYC2": "#ffffff", "KYC3": "#ffffff", "PRO_KYC1": "#ffffff"}

FA = str.maketrans("0123456789", "۰۱۲۳۴۵۶۷۸۹")
esc = html.escape


def parse():
    src = POLICY.read_text(encoding="utf-8")
    body = src[src.index("enum class Feature"):src.index("object AccessPolicy")]
    feats = re.findall(r'^\s+([A-Z_0-9]+)\("([A-Z]+)",\s*([A-Z_0-9]+)\)', body, re.M)
    assert feats, "no features found in AccessPolicy.kt"
    for name, group, level in feats:
        assert level in LEVELS, level
        assert name in FEATURE_FA, f"add a Persian label for {name}"
        assert group in GROUP_FA, group
    return feats


def layout(feats):
    clusters = {g: [(n, l) for n, gg, l in feats if gg == g] for g in GROUP_FA}
    cols = [["RIDE", "CITY", "APP"], ["PEOPLE", "MISSIONS"], ["SELLERS", "ADMIN"]]
    W, GAP, X0, ROW, HEAD, PAD = 300, 22, 20, 36, 34, 12
    pos, nodes, boxes = {}, {}, []
    for ci, col in enumerate(cols):
        y = 150
        for g in col:
            items = clusters[g] if g != "ADMIN" else [(n, "ADMIN") for n, _ in ADMIN_NODES]
            h = HEAD + len(items) * ROW + PAD
            x = X0 + ci * (W + GAP)
            boxes.append((g, x, y, W, h))
            for k, (n, l) in enumerate(items):
                nodes[n] = (x + 10, y + HEAD + k * ROW, W - 20, ROW - 6, l)
            y += h + GAP
    return boxes, nodes, X0, W, GAP


def svg(feats):
    boxes, nodes, X0, W, GAP = layout(feats)
    height = max(y + h for _, _, y, _, h in boxes) + 20
    width = X0 * 2 + 3 * W + 2 * GAP
    b = []
    # the ladder
    lw, lg = 178, 18
    lw = (width - 40 - 5 * lg) / 6
    lx0 = 20
    b.append(f'<text x="{width/2}" y="22" class="t h" text-anchor="middle">شرط‌ها: اشتراک و احراز هویت از هم جدا هستند</text>')
    for i, lv in enumerate(LEVELS):
        x = lx0 + i * (lw + lg)
        b.append(f'<rect x="{x}" y="36" width="{lw}" height="52" rx="12" style="fill:{RAMP[lv]}"/>')
        b.append(f'<text x="{x + lw/2}" y="68" class="t b" text-anchor="middle" style="fill:{INK_ON[lv]}">{esc(LEVEL_FA[lv])}</text>')
    b.append(f'<text x="{width/2}" y="112" class="t s" text-anchor="middle">مرحلهٔ ۱ = موبایل و شاهکار · مرحلهٔ ۲ = + کارت ملی (دست‌فروش) · مرحلهٔ ۳ = + جواز کسب (فروشگاه)</text>')
    b.append(f'<text x="{width/2}" y="134" class="t xs" text-anchor="middle">«ثبت‌نام» با نقش باز می‌شود، ولی نمایش و پرداخت فروشگاه یا دست‌فروش فقط پس از تأیید حضوری ادمین است (جدا از این شرط‌ها).</text>')
    for g, x, y, w, h in boxes:
        admin = g == "ADMIN"
        b.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="14" class="cluster{" admin" if admin else ""}"/>')
        b.append(f'<text x="{x + w - 14}" y="{y + 22}" class="t h" text-anchor="end">{esc("ادمین (تأیید حضوری)" if admin else GROUP_FA[g])}</text>')
    for n, (x, y, w, h, lv) in nodes.items():
        label = FEATURE_FA.get(n) or dict(ADMIN_NODES)[n]
        if lv == "ADMIN":
            b.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="9" class="node-admin"><title>{esc(label)}</title></rect>')
            b.append(f'<text x="{x + w - 10}" y="{y + h/2 + 4}" class="t s" text-anchor="end">{esc(label)}</text>')
        else:
            b.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="9" style="fill:{RAMP[lv]}"><title>{esc(label)}: {esc(LEVEL_FA[lv])} به بالا</title></rect>')
            b.append(f'<text x="{x + w - 10}" y="{y + h/2 + 4}" class="t s" text-anchor="end" style="fill:{INK_ON[lv]}">{esc(label)}</text>')
            b.append(f'<text x="{x + 10}" y="{y + h/2 + 4}" class="t xs" text-anchor="start" style="fill:{INK_ON[lv]}">{esc(LEVEL_FA[lv])}</text>')
    for a, z in EDGES:
        ax, ay, aw, ah, _ = nodes[a]
        zx, zy, zw, zh, _ = nodes[z]
        if abs(ax - zx) < 1:      # same column: round the left side
            p0, p1 = (ax, ay + ah / 2), (zx, zy + zh / 2)
            b.append(f'<path d="M{p0[0]} {p0[1]} C{p0[0] - 34} {p0[1]} {p1[0] - 34} {p1[1]} {p1[0]} {p1[1]}" class="edge" marker-end="url(#ah)"/>')
            continue
        if ax < zx:
            p0, p1 = (ax + aw, ay + ah / 2), (zx, zy + zh / 2)
        else:
            p0, p1 = (ax, ay + ah / 2), (zx + zw, zy + zh / 2)
        mx = (p0[0] + p1[0]) / 2
        b.append(f'<path d="M{p0[0]} {p0[1]} C{mx} {p0[1]} {mx} {p1[1]} {p1[0]} {p1[1]}" class="edge" marker-end="url(#ah)"/>')
    return width, height, "".join(b)


def table(feats):
    rows = []
    for g in GROUP_FA:
        rows.append(f'<tr class="grp"><td colspan="{len(HOLDERS) + 1}">{esc(GROUP_FA[g])}</td></tr>')
        for n, gg, lv in feats:
            if gg != g:
                continue
            cells = "".join(f'<td class="c">{"✓" if meets(p, k, lv) else "—"}</td>' for _, p, k in HOLDERS)
            rows.append(f'<tr><td>{esc(FEATURE_FA[n])}</td>{cells}</tr>')
    head = "".join(f'<th>{esc(name)}</th>' for name, _, _ in HOLDERS)
    return f'<table><thead><tr><th>بخش یا امکان</th>{head}</tr></thead><tbody>{"".join(rows)}</tbody></table>'


def main():
    feats = parse()
    w, h, body = svg(feats)
    counts = {l: sum(1 for _, _, lv in feats if lv == l) for l in LEVELS}
    steps = "".join(f'<li><b>{esc(LEVEL_FA[l])}</b>: {esc(LEVEL_HOW[l])}</li>' for l in LEVELS)
    page = f"""<!doctype html><html lang="fa" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>نقش‌ها و دسترسی‌ها</title>
<style>
:root{{--bg:#f7f7f4;--card:#fff;--ink:#1c1f26;--ink2:#4a5060;--line:#dcdde3;--cluster:#ffffff;--clusterline:#cfd3dc;--admin:#fff4d6;--adminline:#e0b84a}}
@media(prefers-color-scheme:dark){{:root{{--bg:#14161b;--card:#1d2027;--ink:#eceef3;--ink2:#b4b9c6;--line:#343845;--cluster:#1d2027;--clusterline:#3b4150;--admin:#3a3014;--adminline:#a88a2c}}}}
*{{box-sizing:border-box}}body{{margin:0;background:var(--bg);color:var(--ink);font:16px/1.85 "Vazirmatn","Segoe UI",Tahoma,sans-serif}}
main{{max-width:1100px;margin:0 auto;padding:24px 16px 80px}}h1{{font-size:26px;margin:6px 0}}h2{{font-size:20px;margin:34px 0 8px}}
.card{{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:12px 16px;margin:12px 0;overflow-x:auto}}
svg{{display:block;width:100%;min-width:900px;height:auto;direction:ltr}}
.t{{fill:var(--ink);font:13px Vazirmatn,Tahoma,sans-serif}}.t.h{{font-size:15px;font-weight:700}}.t.b{{font-size:15px;font-weight:700}}.t.s{{font-size:13px}}.t.xs{{font-size:11px;fill:var(--ink2)}}
.cluster{{fill:var(--cluster);stroke:var(--clusterline);stroke-width:1.5}}.cluster.admin{{fill:var(--admin);stroke:var(--adminline);stroke-dasharray:6 4}}
.node-admin{{fill:var(--admin);stroke:var(--adminline);stroke-width:1.2}}
.arrow,.edge{{stroke:var(--ink2);stroke-width:1.6;fill:none}}.edge{{stroke-dasharray:5 4;stroke:var(--adminline)}}
table{{width:100%;border-collapse:collapse;font-size:14px;min-width:760px}}th,td{{padding:6px 8px;border-bottom:1px solid var(--line);text-align:right}}td.c{{text-align:center}}th{{color:var(--ink2)}}tr.grp td{{font-weight:700;background:var(--bg)}}
ul{{margin:6px 0;padding-inline-start:22px}}small{{color:var(--ink2)}}
</style></head><body><main>
<h1>نقش‌ها و دسترسی‌ها</h1>
<p>پنج نقش داریم و هر بخش یا امکان از یک نقش به بالا باز است. رنگ هر کادر کمترین نقش لازم را نشان می‌دهد (روشن = برای همه، تیره = نیازمند احراز بیشتر).</p>
<div class="card"><ul>{steps}</ul></div>
<div class="card"><svg viewBox="0 0 {w} {h}" role="img" aria-label="گراف خوشه‌بندی‌شدهٔ دسترسی‌ها"><defs><marker id="ah" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse"><path d="M0 0L10 5L0 10z" fill="currentColor" style="color:var(--ink2)"/></marker></defs>{body}</svg></div>
<p><small>خط‌چین‌ها: ثبت‌نام (یا ماموریتی که به فروشندهٔ تازه می‌رسد) پس از ارسال، به ادمین می‌رسد که حضوری می‌رود و تأیید می‌کند. تا آن موقع فروشگاه یا دست‌فروش نه دیده می‌شود نه قابل پرداخت است.</small></p>
<h2>جدول کامل</h2>
<div class="card">{table(feats)}</div>
<p><small>تعداد بخش‌ها و امکانات برای هر نقش (کمترین نقش لازم): {" ، ".join(f"{LEVEL_FA[l]} {counts[l]}".translate(FA) for l in LEVELS)}. این صفحه از فایل AccessPolicy.kt ساخته می‌شود: tools/gen_access_html.py.</small></p>
</main></body></html>"""
    OUT.write_text(page, encoding="utf-8")
    print("written", OUT, len(feats), "features")


main()
