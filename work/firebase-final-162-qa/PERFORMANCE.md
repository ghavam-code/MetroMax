Signed 165 reference only: passenger 27,723,144 and admin 27,944,328 bytes. USB charging prevents an independent discharge estimate.
Signed enabled 166 passenger 28172227 admin 28393411. Changes vs 165 +449083 / +449083 bytes overall. These deltas include all changes, not isolated Firebase cost.
MetroMax-1.1.162.apk DEX bytes raw 5387260, stored 2740465.
MetroMax-Admin-1.1.162.apk DEX bytes raw 5670852, stored 2886843.
Three 12s idle samples each, alternating passenger/admin on Honor. Median PSS 167711 / 161849 KB. No direct battery claim or A/B inference.
user Debug 166 OFF / enabled [APK, compressed entry bytes, raw DEX, Crashlytics DEX marker] [[55204119, 54853331, 77301164, False], [59931312, 57252409, 81937128, True]]. Incremental ZIP spacing can affect APK lengths.
admin Debug 166 OFF / enabled [APK, compressed entry bytes, raw DEX, Crashlytics DEX marker] [[55266565, 55113256, 77838300, False], [60043268, 57512139, 82474268, True]]. Incremental ZIP spacing can affect APK lengths.
Offline MetroMonitorQA, passenger Debug 166 alternating three runs each. OFF vs SDK with no valid server setting. Cold 1961/2021 ms, resume 139/125 ms, PSS 133417/138329 KB, Java 15944/15948 KB, native 12180/12120 KB, CPU 0.25/0.49% of one core, background CPU 0/0 at sampling resolution. No frames for jank. No inference about active reporting, wakeups or energy.
