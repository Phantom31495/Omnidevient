# DREAM — A11Y ENGINE PROOF (v2.0.0, 2026-11-30)

**Verdict: PASS — allOk=true, allVerified=true.**

Device evidence: `proof/dream-json/a11y-engine.json` (probe
`com.zachery.omnidevient.probe.A11Y`, run 2026-11-30 ~10:44 CST
against the installed v2.0.0 / versionCode 200).

Steps, each verified by a re-read signature change:
- launchOwnFace — ok, verified (am start exit=0)
- fusedRead — ok, verified (elements=87, fg=com.android.systemui,
  fusion=AGREE — the element leg and the fused reader agree)
- clickLayerTab — ok, verified (clicked 'Show dashboard layer';
  screen changed on re-read; dashboardContentVisible=true)
- clickBackToConversation — ok, verified (clicked 'Show
  conversation layer'; screen changed on re-read)
- setText — ok, verified (24 chars set; re-read shows the value)
- clearText — ok, verified (0 chars; placeholder restored)

The engine acted only on Omnidevient's own face, per the Q23 line
recorded in DREAM-STATE-LOG entry 003: no coordinate gesture
dispatch on the real display was used; `hands_real_word` was not
set or touched. The accessibility service was bound throughout
(door/a11y.json connected=true; dumpsys accessibility lists
OmniAccessibilityService under bound services).
