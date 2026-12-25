# معماری و نگهداری

منطق تازه تا حد ممکن از `TrackingService` و صفحهٔ نقشه جدا ماند:

- انتخاب هدف دوربین و اعتبار GPS: `FollowFix`
- پیاده‌روی اولیه: `InitialWalk` / `GuidedWay.boardingStop`
- ترک پیاده‌روی: `BrtTracker.leftWalk`
- جهت و قطعات صوت: `BoardingGuide`، `VoiceClips`، `Speaker`
- سیاست اعلان نزدیک شدن: `NearNotice`
- تعویض نمایشی: `JourneyModel.transferStops`
- پین شهر: `SettingsRepository`
- رسم مسیر: `MapDrawing.drawTracks`
- باطل شدن تصویر ضبط‌شده: `MetroMap.recordedContent`

ماژول Gradle، Interface تازه یا کتابخانهٔ Scrollbar اضافه نشد. کد مدیریت وارد منطق مشترک مسافر نشد. نسخه و شناسهٔ بسته عوض نشد.
