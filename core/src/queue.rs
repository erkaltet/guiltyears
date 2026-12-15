//! Pure-logic play queue: order, repeat, deterministic shuffle.
//!
//! The queue owns ordering only; the Android shell owns playback.
//! Entries carry stable ids so shuffle/unshuffle and mutations keep
//! the current track valid even with duplicate items.

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub enum RepeatMode {
    #[default]
    Off,
    All,
    One,
}

#[derive(Debug, Clone)]
struct Entry<T> {
    id: u64,
    item: T,
}

#[derive(Debug, Clone)]
pub struct PlayQueue<T> {
    entries: Vec<Entry<T>>,
    /// Entry ids in base (unshuffled) order.
    base_order: Vec<u64>,
    current: Option<usize>,
    repeat: RepeatMode,
    shuffled: bool,
    next_id: u64,
}

impl<T: Clone> Default for PlayQueue<T> {
    fn default() -> Self {
        Self::new()
    }
}

impl<T: Clone> PlayQueue<T> {
    pub fn new() -> Self {
        Self {
            entries: Vec::new(),
            base_order: Vec::new(),
            current: None,
            repeat: RepeatMode::Off,
            shuffled: false,
            next_id: 1,
        }
    }

    pub fn from_items(items: Vec<T>) -> Self {
        let mut q = Self::new();
        for item in items {
            q.push(item);
        }
        q
    }

    pub fn len(&self) -> usize {
        self.entries.len()
    }

    pub fn is_empty(&self) -> bool {
        self.entries.is_empty()
    }

    pub fn items(&self) -> Vec<T> {
        self.entries.iter().map(|e| e.item.clone()).collect()
    }

    pub fn current_index(&self) -> Option<usize> {
        self.current
    }

    pub fn current(&self) -> Option<&T> {
        self.current
            .and_then(|i| self.entries.get(i))
            .map(|e| &e.item)
    }

    pub fn repeat(&self) -> RepeatMode {
        self.repeat
    }

    pub fn set_repeat(&mut self, mode: RepeatMode) {
        self.repeat = mode;
    }

    pub fn is_shuffled(&self) -> bool {
        self.shuffled
    }

    fn alloc(&mut self, item: T) -> Entry<T> {
        let id = self.next_id;
        self.next_id += 1;
        Entry { id, item }
    }

    pub fn push(&mut self, item: T) {
        let entry = self.alloc(item);
        self.base_order.push(entry.id);
        self.entries.push(entry);
        if self.current.is_none() {
            self.current = Some(0);
        }
    }

    /// Insert right after the current track ("play next"). In base
    /// order it also lands after the current track.
    pub fn insert_next(&mut self, item: T) {
        let entry = self.alloc(item);
        match self.current {
            None => {
                self.base_order.push(entry.id);
                self.entries.push(entry);
                self.current = Some(0);
            }
            Some(cur) => {
                let cur_id = self.entries[cur].id;
                if let Some(pos) = self.base_order.iter().position(|id| *id == cur_id) {
                    self.base_order.insert(pos + 1, entry.id);
                } else {
                    self.base_order.push(entry.id);
                }
                self.entries.insert(cur + 1, entry);
            }
        }
    }

    pub fn remove(&mut self, index: usize) -> Option<T> {
        if index >= self.entries.len() {
            return None;
        }
        let entry = self.entries.remove(index);
        self.base_order.retain(|id| *id != entry.id);
        self.current = match self.current {
            None => None,
            Some(_) if self.entries.is_empty() => None,
            Some(cur) if index < cur => Some(cur - 1),
            Some(cur) if index == cur => Some(cur.min(self.entries.len() - 1)),
            Some(cur) => Some(cur),
        };
        Some(entry.item)
    }

    /// Manual reorder. The reordered play order becomes the new base
    /// order, so a later unshuffle returns this order.
    pub fn move_item(&mut self, from: usize, to: usize) -> bool {
        if from >= self.entries.len() || to >= self.entries.len() {
            return false;
        }
        if from == to {
            return true;
        }
        let cur_id = self.current.map(|i| self.entries[i].id);
        let entry = self.entries.remove(from);
        self.entries.insert(to, entry);
        self.base_order = self.entries.iter().map(|e| e.id).collect();
        self.shuffled = false;
        self.current = cur_id.and_then(|id| self.entries.iter().position(|e| e.id == id));
        true
    }

    pub fn jump_to(&mut self, index: usize) -> Option<&T> {
        if index >= self.entries.len() {
            return None;
        }
        self.current = Some(index);
        self.current()
    }

    /// Advance. Repeat-one replays the current track; at the end,
    /// repeat-all wraps, otherwise returns `None` and stays put.
    pub fn next_track(&mut self) -> Option<&T> {
        let cur = self.current?;
        if self.repeat == RepeatMode::One {
            return self.current();
        }
        if cur + 1 < self.entries.len() {
            self.current = Some(cur + 1);
        } else if self.repeat == RepeatMode::All && !self.entries.is_empty() {
            self.current = Some(0);
        } else {
            return None;
        }
        self.current()
    }

    /// Step back. Repeat-one does not trap previous; repeat-all wraps.
    pub fn previous_track(&mut self) -> Option<&T> {
        let cur = self.current?;
        if cur > 0 {
            self.current = Some(cur - 1);
        } else if self.repeat == RepeatMode::All && !self.entries.is_empty() {
            self.current = Some(self.entries.len() - 1);
        } else {
            return None;
        }
        self.current()
    }

