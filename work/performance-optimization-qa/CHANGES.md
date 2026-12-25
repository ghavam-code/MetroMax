# تغییرات

نسخه عوض نشد. commit نشد.

## کد اصلی

- `MetroMap.kt`: ضبط بدون خواندن دوربین زنده در draw؛ جدا کردن نام، قطار و ساعت؛ ساعت بیرون از Offscreen نقشه
- `MapDrawing.kt` + `NameDrawCache.kt`: کش جای نام
- `LabelSeparate.kt` + `LabelGrid.kt`: برخورد همسایه
- `TerminalClockLayer.kt`: clip ثابت هنگام تیک؛ کش جای تابلو
- `DiscoveryLayer.kt`: پنهان هنگام pan، ساخت پس از سکون
- `BaseMap.kt` + `MapLabels.kt` + `StreetPictures.kt`: دو بافر خیابان و آزادسازی هنگام خاموشی لایه
- `MapViewState.kt`: مرکز خالی
- `ControlRail.kt`: هندسهٔ ریل برای آزمون
- `TravelCards.kt`: برچسب کوتاه نمودار
- `RoomTabs.kt`: دو خط و پیچیدن

## آزمون

`LabelGridTest`، `NameDrawCacheTest`، `ControlRailTest`، `ChartLabelTest`، `MapViewStateTest`، `LabelSeparateTest.rtlReserveSitsOnTheRight` روی `controlRailBounds`، `MapControlBoundsTest` روی bounds واقعی.

## دیگر

`.gitignore` استثنای `work/performance-optimization-qa`.  
گزارش‌ها و ابزار اندازه‌گیری محلی داخل همان پوشه.

آزمایش pad ۳۲۰ و شرط پوشش حاشیه اعمال و به‌خاطر بدتر شدن A1 برگردانده شد.
