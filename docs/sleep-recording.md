# Detailed sleep recording

An optional session of 1 to 10 hours that takes far more readings than usual, then shows a report of the night.

## What it can and can't show

| | This ring | Ring oximeters tested for sleep apnoea |
|---|---|---|
| Blood oxygen | One value per 20 seconds at best | Every second |
| Heart rate | Every second, with some beats likely counted twice | Every second |
| Breathing, airflow, brain activity | No | No. A laboratory study measures these |

A pause in breathing can last only ten seconds, and the oxygen dip comes afterwards. At one value every 20 seconds, dips will be missed or look shallower. So the recording **can't count apnoea events, and a quiet report can't mean "no apnoea"**. False reassurance could stop someone from seeking help.

It does show a night in detail, how nights compare, and something concrete to take to a doctor.

## Rules

1. Call it a detailed sleep recording, not a sleep study or a test.
2. Never name, score, suggest or rule out a condition. What software claims to do can make it a regulated medical device, and a disclaimer doesn't undo a claim.
3. Show how complete the night was before any result.
4. Show every reading, and mark doubtful ones instead of hiding them. What the ring logged by itself in a gap is shown as such, and left out of the summary.
5. Every report says that a normal-looking night doesn't rule anything out, and that loud snoring, gasping, or being sleepy all day are reasons to see a doctor whatever it shows.

## How it works

- It runs as a foreground service with a notification, and reconnects by itself. Ordinary syncs wait, because the ring accepts one connection.
- Blood oxygen is measured at a steady rhythm of 1, 2 or 5 minutes. Extra readings when heart rate jumps would often catch the recovery instead of the dip, and make restless nights look worse by measuring them more.
- Readings are stored apart from everyday ones, as one row per minute with a byte for each second. A night takes well under 100 KB, which keeps backups small. Everyday charts get a summary, but only where the ring didn't log by itself.
- The report compares a night with the person's own earlier recordings, never with "normal" ranges.
- `ringtool record` on the [test bench](../bench/README.md) measures how complete a session is, and what it costs in battery.

A night of heart rate with blood oxygen every 2 minutes used about 40% of the battery in 8 hours. Keep the phone within about a metre.
