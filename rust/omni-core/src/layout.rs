#[derive(Debug, Clone, PartialEq, Eq)]
pub struct CardRect {
    pub id: String,
    pub col: u16,
    pub row: u16,
    pub col_span: u16,
    pub row_span: u16,
    pub min_col_span: u16,
    pub min_row_span: u16,
    pub z_index: u32,
    pub pinned: bool,
}

impl CardRect {
    pub fn new(
        id: impl Into<String>, col: u16, row: u16, col_span: u16, row_span: u16,
        min_col_span: u16, min_row_span: u16, pinned: bool,
    ) -> Self {
        Self {
            id: id.into(), col, row, col_span, row_span,
            min_col_span: min_col_span.max(1), min_row_span: min_row_span.max(1),
            z_index: 0, pinned,
        }
    }

    pub fn overlaps(&self, other: &CardRect) -> bool {
        self.col < other.col + other.col_span && other.col < self.col + self.col_span
            && self.row < other.row + other.row_span && other.row < self.row + self.row_span
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum LayoutError {
    CardNotFound(String), DuplicateCard(String), OutOfBounds, BelowMinSpan, PinnedCardCannotMove(String),
}

#[derive(Debug, Clone)]
pub struct WindowLayout {
    grid_cols: u16,
    split_ratio: f32,
    cards: Vec<CardRect>,
    default_cards: Vec<CardRect>,
}

impl WindowLayout {
    pub fn new(grid_cols: u16, initial_cards: Vec<CardRect>) -> Result<Self, LayoutError> {
        let mut layout = Self {
            grid_cols: grid_cols.clamp(4, 24),
            split_ratio: 0.5,
            cards: Vec::new(),
            default_cards: Vec::new(),
        };
        for c in initial_cards { layout.add_card(c)?; }
        layout.default_cards = layout.cards.clone();
        Ok(layout)
    }

    pub fn cards(&self) -> &[CardRect] { &self.cards }
    pub fn split_ratio(&self) -> f32 { self.split_ratio }
    pub fn set_split_ratio(&mut self, ratio: f32) { self.split_ratio = ratio.clamp(0.15, 0.85); }

    pub fn add_card(&mut self, card: CardRect) -> Result<(), LayoutError> {
        if self.cards.iter().any(|c| c.id == card.id) { return Err(LayoutError::DuplicateCard(card.id)); }
        if card.col_span < card.min_col_span || card.row_span < card.min_row_span { return Err(LayoutError::BelowMinSpan); }
        if card.col + card.col_span > self.grid_cols { return Err(LayoutError::OutOfBounds); }
        let id = card.id.clone();
        self.cards.push(card);
        self.resolve_collisions(&id);
        Ok(())
    }

    pub fn move_card(&mut self, id: &str, new_col: u16, new_row: u16) -> Result<(), LayoutError> {
        let idx = self.cards.iter().position(|c| c.id == id).ok_or_else(|| LayoutError::CardNotFound(id.into()))?;
        if self.cards[idx].pinned { return Err(LayoutError::PinnedCardCannotMove(id.into())); }
        if new_col + self.cards[idx].col_span > self.grid_cols { return Err(LayoutError::OutOfBounds); }
        self.cards[idx].col = new_col;
        self.cards[idx].row = new_row;
        self.resolve_collisions(id);
        Ok(())
    }

    pub fn resize_card(&mut self, id: &str, new_col_span: u16, new_row_span: u16) -> Result<(), LayoutError> {
        let idx = self.cards.iter().position(|c| c.id == id).ok_or_else(|| LayoutError::CardNotFound(id.into()))?;
        if new_col_span < self.cards[idx].min_col_span || new_row_span < self.cards[idx].min_row_span {
            return Err(LayoutError::BelowMinSpan);
        }
        if self.cards[idx].col + new_col_span > self.grid_cols { return Err(LayoutError::OutOfBounds); }
        self.cards[idx].col_span = new_col_span;
        self.cards[idx].row_span = new_row_span;
        self.resolve_collisions(id);
        Ok(())
    }

    pub fn reset_to_default(&mut self) {
        self.cards = self.default_cards.clone();
        self.split_ratio = 0.5;
    }

    pub fn has_any_overlap(&self) -> bool {
        for i in 0..self.cards.len() {
            for j in (i + 1)..self.cards.len() {
                if self.cards[i].overlaps(&self.cards[j]) { return true; }
            }
        }
        false
    }

    fn resolve_collisions(&mut self, anchor_id: &str) {
        let mut changed = true;
        let mut guard = 0usize;
        while changed && guard < 256 {
            changed = false;
            guard += 1;
            let len = self.cards.len();
            for i in 0..len {
                for j in (i + 1)..len {
                    if self.cards[i].overlaps(&self.cards[j]) {
                        let push_j = if self.cards[j].id == anchor_id { false }
                            else if self.cards[i].id == anchor_id { true }
                            else { self.cards[j].row >= self.cards[i].row };
                        if push_j {
                            let nr = self.cards[i].row + self.cards[i].row_span;
                            if self.cards[j].row < nr { self.cards[j].row = nr; changed = true; }
                        } else {
                            let nr = self.cards[j].row + self.cards[j].row_span;
                            if self.cards[i].row < nr { self.cards[i].row = nr; changed = true; }
                        }
                    }
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn move_resize_zero_overlap_and_reset() {
        let c1 = CardRect::new("home.status", 0, 0, 6, 4, 2, 2, false);
        let c2 = CardRect::new("home.console", 6, 0, 6, 4, 2, 2, false);
        let mut wm = WindowLayout::new(12, vec![c1, c2]).unwrap();
        wm.move_card("home.status", 6, 0).unwrap();
        assert!(!wm.has_any_overlap());
        assert_eq!(wm.cards().iter().find(|c| c.id == "home.console").unwrap().row, 4);
        assert_eq!(wm.resize_card("home.status", 1, 2).unwrap_err(), LayoutError::BelowMinSpan);
        wm.set_split_ratio(0.99);
        assert!((wm.split_ratio() - 0.85).abs() < 1e-6);
        wm.reset_to_default();
        assert_eq!(wm.cards().iter().find(|c| c.id == "home.console").unwrap().row, 0);
    }
}
