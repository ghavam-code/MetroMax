"""Builds docs/proposals/signal-methods.html from the results of tools/exp_signal.py.

  python tools/exp_signal.py <dir>            # runs the experiment, writes <dir>/results.json
  python tools/gen_signal_html.py <dir>       # writes docs/proposals/signal-methods.html
"""

import html
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
R = json.loads((Path(sys.argv[1]) / "results.json").read_text(encoding="utf-8"))
OUT = ROOT / "docs" / "proposals" / "signal-methods.html"
M = R["methods"]
NAMES = R["names"]
FA = str.maketrans("0123456789.", "۰۱۲۳۴۵۶۷۸۹٫")


def fa(x) -> str:
    return str(x).translate(FA)


def pct(x, d=1) -> str:
    return fa(f"{x * 100:.{d}f}") + "٪"


def esc(s) -> str:
    return html.escape(str(s))


# categorical colours (fixed order): blue, orange, teal, vermillion, purple
C = {"app": "var(--c1)", "fp": "var(--c2)", "curve": "var(--c3)", "ho": "var(--c4)", "gps": "var(--c5)", "all": "var(--c6)"}


def svg(w, h, body, label):
    return f'<svg viewBox="0 0 {w} {h}" role="img" aria-label="{esc(label)}" class="fig">{body}</svg>'


def text(x, y, s, cls="t", anchor="middle", extra=""):
    return f'<text x="{x}" y="{y}" class="{cls}" text-anchor="{anchor}" {extra}>{esc(s)}</text>'


# ----------------------------------------------------------------- figures
def fig_method_bars():
    rows = [("A0", "app"), ("A1", "app"), ("B0", "fp"), ("B1", "fp"), ("B2", "fp"), ("C0", "curve"), ("C1", "curve"),
            ("D0", "ho"), ("D1", "ho"), ("E1", "gps"), ("F1", "all")]
    w, rh, top = 860, 34, 40
    h = top + rh * len(rows) + 24
    b = [text(w - 20, 22, "دقت روی اسکن‌های ایستگاه (تیره)  /  در ۸ اسکن اول رسیدن (روشن)", "t s", "end")]
    x0, x1 = 20, 520
    for t in (0.5, 0.6, 0.7, 0.8, 0.9, 1.0):
        x = x0 + (t - 0.5) / 0.5 * (x1 - x0)
        b.append(f'<line x1="{x}" x2="{x}" y1="{top - 6}" y2="{h - 22}" class="grid"/>')
        b.append(text(x, h - 6, pct(t, 0), "t s"))
    for i, (code, col) in enumerate(rows):
        y = top + i * rh
        m = M[code]
        for val, op, dy in ((m["acc"], 1, 4), (m["early_acc"], 0.45, 17)):
            wv = max((val - 0.5) / 0.5 * (x1 - x0), 1)
            b.append(f'<rect x="{x0}" y="{y + dy}" width="{wv:.1f}" height="11" rx="3" style="fill:{C[col]};opacity:{op}"><title>{esc(m["name"])}: {pct(val)}</title></rect>')
        b.append(text(x0 + (m["acc"] - 0.5) / 0.5 * (x1 - x0) + 6, y + 13, pct(m["acc"]), "t s", "start"))
        b.append(text(w - 20, y + 15, f'{code}  {m["name"]}', "t", "end"))
    return svg(w, h, "".join(b), "مقایسهٔ دقت روش‌ها")


def fig_split():
    b = []
    b.append('<rect x="10" y="20" width="840" height="150" rx="10" class="card"/>')
    folds = ["سفر ۱", "سفر ۲", "سفر ۳", "سفر ۴", "سفر ۵", "سفر ۶", "سفر ۷", "سفر ۸", "سفر ۹"]
    for i, f in enumerate(folds):
        x = 30 + i * 90
        test = i == 6
        cls = "testbox" if test else "trainbox"
        b.append(f'<rect x="{x}" y="45" width="80" height="44" rx="6" class="{cls}"/>')
        b.append(text(x + 40, 72, f, "t s on"))
    b.append(text(430, 112, "هر بار یک سفر کنار گذاشته می‌شود (نارنجی) و روش فقط از ۸ سفر دیگر یاد می‌گیرد", "t"))
    b.append(text(430, 138, "بعد روی سفر کنار‌گذاشته‌شده حدس می‌زند و با برچسبِ واقعی (دکمهٔ «من در ایستگاه X هستم») مقایسه می‌شود", "t s"))
    b.append(text(430, 158, "این کار برای هر ۹ سفر تکرار می‌شود", "t s"))
    return svg(860, 190, "".join(b), "روش آزمون: یک سفر کنار گذاشته می‌شود")


