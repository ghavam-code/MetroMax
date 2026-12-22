"""Generate local, coordinate-free reports and a compact summary."""
import json
from datetime import datetime, timedelta, timezone
from html import escape

LABELS = dict(bus="شروع بخش اتوبوس تا", metro="شروع بخش مترو تا", arrival="ورود",
              near="نزدیک‌شدن", alarm="پیش‌هشدار", end="رسیدن به مقصد", reroute="تغییر مسیر از",
              off="خارج از مسیر", late="تأخیر در تشخیص بعد از")


def clock(t):
    return datetime.fromtimestamp(t / 1000, timezone(timedelta(hours=3, minutes=30))).strftime("%H:%M:%S")


def report(folder, summary, passes):
    """Write derived statistics only. No raw device, radio or session identifiers."""
    folder.mkdir(parents=True, exist_ok=True)
    lines = ["# بازپخش سفر", f"مبدأ {summary['origin']}، مقصد {summary['destination']}، نسخه {summary['edition']}",
             "تعداد اسکن {scans}، دارای آنتن {cells}، دارای GPS {gps}، موقعیت قدیمی‌تر از ده ثانیه {stale}".format(**summary),
             "زمان تهران، تطابق علامت با تخمین در بازهٔ یک دقیقه قبل یا بعد",
             "اجرای مقایسه‌ای از موتور فعلی بدون محافظ سکوی قبلی استفاده می‌کند.",
             "تغییر مسیرهای ثبت‌شده در گوشی " + str([(clock(t), i) for t, i in summary["recorded"]])]
    for key, title, rows in zip(("before", "after"), ("بدون محافظ", "موتور اصلاح‌شده"), passes):
        stats = summary[key]
        lines.extend(["", "## " + title,
                      "تغییر مسیر {reroutes}، هشدار انحراف یا تأخیر {alerts}، مقصد {ends}".format(**stats),
                      "تعداد علامت {marks}، شناسه‌های بدون تطابق زمانی {missed}".format(**stats), ""])
        for t, kind, station, name in rows:
            if kind != "scan":
                lines.append(f"- {clock(t)} | {LABELS[kind]} {name} ({station})")
    md = "\n".join(lines)
    html = '<!doctype html><html lang="fa" dir="rtl"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>بازپخش سفر</title><style>body{font:16px/2 Tahoma,sans-serif;max-width:52rem;margin:auto;padding:1rem;color:#15304a}h2{border-top:3px solid #e8ad29}</style><body>'
    for line in lines:
        tag = "h2" if line.startswith("##") else "h1" if line.startswith("#") else "div"
        html += f"<{tag}>{escape(line.lstrip('#- '))}</{tag}>"
    for name, body in [("report.md", md), ("report.html", html + "</body></html>"),
                       ("summary.json", json.dumps(summary, ensure_ascii=False))]:
        (folder / name).write_text(body, encoding="utf8")
