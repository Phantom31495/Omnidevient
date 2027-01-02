PRAGMA foreign_keys = ON;
PRAGMA journal_mode = WAL;
PRAGMA synchronous = NORMAL;

CREATE TABLE IF NOT EXISTS schema_migrations (
    version         INTEGER PRIMARY KEY,
    name            TEXT NOT NULL,
    applied_at_ms   INTEGER NOT NULL
);

INSERT OR IGNORE INTO schema_migrations (version, name, applied_at_ms)
VALUES (1, '001_registry', 0);

CREATE TABLE IF NOT EXISTS pixels (
    pixel_id            TEXT PRIMARY KEY,
    organ               TEXT NOT NULL,
    category            TEXT NOT NULL,
    title               TEXT NOT NULL,
    summary_novice      TEXT NOT NULL,
    value_kind          TEXT NOT NULL CHECK (value_kind IN (
                            'BOOL', 'ENUM', 'INT_RANGE', 'FLOAT_RANGE',
                            'STRING', 'PACKAGE', 'COMPONENT', 'FILE_PATH', 'ACTION_ONLY'
                        )),
    min_value           REAL,
    max_value           REAL,
    step_value          REAL,
    unit_label          TEXT,
    allowed_values_json TEXT NOT NULL DEFAULT '[]',
    live_source_cmd     TEXT NOT NULL,
    write_cmd_template  TEXT,
    readback_cmd        TEXT NOT NULL,
    rollback_cmd_tpl    TEXT,
    privilege_rung      TEXT NOT NULL CHECK (privilege_rung IN (
                            'APP', 'ACCESSIBILITY', 'NOTIFICATION_LISTENER',
                            'DEVICE_OWNER', 'SHIZUKU_UID2000', 'TERMUX', 'BLOCKED_FLOOR'
                        )),
    gate_class          TEXT NOT NULL DEFAULT 'NONE' CHECK (gate_class IN (
                            'NONE', 'CONSENT_TAP', 'SPEND_HOLD', 'CROWN_TAP',
                            'HOME_ROLE_TAP', 'SECRET_REDACTED', 'LOCKED_BOOTLOADER_FLOOR'
                        )),
    is_readonly         INTEGER NOT NULL DEFAULT 0 CHECK (is_readonly IN (0, 1)),
    readonly_reason     TEXT,
    parity_grade        TEXT NOT NULL DEFAULT 'DESIGN-ONLY' CHECK (parity_grade IN (
                            'EXACT', 'PARTIAL', 'DESIGN-ONLY', 'MISSING'
                        )),
    source_app          TEXT,
    stale_after_ms      INTEGER NOT NULL DEFAULT 30000 CHECK (stale_after_ms > 0),
    created_at_ms       INTEGER NOT NULL,
    updated_at_ms       INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_pixels_organ ON pixels(organ);
CREATE INDEX IF NOT EXISTS idx_pixels_category ON pixels(category);
CREATE INDEX IF NOT EXISTS idx_pixels_grade ON pixels(parity_grade);

CREATE TABLE IF NOT EXISTS viewpoint_sync_state (
    pixel_id            TEXT PRIMARY KEY REFERENCES pixels(pixel_id) ON DELETE CASCADE,
    sync_status         TEXT NOT NULL CHECK (sync_status IN ('SYNCED', 'STALE', 'DIVERGED', 'UNKNOWN')),
    live_value          TEXT,
    expected_value      TEXT,
    source_rung         TEXT NOT NULL,
    last_read_ms        INTEGER NOT NULL DEFAULT 0,
    last_write_ms       INTEGER,
    external_drift_ms   INTEGER,
    error_detail        TEXT
);

CREATE TABLE IF NOT EXISTS viewpoint_mutations (
    mutation_id         TEXT PRIMARY KEY,
    pixel_id            TEXT NOT NULL REFERENCES pixels(pixel_id) ON DELETE CASCADE,
    phase               TEXT NOT NULL CHECK (phase IN (
                            'STAGED', 'PREVIEWED', 'APPLYING', 'VERIFYING_READBACK',
                            'COMMITTED', 'DIVERGED', 'ROLLED_BACK', 'FAILED', 'HELD_FOR_APPROVAL'
                        )),
    previous_value      TEXT,
    proposed_value      TEXT NOT NULL,
    readback_value      TEXT,
    privilege_rung      TEXT NOT NULL,
    approval_token_id   TEXT,
    dry_run_diff        TEXT,
    error_message       TEXT,
    staged_at_ms        INTEGER NOT NULL,
    applied_at_ms       INTEGER,
    verified_at_ms      INTEGER
);

CREATE INDEX IF NOT EXISTS idx_mutations_pixel_time
    ON viewpoint_mutations(pixel_id, staged_at_ms DESC);

CREATE TABLE IF NOT EXISTS command_catalog (
    command_id          TEXT PRIMARY KEY,
    pixel_id            TEXT REFERENCES pixels(pixel_id) ON DELETE SET NULL,
    category            TEXT NOT NULL,
    label               TEXT NOT NULL,
    shell_template      TEXT NOT NULL,
    result_tab_kind     TEXT CHECK (result_tab_kind IN (
                            'GETPROP', 'SETTINGS', 'DUMPSYS', 'PACKAGES', 'SERVICES', 'RAW_TERMINAL'
                        )),
    dropdown_source_sql TEXT,
    privilege_rung      TEXT NOT NULL,
    is_destructive      INTEGER NOT NULL DEFAULT 0 CHECK (is_destructive IN (0, 1))
);

CREATE TABLE IF NOT EXISTS command_chains (
    chain_id            TEXT PRIMARY KEY,
    category            TEXT NOT NULL,
    title               TEXT NOT NULL,
    description         TEXT NOT NULL,
    stop_on_error       INTEGER NOT NULL DEFAULT 1 CHECK (stop_on_error IN (0, 1)),
    created_at_ms       INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS command_chain_steps (
    chain_id            TEXT NOT NULL REFERENCES command_chains(chain_id) ON DELETE CASCADE,
    step_order          INTEGER NOT NULL CHECK (step_order >= 0),
    command_id          TEXT NOT NULL REFERENCES command_catalog(command_id) ON DELETE RESTRICT,
    args_json           TEXT NOT NULL DEFAULT '{}',
    require_readback    INTEGER NOT NULL DEFAULT 1 CHECK (require_readback IN (0, 1)),
    PRIMARY KEY (chain_id, step_order)
);

CREATE TABLE IF NOT EXISTS audit_ledger (
    seq_id              INTEGER PRIMARY KEY AUTOINCREMENT,
    event_ts_ms         INTEGER NOT NULL,
    actor               TEXT NOT NULL,
    organ               TEXT NOT NULL,
    pixel_id            TEXT REFERENCES pixels(pixel_id) ON DELETE SET NULL,
    action_kind         TEXT NOT NULL,
    gate_decision       TEXT NOT NULL CHECK (gate_decision IN (
                            'ALLOW', 'HOLD_FOR_TAP', 'DENY_FLOOR', 'DENY_SCOPE', 'DENY_SECRET'
                        )),
    detail_json         TEXT NOT NULL,
    is_redacted         INTEGER NOT NULL DEFAULT 0 CHECK (is_redacted IN (0, 1))
);

CREATE INDEX IF NOT EXISTS idx_audit_ts ON audit_ledger(event_ts_ms DESC);

CREATE TRIGGER IF NOT EXISTS trg_audit_no_update BEFORE UPDATE ON audit_ledger BEGIN
    SELECT RAISE(ABORT, 'audit_ledger is append-only: UPDATE forbidden');
END;

CREATE TRIGGER IF NOT EXISTS trg_audit_no_delete BEFORE DELETE ON audit_ledger BEGIN
    SELECT RAISE(ABORT, 'audit_ledger is append-only: DELETE forbidden');
END;

CREATE TABLE IF NOT EXISTS wiki_entries (
    entry_id            TEXT PRIMARY KEY,
    pixel_id            TEXT REFERENCES pixels(pixel_id) ON DELETE CASCADE,
    title               TEXT NOT NULL,
    hover_snippet       TEXT NOT NULL,
    novice_what         TEXT NOT NULL,
    novice_how_steps    TEXT NOT NULL,
    changes_summary     TEXT NOT NULL,
    unchanged_summary   TEXT NOT NULL,
    undo_instructions   TEXT NOT NULL,
    layer_trace_json    TEXT NOT NULL DEFAULT '[]',
    developer_intent    TEXT NOT NULL,
    hobbyist_notes      TEXT NOT NULL DEFAULT '',
    provenance          TEXT NOT NULL CHECK (provenance IN ('OFFICIAL', 'HOBBYIST', 'HOUSE_MEASURED')),
    source_credits_json TEXT NOT NULL DEFAULT '[]',
    troubleshoot_json   TEXT NOT NULL DEFAULT '[]',
    updated_at_ms       INTEGER NOT NULL
);

CREATE VIRTUAL TABLE IF NOT EXISTS wiki_fts USING fts5(
    entry_id UNINDEXED, title, hover_snippet, novice_what, developer_intent, hobbyist_notes,
    content='wiki_entries', content_rowid='rowid'
);

CREATE TRIGGER IF NOT EXISTS trg_wiki_ai AFTER INSERT ON wiki_entries BEGIN
    INSERT INTO wiki_fts(rowid, entry_id, title, hover_snippet, novice_what, developer_intent, hobbyist_notes)
    VALUES (new.rowid, new.entry_id, new.title, new.hover_snippet, new.novice_what, new.developer_intent, new.hobbyist_notes);
END;

CREATE TRIGGER IF NOT EXISTS trg_wiki_ad AFTER DELETE ON wiki_entries BEGIN
    INSERT INTO wiki_fts(wiki_fts, rowid, entry_id, title, hover_snippet, novice_what, developer_intent, hobbyist_notes)
    VALUES ('delete', old.rowid, old.entry_id, old.title, old.hover_snippet, old.novice_what, old.developer_intent, old.hobbyist_notes);
END;

CREATE TRIGGER IF NOT EXISTS trg_wiki_au AFTER UPDATE ON wiki_entries BEGIN
    INSERT INTO wiki_fts(wiki_fts, rowid, entry_id, title, hover_snippet, novice_what, developer_intent, hobbyist_notes)
    VALUES ('delete', old.rowid, old.entry_id, old.title, old.hover_snippet, old.novice_what, old.developer_intent, old.hobbyist_notes);
    INSERT INTO wiki_fts(rowid, entry_id, title, hover_snippet, novice_what, developer_intent, hobbyist_notes)
    VALUES (new.rowid, new.entry_id, new.title, new.hover_snippet, new.novice_what, new.developer_intent, new.hobbyist_notes);
END;

CREATE TABLE IF NOT EXISTS tutorial_lessons (
    lesson_id           TEXT PRIMARY KEY,
    section             TEXT NOT NULL,
    step_order          INTEGER NOT NULL,
    target_pixel_id     TEXT REFERENCES pixels(pixel_id) ON DELETE SET NULL,
    coach_title         TEXT NOT NULL,
    coach_body          TEXT NOT NULL,
    practice_mode       TEXT NOT NULL CHECK (practice_mode IN ('OBSERVE', 'SAFE_PREVIEW', 'APPLY_AND_UNDO')),
    UNIQUE(section, step_order)
);

CREATE TABLE IF NOT EXISTS tutorial_progress (
    lesson_id           TEXT PRIMARY KEY REFERENCES tutorial_lessons(lesson_id) ON DELETE CASCADE,
    status              TEXT NOT NULL CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED', 'SKIPPED')),
    updated_at_ms       INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS wm_layouts (
    layout_id           TEXT PRIMARY KEY,
    name                TEXT NOT NULL,
    grid_cols           INTEGER NOT NULL DEFAULT 12 CHECK (grid_cols BETWEEN 4 AND 24),
    split_ratio         REAL NOT NULL DEFAULT 0.5 CHECK (split_ratio BETWEEN 0.15 AND 0.85),
    is_active           INTEGER NOT NULL DEFAULT 0 CHECK (is_active IN (0, 1)),
    updated_at_ms       INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS wm_cards (
    layout_id           TEXT NOT NULL REFERENCES wm_layouts(layout_id) ON DELETE CASCADE,
    card_id             TEXT NOT NULL,
    organ_surface       TEXT NOT NULL,
    col                 INTEGER NOT NULL CHECK (col >= 0),
    row                 INTEGER NOT NULL CHECK (row >= 0),
    col_span            INTEGER NOT NULL CHECK (col_span >= 1),
    row_span            INTEGER NOT NULL CHECK (row_span >= 1),
    min_col_span        INTEGER NOT NULL DEFAULT 2 CHECK (min_col_span >= 1),
    min_row_span        INTEGER NOT NULL DEFAULT 2 CHECK (min_row_span >= 1),
    z_index             INTEGER NOT NULL DEFAULT 0,
    is_pinned           INTEGER NOT NULL DEFAULT 0 CHECK (is_pinned IN (0, 1)),
    PRIMARY KEY (layout_id, card_id)
);

CREATE TABLE IF NOT EXISTS wm_tabs (
    tab_id              TEXT PRIMARY KEY,
    pane_slot           TEXT NOT NULL,
    tab_order           INTEGER NOT NULL,
    title               TEXT NOT NULL,
    route_uri           TEXT NOT NULL,
    is_active           INTEGER NOT NULL DEFAULT 0 CHECK (is_active IN (0, 1)),
    state_json          TEXT NOT NULL DEFAULT '{}',
    updated_at_ms       INTEGER NOT NULL
);