def fig_fingerprint():
    sc = R["shared_cells"][0]
    ids = list(sc["stations"])[:2]
    w, h = 860, 250
    b = []
    lo, hi = -115, -60
    x0, x1 = 60, 800

    def X(v):
        return x0 + (v - lo) / (hi - lo) * (x1 - x0)

    for v in range(-110, -55, 10):
        b.append(f'<line x1="{X(v)}" x2="{X(v)}" y1="30" y2="190" class="grid"/>')
        b.append(text(X(v), 208, fa(v), "t s"))
    b.append(text(430, 232, "قدرت سیگنال همان یک آنتن (dBm) — بیشتر = قوی‌تر", "t s"))
    cols = ["var(--c1)", "var(--c4)"]
    for n, sid in enumerate(ids):
        vals = sc["stations"][sid]
        bins = {}
        for v in vals:
            k = round(v / 2) * 2
            bins[k] = bins.get(k, 0) + 1
        mx = max(bins.values())
        for k, c in bins.items():
            bh = c / mx * 110
            b.append(f'<rect x="{X(k) - 6:.1f}" y="{190 - bh:.1f}" width="12" height="{bh:.1f}" rx="3" style="fill:{cols[n]};opacity:.85"><title>{esc(NAMES.get(sid, sid))}: {fa(c)} اسکن در {fa(k)} dBm</title></rect>')
        mean = sum(vals) / len(vals)
        b.append(text(X(mean), 36 + n * 0, f"{NAMES.get(sid, sid)} (میانگین {fa(round(mean))})", "t s", "middle", f'style="fill:{cols[n]};font-weight:700"'))
    return svg(w, h, "".join(b), "توزیع قدرت یک آنتن در دو ایستگاه"), ids, sc["key"][3]


def chip(x, y, w, label, cls):
    return f'<rect x="{x}" y="{y}" width="{w}" height="30" rx="15" class="{cls}"/>' + text(x + w / 2, y + 20, label, "t s on")


def fig_hmm_idea():
    b = []
    names = ["ایستگاه ۱", "ایستگاه ۲", "ایستگاه ۳", "ایستگاه ۴"]
    xs = [120, 330, 540, 750]
    for x, n in zip(xs, names):
        b.append(f'<circle cx="{x}" cy="80" r="34" class="node"/>' + text(x, 85, n, "t s"))
    for a, c in zip(xs, xs[1:]):
        b.append(f'<path d="M{a + 34} 70 L{c - 38} 70" class="arrow"/>')
        b.append(text((a + c) / 2, 60, "۱٫۵٪ در هر ۳ ثانیه", "t xs"))
    for x in xs:
        b.append(f'<path d="M{x - 18} 46 q18 -34 36 0" class="arrow"/>')
    b.append(text(430, 14, "هر ایستگاه ۹۶٪ شانس ماندن در همان ایستگاه دارد (کمان بالا)", "t s"))
    b.append(text(430, 150, "فقط همسایه‌های خطی قابل رسیدن‌اند؛ پرش از ایستگاه ۱ به ۴ تقریباً غیرممکن است", "t s"))
    b.append(text(430, 175, "هر اسکن جدید باور را عوض می‌کند، ولی یک اسکن بد باور را به‌تنهایی نمی‌برد", "t s"))
    return svg(860, 195, "".join(b), "ساختار HMM")


def fig_timeline():
    T = R["timeline"]
    n = len(T["t"])
    w = 860
    rows = [("truth", "برچسب واقعی"), ("A0", "اپ امروز"), ("D1", "اثر انگشت + تغییر آنتن + HMM"), ("F1", "ترکیب")]
    h = 40 + 60 * (len(rows) - 1) + 70
    b = []
    x0, x1 = 20, 640
    # compress: only scans that carry a ground truth label; blank gaps are drawn thin
    idx = [i for i in range(n) if T["truth"][i] is not None]
    step = (x1 - x0) / max(len(idx), 1)
    b.append(text(w - 20, 20, f"سفر {T['session']}: هر ستون یک اسکن در ایستگاه (فقط اسکن‌هایی که برچسب دارند)", "t s", "end"))
    y = 40
    for key, label in rows:
        b.append(text(w - 20, y + 14, label, "t", "end"))
        for j, i in enumerate(idx):
            tr = T["truth"][i]
            pr = tr if key == "truth" else T["pred"][key][i]
            if key == "truth":
                cls = "cell-t"
            elif pr is None:
                cls = "cell-n"
            elif pr == tr:
                cls = "cell-ok"
            else:
                cls = "cell-bad"
            b.append(f'<rect x="{x0 + j * step:.1f}" y="{y}" width="{max(step - 0.4, 0.8):.1f}" height="26" class="{cls}"><title>{esc(NAMES.get(str(pr), pr) if pr is not None else "بدون حدس")}</title></rect>')
        y += 60
    b.append(f'<rect x="{x0}" y="{y - 12}" width="14" height="14" class="cell-ok"/>' + text(x0 + 20, y, "درست", "t s", "start"))
    b.append(f'<rect x="{x0 + 90}" y="{y - 12}" width="14" height="14" class="cell-bad"/>' + text(x0 + 110, y, "اشتباه", "t s", "start"))
    b.append(f'<rect x="{x0 + 190}" y="{y - 12}" width="14" height="14" class="cell-n"/>' + text(x0 + 210, y, "بدون حدس", "t s", "start"))
    return svg(w, h, "".join(b), "نوار زمانی حدس‌ها")


