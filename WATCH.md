# Steady on the watch (step 1, plus sleep HRV)

Any Wear OS 3+ watch (built for the Galaxy Watch 5 Pro). Shows heart rate, the ceiling and one word:
**Fine** (at or under), **High** (over, under 2 min), **Rest** (over for 2 min or more). Each word also has
its own box (none, outline, filled), so it reads without colour; Settings → Black and white drops colour.

**The buzz:** one buzz when heart rate stays over the ceiling for 2 minutes in a row (standing up
alone rarely lasts that long). Then no more buzzes until it has stayed 5 bpm or more under the ceiling
for 5 minutes in a row; the 5 bpm gap stops a heart rate that hovers at the ceiling from buzzing again
and again. A gap of over 30 s in the readings restarts both timers. **Quiet hours** (default 22:00–08:00):
no buzz, still recording; an episode that starts in quiet hours never buzzes. Ceiling: Settings, default 100.
Record: one line a minute, in the app's private files (`heart/`), for phone sync in step 2.
Monitoring starts again by itself after the watch restarts or the app is updated.

## Keeping it running

When the watch runs low on memory, Android can kill Steady and restart it in the background. By default
it then refuses to let monitoring start, and nothing says so. Two settings allow it. Set them once
after installing (reinstalling after an uninstall clears them):

    adb shell dumpsys deviceidle whitelist +com.patrickreynolds.steady
    adb shell pm grant com.patrickreynolds.steady android.permission.BODY_SENSORS_BACKGROUND
    adb shell pm grant com.patrickreynolds.steady android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND   # Wear OS 6

Tested on a Watch 5 Pro (Wear OS 6): monitoring comes back by itself after a kill, a watch restart and an update.

Heart rate comes from the watch's wake-up sensor since 0.2.3, so buzzes are not late: see below.

## Sleep HRV

During the night hours (the quiet hours' times, 22:00–08:00 by default) the app also records every
beat-to-beat interval, from Samsung Health Sensor SDK's continuous heart rate: `heart/beats-<date>.csv`.
Google's Health Services gives only beats per minute, so this works on Galaxy watches only. Each minute
line also has the battery %, to show what the night recording costs. On Start, a 30-second check fills
Settings → **Sleep HRV** (*Works*, or what is wrong).

**Setup, once:**
1. Download the SDK from developer.samsung.com/health/sensor (needs a free Samsung account). Put
   `samsung-health-sensor-api.aar` from the zip in `wear/libs/` (git-ignored: Samsung's licence).
2. Watch: Settings → Apps → **Health Sensor Service** (or **Health Platform**). Tap the title about
   10 times, tap **Developer mode**, agree, turn it on. An app Samsung has not approved gets a policy
   error without it.

## Which heart-rate source

**Chosen since 0.2.3: the wake-up heart-rate sensor** (`TYPE_HEART_RATE`, wake-up version). One reading a second,
handed over at most about 20 s late, because the sensor itself wakes the watch. Before that Steady used Health
Services' MeasureClient. Measured on a Watch 5 Pro, screen off:

| Source | How late readings arrived |
|---|---|
| MeasureClient | median 5 min, up to 10 min |
| MeasureClient with a wake lock | nothing arrived in 4 min |
| Wake-up sensor | up to 6 s; Steady's minute lines written within 2 s |

MeasureClient is still the fallback for a watch without a wake-up heart-rate sensor. `DelayProbeService` (debug
builds only) made these measurements. Battery use of the new source is not measured yet.

What was considered before:

- **Passive monitoring**: cheapest, made for all day. But readings are batched and arrive "when
  buffers are full or the user looks at the screen"; Google says don't assume any interval, and some
  watches only measure every 10 minutes. A 2-minute buzz could be many minutes late.
- **Exercise**: a workout. Only one at a time on the whole watch (a Samsung Health workout would end
  it), and with the screen off data comes in batches (up to ~150 s) unless a battery-costly 5 s mode is on.
- **MeasureClient in a foreground service (used until 0.2.3)**: about one reading a second, no workout. Can be delivered in
  batches with the screen off (see "Known limit" above).
  **Cost:** it keeps the sensor fast and wakes the watch every second. Google and Samsung mean it for
  short use with the app on screen, so all day is off-label: battery life will be noticeably shorter than
  Samsung Health's own all-day heart rate, and Samsung could slow it with the screen off. Unknown until
  tested: note the battery % at bedtime for the first few days.
- **If battery is too bad:** passive for recording, accepting late buzzes; or the sensor off in quiet hours.
- **Later, Galaxy only:** Samsung Health Sensor SDK gives beat-to-beat intervals (HRV). Needs a download
  and licence from Samsung's developer site, so not used now.

## Install over Wi-Fi

1. Watch: Settings → About watch → Software information → tap **Software version** until it says developer mode is on.
2. Settings → Developer options: **ADB debugging** on, **Wireless debugging** on. Same Wi-Fi as the computer.
3. Wireless debugging → **Pair new device**. On the computer: `adb pair IP:PORT` (that screen's port), type the code.
4. `adb connect IP:PORT` (the port on the main Wireless debugging screen).
5. `source tools/env.sh && gradle :wear:assembleDebug`
6. `adb -s IP:PORT install -r wear/build/outputs/apk/debug/wear-debug.apk`
7. Open Steady on the watch, tap **Start**, allow the sensor. Turn Wireless debugging off after: it uses battery.

Phone and watch share the app ID and must be signed with the same key (both debug, or both release)
for step 2's sync to work.
