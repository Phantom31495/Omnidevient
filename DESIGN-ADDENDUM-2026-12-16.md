# DESIGN ADDENDUM — 2026-12-16 (Zachary's orders, voice 22:23–22:30 CST)

Dated addendum. History is not silently rewritten: lines below
supersede stale design lines explicitly, with what changed and why.

## The new understanding

1. **Insides first, mechanism parity.** A function counts only when
   the original mechanism was reverse-engineered, synthesized fresh,
   and parity-proven on the S24. Grades EXACT / PARTIAL /
   DESIGN-ONLY / MISSING in the same sentence as the claim.
   DESIGN-ONLY is a miss. Host simulation caps PARTIAL.
2. **Pixel = listed unit function operated immediately.** Every
   capability is listed once with exact control syntax, current
   state, options, rung, dependencies, risk, readback, rollback,
   evidence, grade. "Hey, do it" maps clauses to pixels; no
   hunting through apps/menus/switches.
3. **Every selectable gets a live dropdown + viewpoint.** Dropdowns
   are populated from live phone data (apps, permissions, settings
   keys + current values, files, role holders, accessibility
   services, overlays, notification listeners, IMEs, installers,
   processes, AppOps). The viewpoint pane shows name, id, current
   state, rung, consequence, staged preview, readback, monitor
   line. No blind background buttons: stage → preview → apply →
   readback, visible in-app.
4. **De-encapsulated open home.** Nested card/container boxing that
   adds nothing is removed. Live state on home: roles, keyboard,
   accessibility count, battery, storage, core status.
5. **Window-manager grid.** Panels move across a sheet-like grid
   (drag header or big ◀ ▶), resize (−/+ size), input boxes resize
   individually (Box −/+/Expand), layout persists, reset control,
   responsive reflow.
6. **Bottom navigation per level.** Icon+label: Home, Viewpoint,
   Forge, System, Settings, Options. Selected state visible,
   large targets, every destination real.
7. **Rust + Compose, language by function.** Rust owns
   deterministic state machines (picker filter, readback verdict,
   layout moves, monitor line) via JNI with Kotlin fallback.
   Compose+Kotlin owns UI and Android APIs. Go owns hub/daemon
   services where already house. Python owns tooling/tests/data.
   SQL owns registry/ledger. C/C++ NDK only where graphics/native
   mechanism demands. No language tourism.
8. **Language/system matching from reverse-engineered originals.**
   For each absorbed mechanism, identify the original app's
   language/system (Java/Kotlin Android APIs, Lua scripting,
   shell, JS, native), why that system was used, and synthesize
   house code in the matching system so interfaces talk properly
   (same API surfaces, IPC, intent/binder/accessibility
   contracts). Licence floor: mechanism/ideas synthesized fresh,
   never verbatim third-party/GPL/AGPL code; the boundary caps
   grades where it applies and is named.
9. **Full integration of unbuilt parts.** Every staged part ends
   EXACT/PARTIAL/DESIGN-ONLY/MISSING with exact blocker named.
   Dropped = 0. No silent deferral.
10. **Dimensional, novice-first, progressive disclosure.**
    Indentation hierarchy, left-aligned structure, section
    separation, type scale, elevation. Front screen clean;
    explanation lives behind a ? help affordance ("if you don't
    understand it, tap here to understand it"), novice-first:
    what this is, what the phone is doing, exactly how the action
    will be carried out, what changes, what does not, how to
    undo. Consequence preview in plain language before apply;
    technical detail one level deeper, never dumped by default.

## Superseded

- Two-door face (Talk / Hands only, 2026-12-02): superseded by
  bottom navigation per level (2026-12-16). Talk remains Home;
  Hands remains Settings. Reason: levels were hidden behind one
  door; Zachary ordered an icon per level.
- Glass-panel encapsulation of header/dock (v2.8.0): superseded
  for home header and bottom bar by open layout (2026-12-16).
  Reason: "not everything has to be encapsulated like it is."
- Free-text package/permission/path inputs: superseded by live
  dropdowns/autocomplete populated from the phone (2026-12-16).
  Reason: selectable things must show what he is looking at.
- Kotlin-only core logic for picker/layout/readback: superseded
  by Rust core + Kotlin fallback (2026-12-16). Reason: "build it
  in Rust and Compose."