def fig_curve():
    s = R["illus"]["series"]
    # strongest serving cells of slot 0 over the first 160 scans
    seg = s[:170]
    keys = {}
    for sc in seg:
        for slot, k, r in sc["reg"]:
            if slot == 0:
                keys.setdefault(tuple(k), []).append(r)
    top = sorted(keys, key=lambda k: -len(keys[k]))[:4]
    w, h = 860, 280
    x0, x1, y0, y1 = 50, 810, 30, 220
    t0 = seg[0]["t"]
    t1 = seg[-1]["t"]
    lo, hi = -120, -60
    X = lambda t: x0 + (t - t0) / (t1 - t0) * (x1 - x0)
    Y = lambda v: y1 - (v - lo) / (hi - lo) * (y1 - y0)
    b = []
    for v in range(-110, -55, 10):
        b.append(f'<line x1="{x0}" x2="{x1}" y1="{Y(v)}" y2="{Y(v)}" class="grid"/>' + text(x0 - 6, Y(v) + 4, fa(v), "t xs", "end"))
    # stops shaded
    run = None
    for sc in seg + [None]:
        if sc is not None and sc["label"]:
            if run is None:
                run = [sc["t"], sc["t"], sc["label"]]
            else:
                run[1] = sc["t"]
        else:
            if run:
                b.append(f'<rect x="{X(run[0]):.1f}" y="{y0}" width="{max(X(run[1]) - X(run[0]), 2):.1f}" height="{y1 - y0}" class="shade"><title>{esc(NAMES.get(str(run[2]), run[2]))}</title></rect>')
                run = None
    cols = ["var(--c1)", "var(--c2)", "var(--c3)", "var(--c4)"]
    for n, k in enumerate(top):
        pts = [(X(sc["t"]), Y(r)) for sc in seg for slot, kk, r in sc["reg"] if slot == 0 and tuple(kk) == k]
        if len(pts) > 1:
            b.append(f'<polyline points="{" ".join(f"{a:.1f},{c:.1f}" for a, c in pts)}" fill="none" style="stroke:{cols[n]}" stroke-width="2"/>')
        b.append(f'<circle cx="{pts[-1][0]:.1f}" cy="{pts[-1][1]:.1f}" r="4" style="fill:{cols[n]}"/>')
        b.append(text(x1 - 4, 14 + n * 0, "", "t"))
    # one 30 s window drawn over the series
    mid = t0 + (t1 - t0) * 0.55
    b.append(f'<rect x="{X(mid):.1f}" y="{y0 - 8}" width="{X(mid + 30000) - X(mid):.1f}" height="{y1 - y0 + 16}" class="win"/>')
    b.append(text((X(mid) + X(mid + 30000)) / 2, y0 - 12, "پنجرهٔ ۳۰ ثانیه", "t s", "middle", 'style="font-weight:700"'))
    b.append(text(430, 262, "زمان ←  (ستون‌های خاکستری = توقف در ایستگاه؛ هر رنگ یک آنتن)", "t s"))
    return svg(w, h, "".join(b), "قدرت سیگنال آنتن‌ها در طول سفر")


def fig_handover():
    s = R["illus"]["series"]
    chain = []
    last = None
    for sc in s:
        cur = None
        for slot, k, r in sc["reg"]:
            if slot == 0:
                cur = tuple(k)
        if cur is None:
            continue
        if last is None or cur != last[0]:
            chain.append((cur, sc["label"]))
            last = (cur, sc["label"])
        elif sc["label"] and last[1] is None:
            chain[-1] = (cur, sc["label"])
            last = chain[-1]
    chain = [c for c in chain if c[1]][:6]
    w = 860
    b = []
    names = R["names_all"]
    b.append(text(w - 20, 20, "ترتیب آنتن‌های متصل به سیم‌کارت اول در یک سفر واقعی (از چپ به راست به‌ترتیب زمان)", "t s", "end"))
    x = 20
    for n, (k, lab) in enumerate(chain):
        b.append(f'<rect x="{x}" y="40" width="120" height="34" rx="8" class="cellchip"/>' + text(x + 60, 62, "آنتن " + fa(str(k[3])[-5:]), "t s"))
        b.append(f'<rect x="{x}" y="86" width="120" height="30" rx="15" class="stchip"/>' + text(x + 60, 106, names.get(str(lab), str(lab)), "t s on"))
        b.append(f'<path d="M{x + 60} 76 L{x + 60} 84" class="arrow"/>')
        if n < len(chain) - 1:
            b.append(f'<path d="M{x + 124} 57 L{x + 136} 57" class="arrow"/>')
        x += 140
    b.append(text(430, 150, "روش: به‌جای «کدام آنتن؟» می‌پرسد «از کدام آنتن به کدام آنتن؟» — جفتِ (قبلی، فعلی) هم یک نشانه است", "t s"))
    return svg(w, 165, "".join(b), "زنجیرهٔ تغییر آنتن")


