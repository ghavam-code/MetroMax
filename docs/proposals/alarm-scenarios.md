# Alarm scenarios (v1.1.20)

> **پیشنهاد و سناریوی آزمون** · آخرین تغییر پیش از سامان‌دهی 2026-11-13 · [نمایهٔ مستندات](../DOCUMENTATION_INDEX.md)
> انتظارهای آلارم را با AlarmScenarioTest مقایسه کنید. · [رفتار فعلی](../../obsidian-vault/MetroMax.md)

Spec of what the app does at the three points of a trip: **A** the start and the ride, **B** the line change,
**C** the destination. Every scenario names the test that checks it. Code: `tracking/alarm/` (one module for
every alarm), `engine/TripTracker.kt` (what is "off the route").

## The alarm module

One description, one player, one session for every alarm (`tracking/alarm/`):

| Piece | What it is |
| --- | --- |
| `AlarmSpec` | What this alarm is: `kind` (DESTINATION / TRANSFER / WRONG_WAY), `stationId` (where it rang), `destinationId`, `quiz` (stop needs the alertness question), `countStops` (count the stations passed while it rings), `askReroute` (after the stop: "plan again from here?") — `ALWAYS`, `IF_PASSED` or `NEVER`, `backOnRoute` (stations that stop it by themselves), `endsTripOnStop`, the sound/vibration/voice come from the settings at the moment it rings. |
| `AlarmSpecs` | The only place that decides the three kinds (below). |
| `AlarmSession` | Pure logic, no Android: the spec that rings, the stations passed, what an arrival means (count / stop by itself / ignore), what "stop" means (end / ask / plain). |
| `DestinationAlarm` | The player only: sound, vibration, voice, full-screen screen and notification, 30-minute ceiling. |
| `AlarmAnswers` | The user's answers: stop, and "plan again?" yes / no. |

| Kind | quiz | countStops | askReroute | backOnRoute | endsTripOnStop |
| --- | --- | --- | --- | --- | --- |
| DESTINATION | setting | yes | IF_PASSED | — | yes (if nobody was passed) |
| TRANSFER | setting | yes | IF_PASSED | the rest of the plan after the line change | no |
| WRONG_WAY | never (the person is awake) | yes | ALWAYS | the stations of the plan the person left | no |

The ringing alarm's kind is published (`TrackingState.alarmKind`) so the screen words fit it (the screen
used to say "your destination was X" over a line-change alarm).

## A — start of the trip and the ride

| # | Situation | Behaviour | Test |
| --- | --- | --- | --- |
| A1 | Origin chosen; the first detected station is on the plan (the origin or a later one). | Nothing; the ride is followed. | `AlarmScenarioTest.a1` |
| A2 | Origin chosen; the first detected station is NOT on the plan. | WRONG_WAY alarm: "you went the wrong way; you are at X". Counts the stations while unanswered. After "متوجه شدم": "plan again from X to the destination?" | `a2` |
| A3 | No origin; the first detected station. | It becomes the start of the plan; never "wrong". | `a3` |
| A4 | No origin; from the second detected station on, a station not on the plan. | Same as A2. | `a4` |
| A5 | Origin chosen, but the first station is one stop short of it on the right line (boarded one stop early). | Rings like A2: it cannot be told apart from riding the wrong way out of the origin (the commoner and costlier case). "نه" keeps the trip as it is (A6). | `a5` |
| A6 | The person answers "no" to "plan again?" (they mean to go this way). | The trip goes on from where they are (the engine already planned from there); no new wrong-way alarm for this trip, only the quiet notification. | `a6` |
| A7 | During the ride a station off the plan (wrong train after any stop). | Same as A2 (the check runs for the whole ride, not only at the start). | `a7` |
| A8 | Standing on the platform of the opposite direction (not boarded yet). | Warning notification only (not an alarm: it is before boarding and less certain). | existing `TripEngineTest.wrongPlatformIsWarnedBeforeBoarding` |
| A9 | Five minutes on unknown cells and the next stop does not come. | Warning notification only (uncertain). | existing `TripEngineTest.longOnUnknownCells…` |
| A10 | The origin was set but the cells place the person firmly elsewhere. | The plan starts where the person is (the origin is ignored, logged); A4 rules apply. | existing `aStaleOriginDoesNotThrowAConfidentPositionBack` |

## B — the line change

| # | Situation | Behaviour | Test |
| --- | --- | --- | --- |
| B1 | Arrival at the change station. | TRANSFER alarm: "change: get off → line N, platform towards X". | `b1` |
| B2 | The person presses "متوجه شدم" (or solves the question) at the station. | Alarm off; nothing else. The 5-minute reminder still comes if they are still there. | `b2` |
| B3 | No answer; the next detected station is on the plan after the change (right train). | The alarm stops **by itself**, the station is announced as usual, the trip goes on. | `b3` |
| B4 | No answer; the next station is not on the plan (wrong direction, or stayed on the old line). | Keeps ringing and counts the stations. After "متوجه شدم": "plan again from here?" | `b4` |
| B5 | No answer; wrong station, then back on route (11 Nov: Mohammadiyeh, back to Mahdiyeh, then Helal Ahmar). | Stops by itself at the first on-route station (the detour is logged, not asked). | `b5` |
| B6 | A station run through without stopping on the right way. | Counts as back on route. | `b6` |

## C — the destination

| # | Situation | Behaviour | Test |
| --- | --- | --- | --- |
| C1 | "متوجه شدم" at the destination. | Alarm off, trip ends. | `c1` |
| C2 | No answer; the train goes on. | Keeps ringing (up to 30 minutes), counts the stations; the screen says "you are at X; your destination was Y, N stations back". | `c2` |
| C3 | "متوجه شدم" after C2. | "plan again from X to Y?" yes → new trip from X; no → trip ends. | `c3` |

## Found while writing this (and what was done)

| # | Case | Solution |
| --- | --- | --- |
| X1 | The 30-minute ceiling stopped an unanswered alarm and the counted stations were lost. | When it gives up with stations counted, the "plan again?" question is kept (the screen shows it next time it is opened) and a notification says "N stations passed – tap to plan again". `x1` |
| X2 | A destination reached while another alarm rings. | The destination alarm replaces it (its stations are counted from there). `x2` |
| X3 | The screen showed "your destination was …" over a line-change or wrong-way alarm. | The words follow the alarm's kind. |
| X4 | Voice for the wrong-way alarm: there is no recorded phrase. | Only the station name is said; no invented audio. |
| X6 | After the destination alarm (unanswered, or given up) the train goes on and every station is "off the plan". | No wrong-way alarm after the destination alarm has rung on this trip; a new trip (or "plan again") lifts it. `x6` |
| X5 | Location switched off during a trip. | Unchanged: a warning notification; tapping it opens the switch (no app can turn it on silently). |

## Location switched off when a trip starts (item 1)

No Android app may switch location on by itself. The closest is the system's one-tap dialog
("Turn on device location? — OK"), from Google Play services. Now:

1. "شروع سفر" with location off → the system dialog appears at once (no explanation dialog of the app
   first). OK → location is on and the trip starts with no second tap.
2. A phone without Google Play services → the location settings screen opens directly; back in the app with
   location on, the trip starts.
3. The settings row "روشن بودن موقعیت مکانی" does the same.

The request asks only for low-power location, so the dialog does not also ask about "Google location accuracy".
