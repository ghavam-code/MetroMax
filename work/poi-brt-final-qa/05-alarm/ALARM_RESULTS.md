# ویبره آلارم روی Honor

شاهد سخت‌افزاری `dumpsys vibrator_manager` است، نه فقط `isRinging`.

- هنگام نگه داشتن آلارم: `mIsVibrating=true` و `mCurrentVibration` غیرnull.
- پس از `TrackingController.stopAlarm`: قطع شد؛ در ۵ و ۱۵ و ۳۰ ثانیه `mIsVibrating=false` و `mCurrentVibration=null`.
- پس از `ACTION_STOP_ALARM` سرویس: همان نتیجه تا ۳۰ ثانیه.
- خروج از تنظیمات Preview آلارم واقعی را قطع نکرد.
- Preview پس از پایان خودش ویبره را خاموش کرد.

مسیر ایمنی: اگر آزمون خراب شود، `finally` هنوز `alarm.stop()` را صدا می‌زند.