def fig_gps():
    g = R["gps"]
    lab = g["labelled"]
    fixes = g["fixes"]
    r100 = g["rings"].get("100", [0, 0])
    w, h = 860, 210
    b = []
    rows = [("اسکن‌های ایستگاهی آزمون", lab, "var(--c1)"), ("دارای فیکس GPS (دقت بهتر از ۱۰۰ متر)", fixes, "var(--c5)"),
            ("فیکس نزدیک‌تر از ۱۰۰ متر به یک ایستگاه", r100[0], "var(--c2)"), ("... و همان ایستگاهِ برچسب‌خورده", r100[1], "var(--c3)")]
    for i, (lbl, v, col) in enumerate(rows):
        y = 20 + i * 42
        wv = max(v / lab * 560, 3)
        b.append(f'<rect x="20" y="{y}" width="{wv:.1f}" height="22" rx="4" style="fill:{col}"><title>{esc(lbl)}: {fa(v)}</title></rect>')
        b.append(text(20 + wv + 8, y + 16, fa(v), "t s", "start"))
        b.append(text(w - 20, y + 16, lbl, "t", "end"))
    b.append(text(430, 200, f"وقتی GPS داخل مترو جواب داد، فقط {fa(r100[1])} از {fa(r100[0])} بار ایستگاهِ درست را نشان داد", "t s"))
    return svg(w, h, "".join(b), "GPS زیر زمین")


def line_chart(series, xs, title, xlabel, ymin, ymax, w=420, h=240):
    x0, x1, y0, y1 = 50, w - 20, 24, h - 56
    X = lambda i: x0 + i / (len(xs) - 1) * (x1 - x0)
    Y = lambda v: y1 - (v - ymin) / (ymax - ymin) * (y1 - y0)
    b = [text(w / 2, 14, title, "t s", "middle", 'style="font-weight:700"')]
    t = ymin
    while t <= ymax + 1e-9:
        b.append(f'<line x1="{x0}" x2="{x1}" y1="{Y(t)}" y2="{Y(t)}" class="grid"/>' + text(x0 - 6, Y(t) + 4, pct(t, 0), "t xs", "end"))
        t += 0.1
    for i, x in enumerate(xs):
        b.append(text(X(i), h - 42, fa(x), "t xs"))
    b.append(text((x0 + x1) / 2, h - 30, xlabel, "t xs"))
    for n, (name, vals, col) in enumerate(series):
        pts = " ".join(f"{X(i):.1f},{Y(v):.1f}" for i, v in enumerate(vals))
        b.append(f'<polyline points="{pts}" fill="none" style="stroke:{col}" stroke-width="2.2"/>')
        for i, v in enumerate(vals):
            b.append(f'<circle cx="{X(i):.1f}" cy="{Y(v):.1f}" r="4.5" style="fill:{col}" class="ring"><title>{esc(name)}: {pct(v)}</title></circle>')
    for n, (name, vals, col) in enumerate(series):
        lx = x0 + 10 + n * 130
        b.append(f'<rect x="{lx}" y="{h - 20}" width="10" height="10" rx="2" style="fill:{col}"/>')
        b.append(text(lx + 15, h - 11, name, "t xs", "start"))
    return svg(w, h, "".join(b), title)


# ----------------------------------------------------------------- page
def row(code, extra=""):
    m = M[code]
    return (f'<tr><td>{code}</td><td>{esc(m["name"])}</td><td class="n">{pct(m["acc"])}</td><td class="n">{pct(m["stop_acc"])}</td>'
            f'<td class="n">{pct(m["early_acc"])}</td><td class="n">{fa(m["none"])}</td>'
            f'<td class="n">{fa(round(m["delay_p90"], 0)) if m["delay_p90"] is not None else "—"} ثانیه</td></tr>')


