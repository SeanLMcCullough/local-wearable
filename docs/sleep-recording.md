# Detailed sleep recording: plan

An optional session of 8 to 10 hours that takes far more readings than usual, then shows a full report
of the night.

## What it can honestly be

| | This ring | Ring oximeters tested for sleep apnoea |
|---|---|---|
| Blood oxygen | One value per 20 seconds at best | Every second |
| Heart rate | Every second, with some beats likely counted twice | Every second |
| Breathing, airflow, brain activity | No | No. A laboratory study measures these |

A pause in breathing can last only ten seconds, and the oxygen dip comes afterwards. At one value every
20 seconds, dips will be missed or look shallower. So the recording **can't count apnoea events, and a quiet
report can't mean "no apnoea"**. The second matters more: false reassurance could stop someone from
seeking help.

It can show a person's night in detail, how nights compare, and something concrete to take to a doctor.

## Rules

1. Call it a detailed sleep recording, not a sleep study or a test.
2. Never name, score, suggest or rule out a condition. What software claims to do can make it a regulated
   medical device, in Australia and elsewhere, and a disclaimer doesn't undo a claim. Get proper advice
   before adding anything closer to that line.
3. Show how complete the night was before any result. Never fill gaps.
4. Show every reading, and mark doubtful ones instead of hiding them.
5. Every report says that a normal-looking night doesn't rule anything out, and that loud snoring, gasping,
   or being sleepy all day are reasons to see a doctor whatever it shows.

## Stage 1: can the ring do it?

Uses only commands that are already allowed. `ringtool record` runs each test and reports how complete it
was. Compare the battery before and after.

| Question | Test | Good enough |
|---|---|---|
| Does heart rate carry on during a blood oxygen reading? | `record mixed --minutes 10` | Decides the schedule |
| How close together can blood oxygen readings be? | `record spo2 --minutes 10` | 9 in 10 succeed |
| What does an hour cost? | `record mixed --minutes 60` | Under 7% of the battery |
| Does the connection last? | The same hour, with the phone or PC beside the bed | Under 5% missing |
| Are the values believable? | Wear a finger oximeter at the same time | Within 3 points, most of the time |
| Does the ring still log by itself during a session? | Read its history afterwards | Nothing lost |

Stop here if the battery can't last the night or the connection can't hold.

## Stage 2: a session in the app

- Start, with a length from 1 to 10 hours, and stop at any time. Keeps what it has if the ring or phone dies.
- Checks first: battery level, phone charging, ring close by.
- Runs as a foreground service, with a notification that shows time left and a stop button. Reconnects by
  itself. Ordinary syncs wait, because the ring accepts one connection.
- Blood oxygen at a steady rhythm. Taking extra readings when heart rate jumps sounds better, but each takes
  20 seconds, so it would often catch the recovery and not the dip. It would also make restless
  nights look worse simply by measuring them more. Try it as an addition, marked as such, never in place of
  the steady rhythm.
- Session readings are stored apart from everyday ones. An hour of heart rate every second is 3,600 readings,
  against 12 now, and backups are limited to 25 MB.

## Stage 3: the report

1. How complete the recording was, and how long the ring was worn.
2. Sleep and wake times, with the ring's own stages.
3. Blood oxygen over the night: typical, lowest believable, and time spent at each level.
4. Heart rate over the night: typical, lowest, and how often it rose sharply.
5. Everything on one shared timeline, with a space for notes such as alcohol, illness or a new pillow.
6. Comparison with the person's own earlier recordings, never with "normal" ranges.
7. Export as PDF to share with a doctor, and the raw readings as CSV.