    /// Deterministic shuffle (xorshift64* + Fisher-Yates). The current
    /// track stays pinned at its index; everything else shuffles.
    pub fn shuffle(&mut self, seed: u64) {
        if self.entries.len() < 2 {
            self.shuffled = true;
            return;
        }
        let mut state = if seed == 0 {
            0x9E37_79B9_7F4A_7C15
        } else {
            seed
        };
        let mut rand = move || {
            state ^= state >> 12;
            state ^= state << 25;
            state ^= state >> 27;
            state.wrapping_mul(0x2545_F491_4F6C_DD1D)
        };
        let pinned = self.current;
        let mut movable: Vec<usize> = (0..self.entries.len())
            .filter(|i| Some(*i) != pinned)
            .collect();
        for i in (1..movable.len()).rev() {
            let j = (rand() % (i as u64 + 1)) as usize;
            movable.swap(i, j);
        }
        let old = std::mem::take(&mut self.entries);
        let mut slots: Vec<Option<Entry<T>>> = old.into_iter().map(Some).collect();
        let mut result: Vec<Entry<T>> = Vec::with_capacity(slots.len());
        let mut movable_iter = movable.iter();
        // Rebuild: pinned slot keeps its entry; other slots take the
        // shuffled movable entries in order.
        let movable_entries: Vec<Entry<T>> = {
            let mut v = Vec::new();
            for idx in movable.iter() {
                if let Some(e) = slots[*idx].take() {
                    v.push(e);
                }
            }
            v
        };
        let mut movable_entries = movable_entries.into_iter();
        for slot in slots.iter_mut() {
            if slot.is_some() {
                result.push(slot.take().expect("pinned entry"));
            } else {
                let _ = movable_iter.next();
                result.push(movable_entries.next().expect("movable entry"));
            }
        }
        self.entries = result;
        self.shuffled = true;
    }

    /// Restore base order; current track follows its entry.
    pub fn unshuffle(&mut self) {
        if !self.shuffled {
            return;
        }
        let cur_id = self.current.map(|i| self.entries[i].id);
        let mut by_id: std::collections::HashMap<u64, Entry<T>> = std::mem::take(&mut self.entries)
            .into_iter()
            .map(|e| (e.id, e))
            .collect();
        self.entries = self
            .base_order
            .iter()
            .filter_map(|id| by_id.remove(id))
            .collect();
        self.current = cur_id.and_then(|id| self.entries.iter().position(|e| e.id == id));
        self.shuffled = false;
    }

    pub fn clear(&mut self) {
        self.entries.clear();
        self.base_order.clear();
        self.current = None;
        self.shuffled = false;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn basic_flow_and_repeat() {
        let mut q = PlayQueue::from_items(vec!["a", "b", "c"]);
        assert_eq!(q.current(), Some(&"a"));
        assert_eq!(q.next_track(), Some(&"b"));
        assert_eq!(q.next_track(), Some(&"c"));
        assert_eq!(q.next_track(), None);
        assert_eq!(q.current(), Some(&"c"));
        q.set_repeat(RepeatMode::All);
        assert_eq!(q.next_track(), Some(&"a"));
        assert_eq!(q.previous_track(), Some(&"c"));
        q.set_repeat(RepeatMode::One);
        assert_eq!(q.next_track(), Some(&"c"));
        assert_eq!(q.previous_track(), Some(&"b"));
    }

    #[test]
    fn mutations_keep_current_valid() {
        let mut q = PlayQueue::from_items(vec!["a", "b", "c", "d"]);
        q.jump_to(2);
        q.insert_next("x");
        assert_eq!(q.items(), vec!["a", "b", "c", "x", "d"]);
        assert_eq!(q.current(), Some(&"c"));
        assert_eq!(q.remove(0), Some("a"));
        assert_eq!(q.current(), Some(&"c"));
        assert_eq!(q.current_index(), Some(1));
        assert_eq!(q.remove(1), Some("c"));
        assert_eq!(q.current(), Some(&"x"));
        q.move_item(2, 0);
        assert_eq!(q.current(), Some(&"x"));
        let mut empty: PlayQueue<i32> = PlayQueue::new();
        empty.insert_next(7);
        assert_eq!(empty.current(), Some(&7));
        assert_eq!(empty.remove(0), Some(7));
        assert_eq!(empty.current(), None);
        assert_eq!(empty.next_track(), None);
    }

    #[test]
    fn shuffle_unshuffle_roundtrip() {
        let items: Vec<i32> = (0..20).collect();
        let mut q = PlayQueue::from_items(items.clone());
        q.jump_to(5);
        q.shuffle(42);
        assert!(q.is_shuffled());
        assert_eq!(q.current(), Some(&5));
        assert_eq!(q.current_index(), Some(5));
        let mut sorted = q.items();
        sorted.sort_unstable();
        assert_eq!(sorted, items);
        assert_ne!(q.items(), items);
        q.unshuffle();
        assert!(!q.is_shuffled());
        assert_eq!(q.items(), items);
        assert_eq!(q.current(), Some(&5));
        assert_eq!(q.current_index(), Some(5));
        // Same seed, same shuffle.
        let mut q2 = PlayQueue::from_items(items);
        q2.jump_to(5);
        q2.shuffle(42);
        q.shuffle(42);
        assert_eq!(q.items(), q2.items());
    }

    #[test]
    fn duplicates_survive_shuffle() {
        let mut q = PlayQueue::from_items(vec!["x", "x", "y"]);
        q.jump_to(1);
        q.shuffle(7);
        q.unshuffle();
        assert_eq!(q.items(), vec!["x", "x", "y"]);
        assert_eq!(q.current_index(), Some(1));
    }
}
