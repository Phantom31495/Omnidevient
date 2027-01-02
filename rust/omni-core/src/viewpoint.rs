use crate::sync::PrivilegeRung;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum GateClass {
    None, ConsentTap, SpendHold, CrownTap, HomeRoleTap, SecretRedacted, LockedBootloaderFloor,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ApprovalToken {
    pub token_id: String,
    pub pixel_id: String,
    pub proposed_value: String,
    pub expires_at_ms: u64,
    pub consumed: bool,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ViewpointPhase {
    Idle,
    Staged { proposed: String, staged_at_ms: u64 },
    Previewed { previous: Option<String>, proposed: String, diff_summary: String },
    HeldForApproval { gate: GateClass, previous: Option<String>, proposed: String },
    Applying { previous: Option<String>, proposed: String },
    VerifyingReadback { previous: Option<String>, expected: String },
    Committed { value: String, verified_at_ms: u64 },
    Diverged { previous: Option<String>, expected: String, actual: String },
    RolledBack { restored_value: Option<String>, reason: String },
    Failed { reason: String },
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ViewpointError {
    ReadOnlyFloor(String),
    GateBlocked(GateClass),
    InvalidTransition { from: &'static str, action: &'static str },
    TokenInvalid(String),
}

#[derive(Debug, Clone)]
pub struct ViewpointMachine {
    pixel_id: String,
    privilege_rung: PrivilegeRung,
    gate_class: GateClass,
    is_readonly: bool,
    readonly_reason: Option<String>,
    phase: ViewpointPhase,
}

impl ViewpointMachine {
    pub fn new(
        pixel_id: impl Into<String>,
        privilege_rung: PrivilegeRung,
        gate_class: GateClass,
        is_readonly: bool,
        readonly_reason: Option<String>,
    ) -> Self {
        Self {
            pixel_id: pixel_id.into(),
            privilege_rung,
            gate_class,
            is_readonly,
            readonly_reason,
            phase: ViewpointPhase::Idle,
        }
    }

    pub fn phase(&self) -> &ViewpointPhase { &self.phase }
    pub fn privilege_rung(&self) -> PrivilegeRung { self.privilege_rung }

    fn phase_name(&self) -> &'static str {
        match self.phase {
            ViewpointPhase::Idle => "Idle",
            ViewpointPhase::Staged { .. } => "Staged",
            ViewpointPhase::Previewed { .. } => "Previewed",
            ViewpointPhase::HeldForApproval { .. } => "HeldForApproval",
            ViewpointPhase::Applying { .. } => "Applying",
            ViewpointPhase::VerifyingReadback { .. } => "VerifyingReadback",
            ViewpointPhase::Committed { .. } => "Committed",
            ViewpointPhase::Diverged { .. } => "Diverged",
            ViewpointPhase::RolledBack { .. } => "RolledBack",
            ViewpointPhase::Failed { .. } => "Failed",
        }
    }

    pub fn stage(&mut self, proposed: impl Into<String>, now_ms: u64) -> Result<(), ViewpointError> {
        if self.is_readonly || self.privilege_rung == PrivilegeRung::BlockedFloor {
            return Err(ViewpointError::ReadOnlyFloor(
                self.readonly_reason.clone().unwrap_or_else(|| "Read-only platform floor".into()),
            ));
        }
        if matches!(self.gate_class, GateClass::LockedBootloaderFloor | GateClass::SecretRedacted) {
            return Err(ViewpointError::GateBlocked(self.gate_class));
        }
        self.phase = ViewpointPhase::Staged { proposed: proposed.into(), staged_at_ms: now_ms };
        Ok(())
    }

    pub fn preview(&mut self, current_live: Option<&str>) -> Result<(), ViewpointError> {
        let proposed = match &self.phase {
            ViewpointPhase::Staged { proposed, .. } => proposed.clone(),
            _ => return Err(ViewpointError::InvalidTransition { from: self.phase_name(), action: "preview" }),
        };
        let prev = current_live.map(|s| s.to_string());
        let diff_summary = format!("{}: {} -> {}", self.pixel_id, prev.as_deref().unwrap_or("<unknown>"), proposed);
        self.phase = ViewpointPhase::Previewed { previous: prev, proposed, diff_summary };
        Ok(())
    }

    pub fn apply(&mut self, now_ms: u64, approval: Option<&mut ApprovalToken>) -> Result<(), ViewpointError> {
        let (previous, proposed) = match &self.phase {
            ViewpointPhase::Previewed { previous, proposed, .. }
            | ViewpointPhase::HeldForApproval { previous, proposed, .. } => (previous.clone(), proposed.clone()),
            _ => return Err(ViewpointError::InvalidTransition { from: self.phase_name(), action: "apply" }),
        };

        if self.gate_class != GateClass::None {
            match approval {
                None => {
                    self.phase = ViewpointPhase::HeldForApproval { gate: self.gate_class, previous, proposed };
                    return Err(ViewpointError::GateBlocked(self.gate_class));
                }
                Some(tok) => {
                    if tok.consumed { return Err(ViewpointError::TokenInvalid("Token already consumed".into())); }
                    if now_ms > tok.expires_at_ms { return Err(ViewpointError::TokenInvalid("Token expired".into())); }
                    if tok.pixel_id != self.pixel_id || tok.proposed_value != proposed {
                        return Err(ViewpointError::TokenInvalid("Token binding mismatch".into()));
                    }
                    tok.consumed = true;
                }
            }
        }
        self.phase = ViewpointPhase::Applying { previous, proposed };
        Ok(())
    }

    pub fn begin_readback(&mut self) -> Result<(), ViewpointError> {
        let (previous, expected) = match &self.phase {
            ViewpointPhase::Applying { previous, proposed } => (previous.clone(), proposed.clone()),
            _ => return Err(ViewpointError::InvalidTransition { from: self.phase_name(), action: "begin_readback" }),
        };
        self.phase = ViewpointPhase::VerifyingReadback { previous, expected };
        Ok(())
    }

    pub fn complete_readback(&mut self, actual: impl Into<String>, now_ms: u64) -> Result<(), ViewpointError> {
        let (previous, expected) = match &self.phase {
            ViewpointPhase::VerifyingReadback { previous, expected } => (previous.clone(), expected.clone()),
            _ => return Err(ViewpointError::InvalidTransition { from: self.phase_name(), action: "complete_readback" }),
        };
        let actual_str = actual.into();
        if actual_str == expected {
            self.phase = ViewpointPhase::Committed { value: actual_str, verified_at_ms: now_ms };
        } else {
            self.phase = ViewpointPhase::Diverged { previous, expected, actual: actual_str };
        }
        Ok(())
    }

    pub fn rollback(&mut self, reason: impl Into<String>) -> Result<(), ViewpointError> {
        let restored_value = match &self.phase {
            ViewpointPhase::Diverged { previous, .. } 
            | ViewpointPhase::Previewed { previous, .. } 
            | ViewpointPhase::HeldForApproval { previous, .. } => previous.clone(),
            ViewpointPhase::Committed { .. } | ViewpointPhase::Failed { .. } => None,
            _ => return Err(ViewpointError::InvalidTransition { from: self.phase_name(), action: "rollback" }),
        };
        self.phase = ViewpointPhase::RolledBack { restored_value, reason: reason.into() };
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn apply_without_preview_rejected() {
        let mut vp = ViewpointMachine::new("dns.mode", PrivilegeRung::ShizukuUid2000, GateClass::None, false, None);
        vp.stage("hostname", 100).unwrap();
        assert!(matches!(vp.apply(110, None).unwrap_err(), ViewpointError::InvalidTransition { .. }));
    }

    #[test]
    fn spend_gate_holds_and_blocks_token_replay() {
        let mut vp = ViewpointMachine::new("hands.tap.checkout", PrivilegeRung::Accessibility, GateClass::SpendHold, false, None);
        vp.stage("tap:Place order", 100).unwrap();
        vp.preview(Some("idle")).unwrap();
        assert_eq!(vp.apply(120, None).unwrap_err(), ViewpointError::GateBlocked(GateClass::SpendHold));

        let mut token = ApprovalToken {
            token_id: "tok-1".into(), pixel_id: "hands.tap.checkout".into(),
            proposed_value: "tap:Place order".into(), expires_at_ms: 500, consumed: false,
        };
        vp.apply(200, Some(&mut token)).unwrap();
        assert!(token.consumed);

        vp.stage("tap:Place order", 210).unwrap();
        vp.preview(Some("idle")).unwrap();
        assert!(matches!(vp.apply(220, Some(&mut token)).unwrap_err(), ViewpointError::TokenInvalid(_)));
    }

    #[test]
    fn readback_mismatch_diverges_and_rolls_back() {
        let mut vp = ViewpointMachine::new("dns.specifier", PrivilegeRung::ShizukuUid2000, GateClass::None, false, None);
        vp.stage("one.one.one.one", 10).unwrap();
        vp.preview(Some("off")).unwrap();
        vp.apply(20, None).unwrap();
        vp.begin_readback().unwrap();
        vp.complete_readback("dns.google", 30).unwrap();
        assert!(matches!(vp.phase(), ViewpointPhase::Diverged { .. }));
        vp.rollback("readback mismatch").unwrap();
        assert_eq!(vp.phase(), &ViewpointPhase::RolledBack { restored_value: Some("off".into()), reason: "readback mismatch".into() });
    }
}
