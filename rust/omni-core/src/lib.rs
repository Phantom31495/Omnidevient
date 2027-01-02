//! Omni core state engine (Rust) — Zachary's order 2026-12-16:
//! "build it in Rust and Compose."
//!
//! Rust owns the deterministic state machines: picker filtering,
//! stage/preview/readback verdicts, window-grid layout moves and
//! resizes, monitor lines. Kotlin/Compose owns Android APIs and
//! UI. The boundary is JNI strings (smallest proven bridge);
//! every function is unit-tested host-side and mirrored by the
//! Kotlin ViewpointCore fallback if the .so fails to load.
//!
//! Modules sync/viewpoint/layout incorporated 2026-12-16 from
//! Gemini Blueprint Part 1 (Zachary's order; verified on host,
//! PARTIAL until S24 proof). Existing JNI surface unchanged.

pub mod layout;
pub mod sync;
pub mod viewpoint;

/// Picker filter: every query token must appear in the haystack.
pub fn filter_match(haystack: &str, query: &str) -> bool {
    let hay = haystack.to_lowercase();
    query
        .split_whitespace()
        .all(|tok| hay.contains(&tok.to_lowercase()))
}

/// Readback verdict: exact match only, mismatch named.
pub fn readback_verdict(staged: &str, reread: &str) -> String {
    if staged.is_empty() {
        "READBACK: nothing was staged, nothing applied.".to_string()
    } else if reread == staged {
        format!("READBACK OK: phone now reports '{reread}' — matches staged '{staged}'. [rust core]")
    } else {
        format!("READBACK MISMATCH: staged '{staged}' but phone reports '{reread}'. Not claimed as done. [rust core]")
    }
}

/// Window-grid move: swap id with neighbour; edge = unchanged + reason.
pub fn layout_move(order_csv: &str, id: &str, delta: i32) -> String {
    let mut order: Vec<&str> = order_csv.split(',').filter(|s| !s.is_empty()).collect();
    let idx = match order.iter().position(|x| *x == id) {
        Some(i) => i as i32,
        None => return format!("{order_csv}|ERROR unknown panel {id}"),
    };
    let target = idx + delta;
    if target < 0 || target as usize >= order.len() {
        return format!("{order_csv}|EDGE {id} already at the edge — nothing moved.");
    }
    order.swap(idx as usize, target as usize);
    format!("{}|MOVED {id}", order.join(","))
}

/// Resize clamp: panel size 1..=3, input height 48..=360 dp.
pub fn clamp_size(v: i32) -> i32 {
    v.clamp(1, 3)
}
pub fn clamp_input_h(v: i32) -> i32 {
    v.clamp(48, 360)
}

/// Monitor line proving the pane watches live state.
pub fn monitor_line(category: &str, count: i32, selected: &str, clock: &str, extra: &str) -> String {
    let watch = if selected.is_empty() {
        "nothing selected".to_string()
    } else {
        format!("watching {selected}")
    };
    let tail = if extra.is_empty() {
        String::new()
    } else {
        format!(" · {extra}")
    };
    format!("MONITOR {clock} · {category} · {count} live entries · {watch}{tail} · rust core")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn filter_tokens_and() {
        assert!(filter_match("Camera com.example.camera", "camera example"));
        assert!(!filter_match("Camera com.example.camera", "camera permission"));
        assert!(filter_match("anything", ""));
    }

    #[test]
    fn readback_exact_only() {
        assert!(readback_verdict("hostname", "hostname").starts_with("READBACK OK"));
        assert!(readback_verdict("hostname", "off").starts_with("READBACK MISMATCH"));
        assert!(readback_verdict("", "off").contains("nothing applied"));
    }

    #[test]
    fn layout_move_and_edge() {
        assert_eq!(layout_move("a,b,c", "a", 1), "b,a,c|MOVED a");
        assert!(layout_move("a,b,c", "a", -1).contains("EDGE"));
        assert!(layout_move("a,b,c", "z", 1).contains("ERROR"));
    }

    #[test]
    fn clamps() {
        assert_eq!(clamp_size(9), 3);
        assert_eq!(clamp_size(0), 1);
        assert_eq!(clamp_input_h(999), 360);
        assert_eq!(clamp_input_h(10), 48);
    }

    #[test]
    fn monitor() {
        assert!(monitor_line("Apps", 750, "com.x", "22:30:00", "battery 90%")
            .contains("750 live entries"));
    }
}