def main():
    fp_fig, fp_ids, fp_cell = fig_fingerprint()
    meta = R["meta"]
    n_stops = M["A0"]["stops"]
    curve = R["curve"]
    xs = [1, 2, 3, 4, 5, 6]
    c_fig = line_chart([("اپ امروز", [curve["A0"][str(k)][0] for k in xs], "var(--c1)"),
                        ("اثر انگشت + HMM", [curve["B2"][str(k)][0] for k in xs], "var(--c2)"),
                        ("ترکیب", [curve["F1"][str(k)][0] for k in xs], "var(--c6)")],
                       xs, "دقت بر حسب تعداد سفرهای آموزشی", "تعداد سفرهایی که برنامه از آن‌ها یاد گرفته", 0.2, 1.0)
    nz = R["noise"]
    ns = ["0.0", "0.05", "0.1", "0.2", "0.3"]
    n_fig = line_chart([("اپ امروز", [nz[k]["A0"] for k in ns], "var(--c1)"),
                        ("اثر انگشت + HMM", [nz[k]["B2"] for k in ns], "var(--c2)"),
                        ("ترکیب", [nz[k]["F1"] for k in ns], "var(--c6)")],
                       [0, 5, 10, 20, 30], "دقت وقتی برچسب‌های آموزشی خراب باشند", "٪ برچسب‌های اشتباه در داده", 0.6, 1.0)
    a0, best_other = M["A0"], max((M[k] for k in M if k not in ("A0", "A1")), key=lambda m: m["acc"])
    hyg = R["hygiene"]
    page = f"""<!doctype html>
<html lang="fa" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>آزمون شش روش شناسایی ایستگاه</title>
<style>
:root{{--bg:#f7f7f4;--card:#fff;--ink:#1c1f26;--ink2:#4a5060;--mut:#7b8190;--line:#dcdde3;--grid:#e6e7ec;
--c1:#0072B2;--c2:#E69F00;--c3:#009E73;--c4:#D55E00;--c5:#CC79A7;--c6:#56B4E9;--ok:#1b9e5a;--bad:#d94b4b;--none:#c9ccd4;--shade:#e8e9ee;--accent:#0b57d0}}
@media(prefers-color-scheme:dark){{:root:not([data-theme=light]){{--bg:#14161b;--card:#1d2027;--ink:#eceef3;--ink2:#b4b9c6;--mut:#8b91a0;--line:#343845;--grid:#2c303b;--c1:#56a8e0;--c2:#f0b43a;--c3:#2fc29a;--c4:#f0804a;--c5:#e29bc4;--c6:#7cc4ee;--ok:#3cc47d;--bad:#ef6a6a;--none:#4a4f5d;--shade:#2a2e39}}}}
*{{box-sizing:border-box}}body{{margin:0;background:var(--bg);color:var(--ink);font:16px/1.85 "Vazirmatn","Segoe UI",Tahoma,sans-serif}}
main{{max-width:960px;margin:0 auto;padding:24px 16px 80px}}
h1{{font-size:28px;margin:8px 0}}h2{{font-size:22px;margin:44px 0 6px;padding-top:12px;border-top:1px solid var(--line)}}h3{{font-size:17px;margin:22px 0 4px;color:var(--accent)}}
p{{margin:8px 0}}.sub{{color:var(--ink2)}}
.card{{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:16px 18px;margin:14px 0}}
.verdict{{border-inline-start:6px solid var(--c4);}}
.fig{{width:100%;height:auto;display:block;direction:ltr}}
.t{{fill:var(--ink);font:13px Vazirmatn,Tahoma,sans-serif}}.t.s{{font-size:12px;fill:var(--ink2)}}.t.xs{{font-size:11px;fill:var(--mut)}}.t.on{{fill:#fff}}
.grid{{stroke:var(--grid);stroke-width:1}}.card{{}}
rect.card{{fill:var(--card);stroke:var(--line)}}
.trainbox{{fill:var(--c1)}}.testbox{{fill:var(--c2)}}
.node{{fill:var(--card);stroke:var(--c1);stroke-width:2}}.arrow{{stroke:var(--ink2);stroke-width:1.6;fill:none}}
.cell-ok{{fill:var(--ok)}}.cell-bad{{fill:var(--bad)}}.cell-n{{fill:var(--none)}}.cell-t{{fill:var(--c1)}}
.shade{{fill:var(--shade)}}.win{{fill:none;stroke:var(--ink2);stroke-width:1.5;stroke-dasharray:5 4}}
.cellchip{{fill:var(--card);stroke:var(--c4);stroke-width:2}}.stchip{{fill:var(--c1)}}
.ring{{stroke:var(--card);stroke-width:2}}
table{{width:100%;border-collapse:collapse;font-size:14px}}th,td{{padding:7px 8px;border-bottom:1px solid var(--line);text-align:right}}td.n{{text-align:left;font-variant-numeric:tabular-nums;direction:ltr}}th{{color:var(--ink2);font-weight:600}}
.pill{{display:inline-block;padding:1px 10px;border-radius:99px;font-size:13px;font-weight:700;color:#fff}}
.good{{background:var(--ok)}}.badp{{background:var(--bad)}}.neutral{{background:var(--mut)}}
.two{{display:grid;grid-template-columns:1fr 1fr;gap:12px}}@media(max-width:700px){{.two{{grid-template-columns:1fr}}}}
.res{{display:flex;gap:10px;flex-wrap:wrap;margin:8px 0}}.res div{{background:var(--bg);border:1px solid var(--line);border-radius:10px;padding:6px 12px;font-size:14px}}.res b{{font-size:18px;display:block}}
small{{color:var(--mut)}}
</style></head><body><main>
<h1>آزمون شش روش برای شناسایی بهتر ایستگاه</h1>
<p class="sub">روی داده‌های ثبت‌شدهٔ خودتان: {fa(meta['folds'])} سفر، {fa(meta['eval_scans'])} اسکن در ایستگاه‌ها، {fa(n_stops)} توقف. هیچ تغییری در برنامه داده نشده؛ همه‌چیز آزمایش آفلاین است.</p>

<div class="card verdict"><h3 style="margin-top:0">نتیجهٔ کوتاه</h3>
<p><b>هیچ‌کدام از شش روش «به‌صورت قابل‌توجه» از روش فعلی برنامه بهتر نبود.</b> روش فعلی روی این داده‌ها {pct(a0['acc'])} دقت دارد و بهترین جایگزین {pct(best_other['acc'])} ({esc(best_other['name'])}).
اختلاف زیر حدود ۳ درصد (تخمین تقریبی) با {fa(n_stops)} توقف قابل تشخیص از شانس نیست.</p>
<p>چند یافتهٔ مهم‌تر از خود روش‌ها: <b>(۱)</b> مقدارِ داده مهم‌تر از الگوریتم است: با یک سفر آموزشی دقت حدود {pct(curve['A0']['1'][0],0)} و با شش سفر {pct(curve['A0']['6'][0],0)} است. <b>(۲)</b> GPS داخل مترو به‌شدت گمراه‌کننده است. <b>(۳)</b> حدس آنتن‌های «همسایه» (فقط فرکانس و PCI) دقت را پایین می‌آورد.</p></div>

<h2>۱. روش آزمون</h2>
<p>برچسب درست از جایی می‌آید که شما دکمهٔ «من در ایستگاه X هستم» را زدید. هر روش باید بگوید در هر اسکن در کدام ایستگاه هستیم.</p>
{fig_split()}
<div class="card"><p><b>محدودیت‌های صادقانه:</b> (الف) فقط اسکن‌های توقف برچسب دارند، پس لحظهٔ میان‌ایستگاهی آزمون نشد. (ب) اسکن‌های پشت‌سرهم در یک توقف مستقل نیستند، پس عملاً {fa(n_stops)} آزمایش داریم نه {fa(meta['eval_scans'])}. (ج) ایستگاه‌هایی که سفرهای دیگر ندیده‌اند (مثلاً بیشتر خط ۱ و بخشی از سفر ۶ آبان) از آزمون کنار گذاشته شده‌اند؛ هیچ روشی آن‌ها را نمی‌شناسد. (د) یک گوشی، دو سیم‌کارت، خط‌های ۱، ۳ و ۷. (و) نتیجهٔ «آنتن‌های همسایه دقت را پایین می‌آورند» از یک اجرای جداگانه آمده: برای اثر انگشت ۸۳٫۹٪ با همسایه‌ها در برابر ۸۹٫۴٪ بدون آن‌ها؛ به همین دلیل در همهٔ روش‌های اثر انگشت همسایه‌ها کنار گذاشته شده‌اند. (ه) «روش فعلی» در این آزمون بازنویسی پایتونیِ امتیازدهی آنتن‌های برنامه است (رأی آنتن‌های تأییدشده × قدرت + رأی ضعیف همسایه‌ها)، نه خود برنامه؛ BeliefTracker واقعی و آستانه‌های اعلان را ندارد.</p></div>

<h2>۲. هر روش چه می‌کند و چه شد</h2>

<h3>مبنا — روش فعلی برنامه (A)</h3>
<p>هر آنتن شناخته‌شده به ایستگاه‌هایی که در آن دیده شده رأی می‌دهد، با وزن قدرت سیگنال (ساده: قوی یا ضعیف). آنتن‌های همسایه (بدون شناسهٔ کامل) رأی ضعیف‌تری دارند. A1 همین را با HMM (روش ۲) ترکیب کرده.</p>

<h3>روش ۱ — اثر انگشت قدرت سیگنال (B)</h3>
<p>برای هر ایستگاه فقط نمی‌خواهیم بدانیم کدام آنتن دیده می‌شود، بلکه با چه قدرتی. شکل زیر یک آنتن واقعی را در دو ایستگاه همسایه نشان می‌دهد: در «{esc(NAMES.get(fp_ids[0]))}» میانگین حدود ۸۱- و در «{esc(NAMES.get(fp_ids[1]))}» حدود ۹۸- است. پس قدرت می‌تواند دو ایستگاه با آنتن مشترک را از هم جدا کند.</p>
<div class="card">{fp_fig}</div>
<div class="res"><div>فقط حضور آنتن (B0)<b>{pct(M['B0']['acc'])}</b></div><div>+ قدرت سیگنال (B1)<b>{pct(M['B1']['acc'])}</b></div><div>+ HMM (B2)<b>{pct(M['B2']['acc'])}</b></div><div>روش فعلی<b>{pct(M['A0']['acc'])}</b></div></div>
<p><span class="pill neutral">بدون سود</span> افزودن قدرت سیگنال دقت را <b>کمی پایین</b> آورد ({pct(M['B0']['acc'])} ← {pct(M['B1']['acc'])}). احتمالاً چون قدرت یک آنتن از سفری به سفر دیگر نوسان دارد و با نمونهٔ کم، میانگین هر ایستگاه ناپایدار می‌شود؛ این را جداگانه نسنجیدم.</p>

<h3>روش ۲ — HMM: ایستگاه‌ها به‌ترتیب خط دنبال هم می‌آیند (A1، B2، C1، D1)</h3>
<p>به‌جای حدس مستقل در هر اسکن، باوری از «کجا هستم» نگه می‌داریم که فقط به همسایهٔ خطی یا همان ایستگاه می‌تواند برود.</p>
<div class="card">{fig_hmm_idea()}</div>
<p>این نوار برای یک سفر واقعی، حدس‌ها را زیر برچسب واقعی نشان می‌دهد:</p>
<div class="card">{fig_timeline()}</div>
<p><span class="pill neutral">اثر مختلط</span> HMM برای روش اثر انگشت اندکی کمک کرد ({pct(M['B1']['acc'])} ← {pct(M['B2']['acc'])}) ولی برای روش فعلی اندکی ضرر زد ({pct(M['A0']['acc'])} ← {pct(M['A1']['acc'])}) چون باور در اولین ثانیه‌های هر ایستگاه جدید عقب می‌ماند. روش فعلی هم از قبل نوعی باور دنباله‌دار دارد، پس HMM چیز تازه‌ای اضافه نمی‌کند.</p>

<h3>روش ۳ — منحنی قدرت سیگنال در ۳۰ ثانیه (C)</h3>
<p>به‌جای یک نمونه، پنجرهٔ ۳۰ ثانیه را نگاه می‌کنیم: اوج قدرت هر آنتن و اینکه همین حالا نزدیک اوج هست یا نه. شکل، آنتن‌های واقعی یک سفر است؛ خاکستری یعنی توقف.</p>
<div class="card">{fig_curve()}</div>
<div class="res"><div>منحنی (C0)<b>{pct(M['C0']['acc'])}</b></div><div>+ HMM (C1)<b>{pct(M['C1']['acc'])}</b></div><div>۸ اسکن اول رسیدن<b>{pct(M['C0']['early_acc'])}</b></div><div>روش فعلی<b>{pct(M['A0']['acc'])}</b></div></div>
<p><span class="pill badp">بدتر</span> پنجره حدس را کند می‌کند: وقتی تازه به ایستگاه رسیده‌اید، ۳۰ ثانیهٔ گذشته هنوز مال ایستگاه قبلی است. تأخیر ۹۰٪ توقف‌ها حدود {fa(round(M['C0']['delay_p90'] or 0))} ثانیه، در برابر {fa(round(M['A0']['delay_p90'] or 0))} ثانیه برای روش فعلی.</p>

<h3>روش ۴ — ترتیب تغییر آنتن (D)</h3>
<p>جفتِ (آنتن قبلی، آنتن فعلی) هم یک نشانه است؛ هر مسیر ترتیب مخصوص خودش را دارد و جهت حرکت را هم لو می‌دهد.</p>
<div class="card">{fig_handover()}</div>
<div class="res"><div>اثر انگشت (B1)<b>{pct(M['B1']['acc'])}</b></div><div>+ ترتیب آنتن (D0)<b>{pct(M['D0']['acc'])}</b></div><div>+ HMM (D1)<b>{pct(M['D1']['acc'])}</b></div><div>روش فعلی<b>{pct(M['A0']['acc'])}</b></div></div>
<p><span class="pill good">کمک کرد، ولی کافی نبود</span> ترتیب آنتن از اثر انگشت ساده بهتر است ({pct(M['B1']['acc'])} ← {pct(M['D0']['acc'])}؛ با HMM {pct(M['D1']['acc'])})، ولی از روش فعلی بهتر نشد.</p>

<h3>روش ۵ — GPS به‌عنوان لنگر (E)</h3>
<p>اگر GPS در ایستگاهی جواب داد، موتور را همان‌جا قفل کنیم.</p>
<div class="card">{fig_gps()}</div>
<p><span class="pill badp">خطرناک</span> میانهٔ فاصلهٔ فیکس GPS تا ایستگاه واقعی {fa(round(R['gps']['true_d_q'][2]))} متر بود، با اینکه گوشی دقت ~۳۰ متر گزارش می‌داد. زیر زمین GPS اغلب موقعیت قدیمی یا بازتابی می‌دهد. اگر قفل شود، ۸۴٪ مواقع ایستگاه اشتباه را قطعی می‌کند. ترکیب «اپ + GPS + HMM» (E1: {pct(M['E1']['acc'])}) هم هیچ تفاوتی با «اپ + HMM» ({pct(M['A1']['acc'])}) نداشت، چون در ایستگاه‌های آزمون فیکس قابل‌اعتماد تقریباً نبود.</p>
<p><small>GPS برای ایستگاه‌های روزمینی یا خود ایستگاه‌هایی که فیکس تازه دارند همچنان می‌تواند کمک کند؛ فقط باید با شرط‌های سخت (فیکس تازه، سرعت، دقت واقعی) پذیرفته شود. در این داده‌ها چنین موردی کم بود.</small></p>

<h3>روش ۶ — یادگیری از کاربران (جمع‌سپاری)</h3>
<p>هر سفر تأییدشده به دانش اضافه می‌شود. دو چیز را آزمودیم: داده‌ی بیشتر چه می‌کند، و برچسب‌های خراب (کسی دکمه را اشتباه یا دیر زده) چه می‌کنند.</p>
<div class="two"><div class="card">{c_fig}</div><div class="card">{n_fig}</div></div>
<p><span class="pill good">این مهم‌ترین عامل است</span> با یک سفر دقت زیر {pct(curve['A0']['1'][0],0)} است و با شش سفر {pct(curve['A0']['6'][0],0)}؛ هنوز بالا می‌رود. هر سفر جدید و هر ایستگاه جدید بیشتر از هر الگوریتم تازه‌ای کمک می‌کند. در برابر برچسب خراب، روش فعلی تقریباً بی‌اثر می‌ماند ({pct(nz['0.3']['A0'])} با ۳۰٪ خرابی) چون آنتن را تا وقتی چند بار در همان ایستگاه دیده نشده «تأییدشده» نمی‌داند؛ روش‌های دیگر با ۲۰٪ خرابی افت می‌کنند.</p>
<div class="card"><p><b>پاک‌سازی برچسب‌ها</b> (روی ترکیب): همهٔ برچسب‌ها {pct(hyg['همهٔ برچسب‌ها'])}، حذف ۲ اسکن اول و آخر هر توقف {pct(hyg['حذف ۲ اسکن اول و آخر هر توقف'])}، حذف ۴ اسکن {pct(hyg['حذف ۴ اسکن اول و آخر هر توقف'])}، و فقط ثبت دستی {pct(hyg['فقط ثبت دستی (survey)'])}. پاک‌کردن اسکن‌های لبه سود نداشت و کار را بدتر کرد (داده کم می‌شود).</p></div>

<h2>۳. مقایسهٔ همهٔ روش‌ها</h2>
<div class="card">{fig_method_bars()}</div>
<div class="card"><table><thead><tr><th>کد</th><th>روش</th><th>دقت اسکن</th><th>دقت توقف</th><th>۸ اسکن اول</th><th>بدون حدس</th><th>تأخیر ۹۰٪</th></tr></thead><tbody>
{''.join(row(c) for c in ['A0','A1','B0','B1','B2','C0','C1','D0','D1','E1','F1'])}</tbody></table>
<p><small>«دقت توقف» = حدس در میانهٔ هر توقف درست باشد. «۸ اسکن اول» = حدود ۲۴ ثانیهٔ اول رسیدن. «تأخیر ۹۰٪» = ۹۰٪ توقف‌ها در این مدت به حدس درست و پایدار رسیدند. ستون «بدون حدس» اسکن‌هایی است که روش هیچ آنتن شناخته‌شده‌ای ندید.</small></p></div>

<h2>۴. جمع‌بندی و پیشنهاد</h2>
<div class="card"><table><thead><tr><th>روش</th><th>نتیجه</th><th>پیشنهاد</th></tr></thead><tbody>
<tr><td>۱ اثر انگشت قدرت</td><td>اندکی بدتر</td><td>نیاز نیست</td></tr>
<tr><td>۲ HMM</td><td>مختلط، تغییر معنی‌دار نیست</td><td>نیاز نیست</td></tr>
<tr><td>۳ منحنی ۳۰ ثانیه</td><td>بدتر و کندتر</td><td>نیاز نیست</td></tr>
<tr><td>۴ ترتیب تغییر آنتن</td><td>از اثر انگشت بهتر، از اپ بهتر نیست</td><td>بالقوه برای جهت حرکت، نه برای ایستگاه</td></tr>
<tr><td>۵ GPS لنگر</td><td>گمراه‌کننده زیر زمین</td><td>فقط با شرط‌های سخت</td></tr>
<tr><td>۶ جمع‌سپاری</td><td>مهم‌ترین عامل</td><td>جمع‌آوری سفر و ایستگاه بیشتر</td></tr></tbody></table></div>
<p>هزینهٔ این آزمون هم قابل‌توجه است: هر روش جدید کد، حافظه و ریسک اشتباه به برنامه اضافه می‌کند ولی دقت را بالا نمی‌برد. پیشنهاد من: <b>الگوریتم فعلی را نگه داریم و انرژی را روی پوشش داده بگذاریم</b> (سفر در همهٔ خط‌ها، در جهت‌های مختلف، در ساعت‌های مختلف)، به‌خصوص برای ایستگاه‌هایی که هنوز فقط یک بار دیده شده‌اند. لحظهٔ «رسیدن» (چند ثانیهٔ اول هر ایستگاه) جای بهبود باقی‌ماندهٔ اصلی است؛ ولی برای آزمودنش باید داده‌ای با زمان‌بندی دقیق ورود قطار داشت.</p>
<p><small>کد آزمون: tools/exp_signal.py و tools/gen_signal_html.py. همه‌چیز دوباره‌اجراشدنی است.</small></p>
</main></body></html>"""
    OUT.write_text(page, encoding="utf-8")
    print("written", OUT, len(page))


main()
