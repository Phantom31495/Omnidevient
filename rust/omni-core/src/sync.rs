#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ParityGrade { Exact, Partial, DesignOnly, Missing }

impl ParityGrade {
    pub fn counts_as_absorbed(self) -> bool {
        matches!(self, ParityGrade::Exact | ParityGrade::Partial)
    }
    pub fn can_claim_exact(has_live_s24_proof: bool) -> bool { has_live_s24_proof }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PrivilegeRung {
    App, Accessibility, NotificationListener, DeviceOwner, ShizukuUid2000, Termux, BlockedFloor,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum SyncState {
    Unknown,
    Synced { value: String, last_read_ms: u64 },
    Stale { last_value: String, last_read_ms: u64, age_ms: u64 },
    Diverged { expected: String, actual: String, detected_ms: u64 },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum HistoryKind { LiveRead, WriteDispatched, ExternalDriftDetected }

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct HistoryEntry {
    pub timestamp_ms: u64,
    pub kind: HistoryKind,
    pub value: String,
    pub source_rung: PrivilegeRung,
}

#[derive(Debug, Clone)]
pub struct SyncTracker {
    pixel_id: String,
    stale_after_ms: u64,
    max_history: usize,
    live_value: Option<String>,
    expected_value: Option<String>,
    last_read_ms: Option<u64>,
    diverged_at_ms: Option<u64>,
    history: Vec<HistoryEntry>,
}

impl SyncTracker {
    pub fn new(pixel_id: impl Into<String>, stale_after_ms: u64, max_history: usize) -> Self {
        Self {
            pixel_id: pixel_id.into(),
            stale_after_ms: stale_after_ms.max(1),
            max_history: max_history.max(1),
            live_value: None,
            expected_value: None,
            last_read_ms: None,
            diverged_at_ms: None,
            history: Vec::new(),
        }
    }

    pub fn pixel_id(&self) -> &str { &self.pixel_id }
    pub fn live_value(&self) -> Option<&str> { self.live_value.as_deref() }
    pub fn history(&self) -> &[HistoryEntry] { &self.history }

    fn push_history(&mut self, entry: HistoryEntry) {
        if self.history.len() >= self.max_history { self.history.remove(0); }
        self.history.push(entry);
    }

    pub fn record_live_read(&mut self, actual: impl Into<String>, now_ms: u64, rung: PrivilegeRung) {
        let actual_str = actual.into();
        let drifted = matches!(&self.expected_value, Some(exp) if exp != &actual_str);
        self.live_value = Some(actual_str.clone());
        self.last_read_ms = Some(now_ms);
        if drifted {
            self.diverged_at_ms = Some(now_ms);
            self.push_history(HistoryEntry {
                timestamp_ms: now_ms, kind: HistoryKind::ExternalDriftDetected,
                value: actual_str, source_rung: rung,
            });
        } else {
            self.diverged_at_ms = None;
            self.expected_value = Some(actual_str.clone());
            self.push_history(HistoryEntry {
                timestamp_ms: now_ms, kind: HistoryKind::LiveRead,
                value: actual_str, source_rung: rung,
            });
        }
    }

    pub fn record_expected_write(&mut self, expected: impl Into<String>, now_ms: u64, rung: PrivilegeRung) {
        let exp_str = expected.into();
        self.expected_value = Some(exp_str.clone());
        self.push_history(HistoryEntry {
            timestamp_ms: now_ms, kind: HistoryKind::WriteDispatched,
            value: exp_str, source_rung: rung,
        });
    }

    pub fn acknowledge_external_state(&mut self) {
        if let Some(live) = &self.live_value {
            self.expected_value = Some(live.clone());
            self.diverged_at_ms = None;
        }
    }

    pub fn evaluate(&self, now_ms: u64) -> SyncState {
        let (Some(live), Some(last_read)) = (&self.live_value, self.last_read_ms) else {
            return SyncState::Unknown;
        };
        if let Some(exp) = &self.expected_value {
            if exp != live {
                return SyncState::Diverged {
                    expected: exp.clone(), actual: live.clone(),
                    detected_ms: self.diverged_at_ms.unwrap_or(now_ms),
                };
            }
        }
        let age_ms = now_ms.saturating_sub(last_read);
        if age_ms > self.stale_after_ms {
            SyncState::Stale { last_value: live.clone(), last_read_ms: last_read, age_ms }
        } else {
            SyncState::Synced { value: live.clone(), last_read_ms: last_read }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sync_transitions_synced_stale_diverged() {
        let mut t = SyncTracker::new("display.density", 10_000, 8);
        assert_eq!(t.evaluate(1_000), SyncState::Unknown);
        t.record_live_read("450", 1_000, PrivilegeRung::ShizukuUid2000);
        assert_eq!(t.evaluate(5_000), SyncState::Synced { value: "450".into(), last_read_ms: 1_000 });
        assert_eq!(t.evaluate(12_500), SyncState::Stale { last_value: "450".into(), last_read_ms: 1_000, age_ms: 11_500 });
        t.record_live_read("480", 13_000, PrivilegeRung::ShizukuUid2000);
        assert_eq!(t.evaluate(13_100), SyncState::Diverged { expected: "450".into(), actual: "480".into(), detected_ms: 13_000 });
        t.acknowledge_external_state();
        assert_eq!(t.evaluate(13_200), SyncState::Synced { value: "480".into(), last_read_ms: 13_000 });
        assert_eq!(t.history().len(), 2);
    }
}

