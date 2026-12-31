# Voice model survey (supporting research, landed 2026-12-02 via survey lane)
Source: sherpa-onnx official releases/docs + HF csukuangfj listings, Dec 2026. Published numbers only.
- Runtime: sherpa-onnx v2.0.3 (2026-11-22), android tar.bz2 47,988,767 B, Apache-2.0.
  NOTE: v2.0.x removed bundled espeak-ng/piper-phonemize (#4055) — check phonemizer before upgrading a 1.13.x-pinned Piper/Kokoro build.
- ASR streaming EN: zipformer-en-20M int8 ~44 MB (LibriSpeech, uppercase, no punct);
  zipformer-en-2023-06-26 int8 72.7 MB (newest EN streaming Zipformer from k2-fsa);
  Kroko 2025-08-06 has casing+punctuation BUT licence disputed — do not ship;
  NVIDIA FastConformer CTC 80ms ~103 MB, CC-BY-4.0, WER(vendor, CTC greedy) 3.5/8.1.
- TTS: Kokoro-82M v1.0 multi-lang INT8 (model.int8 114 MB + voices 28 MB) supersedes en-v0_19 (fp32 only officially);
  Piper lessac/ryan medium int8 ~21 MB each, MIT — lean pick; Matcha+Vocos ~122 MB, not the pick;
  KittenTTS Nano fp16 23 MB, preview quality.
- VAD: silero_vad.onnx 629 KB (k2-fsa export), MIT.
- KWS: sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01 ~13 MB, open-vocabulary keywords.txt.
- No published Snapdragon 8 Gen 3 RTF for any of these — on-phone measurement still required (Touch Mandate).

## MEASURED ON THE S24 (Termux benchmark lane, 2026-12-02 ~05:03–05:09 CST — supersedes published-number guesses)
Full results on the phone at ~/voice-bench/RESULTS.md; binaries: sherpa-onnx v2.0.3 Termux build.
Phone state during bench: load ~3.97, RAM free 237 MB / available 1320 MB (real working load).
- ASR streaming Zipformer en-20M int8: RTF 0.252 (median), 94.5 MB RSS — BUT loopback transcript
  PARTIAL: dropped the first ~2 s / first 5 words of the test utterance (first token at 2.08 s).
  Tail word-perfect. Head-drop is a real defect to solve before this model fronts live voice.
- TTS Piper en_US-lessac-medium: RTF 0.604, ~209 MB RSS, 61 MB model — BEST measured TTS.
  (This is exactly the voice class SherpaTTS downloads — supports the app-lane pick.)
- TTS Matcha + vocos-22khz-univ: RTF 0.696, ~254 MB RSS — close second.
- TTS Kokoro en-v0_19 FP32: RTF 2.511 — SLOWER THAN REAL TIME on this phone, ~560 MB RSS.
  No int8 in the official v0_19 tarball. Kokoro is NOT viable for live voice here as shipped;
  the v1.0-int8 package would need its own measurement before any reconsideration.
- VAD silero: RTF 0.040, 629 KB — negligible; segment detection correct.
- Coexistence: Piper + 4 concurrent ASR decodes all completed (3.84 s); load 5.31 peak;
  free RAM dipped to 203 MB. CPU fine — RAM headroom is the binding constraint.
- Gotcha for any future sherpa integration: v2.0.3 IGNORES espeak --*-data-dir flags;
  TTS needs --*-lexicon=lexicon-en-us.txt. vocos asset is vocos-22khz-univ.onnx (the
  vocos-22khz.tar.bz2 name 404s).