#[cfg(test)]
mod blueprint_integration_tests {
    use crate::layout::{CardRect, WindowLayout};
    use crate::sync::{ParityGrade, PrivilegeRung, SyncState, SyncTracker};
    use crate::viewpoint::{GateClass, ViewpointMachine, ViewpointPhase};

    #[test]
    fn grayscale_exemplar_end_to_end() {
        let mut tracker = SyncTracker::new("display.grayscale", 15_000, 32);
        tracker.record_live_read("0", 1_000, PrivilegeRung::ShizukuUid2000);
        assert_eq!(
            tracker.evaluate(5_000),
            SyncState::Synced { value: "0".into(), last_read_ms: 1_000 }
        );
        let mut vp = ViewpointMachine::new(
            "display.grayscale", PrivilegeRung::ShizukuUid2000, GateClass::None, false, None,
        );
        vp.stage("1", 5_000).unwrap();
        vp.preview(tracker.live_value()).unwrap();
        vp.apply(5_100, None).unwrap();
        tracker.record_expected_write("1", 5_100, PrivilegeRung::ShizukuUid2000);
        vp.begin_readback().unwrap();
        tracker.record_live_read("1", 5_200, PrivilegeRung::ShizukuUid2000);
        vp.complete_readback("1", 5_200).unwrap();
        assert_eq!(
            vp.phase(),
            &ViewpointPhase::Committed { value: "1".into(), verified_at_ms: 5_200 }
        );
        assert!(!ParityGrade::DesignOnly.counts_as_absorbed());
        assert!(!ParityGrade::can_claim_exact(false));
        let mut wm = WindowLayout::new(
            12, vec![CardRect::new("card.display", 0, 0, 6, 4, 2, 2, false)],
        ).unwrap();
        wm.resize_card("card.display", 8, 4).unwrap();
        assert!(!wm.has_any_overlap());
    }
}

// ---- JNI boundary (Kotlin: com.zachery.omnidevient.viewpoint.RustCore) ----
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jstring};
use jni::JNIEnv;

fn to_rust(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(|v| v.into()).unwrap_or_default()
}
fn to_java(env: &mut JNIEnv, s: String) -> jstring {
    env.new_string(s)
        .map(|v| v.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_zachery_omnidevient_viewpoint_RustCore_nativeFilterMatch(
    mut env: JNIEnv,
    _class: JClass,
    haystack: JString,
    query: JString,
) -> jboolean {
    let h = to_rust(&mut env, &haystack);
    let q = to_rust(&mut env, &query);
    filter_match(&h, &q) as jboolean
}

#[no_mangle]
pub extern "system" fn Java_com_zachery_omnidevient_viewpoint_RustCore_nativeReadbackVerdict(
    mut env: JNIEnv,
    _class: JClass,
    staged: JString,
    reread: JString,
) -> jstring {
    let s = to_rust(&mut env, &staged);
    let r = to_rust(&mut env, &reread);
    to_java(&mut env, readback_verdict(&s, &r))
}

#[no_mangle]
pub extern "system" fn Java_com_zachery_omnidevient_viewpoint_RustCore_nativeLayoutMove(
    mut env: JNIEnv,
    _class: JClass,
    order_csv: JString,
    id: JString,
    delta: jint,
) -> jstring {
    let o = to_rust(&mut env, &order_csv);
    let i = to_rust(&mut env, &id);
    to_java(&mut env, layout_move(&o, &i, delta))
}

#[no_mangle]
pub extern "system" fn Java_com_zachery_omnidevient_viewpoint_RustCore_nativeMonitorLine(
    mut env: JNIEnv,
    _class: JClass,
    category: JString,
    count: jint,
    selected: JString,
    clock: JString,
    extra: JString,
) -> jstring {
    let c = to_rust(&mut env, &category);
    let s = to_rust(&mut env, &selected);
    let t = to_rust(&mut env, &clock);
    let e = to_rust(&mut env, &extra);
    to_java(&mut env, monitor_line(&c, count, &s, &t, &e))
}
