# Local AI spike

December 2026. Question: can a small model on people's own hardware usefully answer questions about
their readings?

**Answer:** yes, if ordinary code does the arithmetic and the model only chooses what to calculate.
Not if it is handed a table of readings.

## Test

Two open models (both Apache 2.0) on LiteRT-LM 0.21.0, on a desktop CPU, with made-up data and
temperature 0. Each question was asked once and marked by hand, so treat these as a direction, not a
measurement. Nothing ran on a phone.

| | Qwen3 0.6B (0.3 GB) | Gemma 4 E2B (2.5 GB) |
|---|---|---|
| Work out answers from 14 days of readings | 1 of 8 | 1 of 8 |
| The same, thinking first (about 36 s each) | not tried | 6 of 8 |
| The same, calling a function that calculates (about 5 s each) | 4 of 8 | 8 of 8 |
| Pick the right function for an everyday question | 3 of 10 | 9 of 10 |
| Write up given facts without errors or additions | 5 of 8 | 8 of 8 |

Asked what was wrong when a resting heart rate rose, Qwen said there was no issue, which it can't know.
Gemma declined to say and suggested a doctor.

## Options

- **Home server.** Home Assistant's Ollama integration gives everyone in the house a private assistant.
  Our integration can offer it a function for averages and totals through an `llm.py` platform.
- **Model in the app.** Possible with LiteRT-LM and a 2.6 GB download. Speed on ordinary phones is unknown.
- **Gemini Nano.** Only on phones Google lists, only while the app is open, and its terms forbid medical
  advice.
- **Cloud.** Ruled out: readings would leave the person's control.
- **Coral Edge TPU.** Can't run language models. It has about 8 MB of memory for a model.

## Decisions

1. Start with a Home Assistant function that looks up statistics. Done in version 0.22 (`llm.py`), with the
   sums in `lookup.py`. Not yet tried with a model.
2. Consider an optional "Ask" screen in the app only after timing it on real phones.
3. No generated summaries. The overview's fixed sentences are instant and can't invent a reading.
4. No diagnosis, and fixed wording, never generated, for urgent symptoms.
