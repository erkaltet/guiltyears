//! Cache policy: LRU eviction + TTL, clock injected for testability.
//!
//! The shell supplies `now_ms`; the core never reads a wall clock, so
//! policy decisions are deterministic and unit-testable.

use std::collections::{HashMap, VecDeque};
use std::hash::Hash;

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct CacheStats {
    pub hits: u64,
    pub misses: u64,
    pub evictions: u64,
    pub expirations: u64,
}

struct Entry<V> {
    value: V,
    expires_at_ms: i64,
}

pub struct LruTtlCache<K, V> {
    capacity: usize,
    ttl_ms: i64,
    map: HashMap<K, Entry<V>>,
    order: VecDeque<K>,
    stats: CacheStats,
}

impl<K: Eq + Hash + Clone, V: Clone> LruTtlCache<K, V> {
    pub fn new(capacity: usize, ttl_ms: i64) -> Self {
        Self {
            capacity: capacity.max(1),
            ttl_ms,
            map: HashMap::new(),
            order: VecDeque::new(),
            stats: CacheStats::default(),
        }
    }

    pub fn len(&self) -> usize {
        self.map.len()
    }

    pub fn is_empty(&self) -> bool {
        self.map.is_empty()
    }

    pub fn stats(&self) -> CacheStats {
        self.stats
    }

    fn touch(&mut self, key: &K) {
        self.order.retain(|k| k != key);
        self.order.push_back(key.clone());
    }

    pub fn put_at(&mut self, key: K, value: V, now_ms: i64) {
        let expires_at_ms = now_ms.saturating_add(self.ttl_ms);
        self.map.insert(
            key.clone(),
            Entry {
                value,
                expires_at_ms,
            },
        );
        self.touch(&key);
        while self.map.len() > self.capacity {
            match self.order.pop_front() {
                Some(oldest) => {
                    if self.map.remove(&oldest).is_some() {
                        self.stats.evictions += 1;
                    }
                }
                None => break,
            }
        }
    }

    pub fn get_at(&mut self, key: &K, now_ms: i64) -> Option<V> {
        match self.map.get(key) {
            None => {
                self.stats.misses += 1;
                None
            }
            Some(entry) if now_ms >= entry.expires_at_ms => {
                self.map.remove(key);
                self.order.retain(|k| k != key);
                self.stats.expirations += 1;
                self.stats.misses += 1;
                None
            }
            Some(entry) => {
                let value = entry.value.clone();
                self.touch(key);
                self.stats.hits += 1;
                Some(value)
            }
        }
    }

    pub fn invalidate(&mut self, key: &K) -> bool {
        self.order.retain(|k| k != key);
        self.map.remove(key).is_some()
    }

    pub fn clear(&mut self) {
        self.map.clear();
        self.order.clear();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn lru_eviction_and_ttl() {
        let mut c = LruTtlCache::new(2, 1_000);
        c.put_at("a", 1, 0);
        c.put_at("b", 2, 0);
        assert_eq!(c.get_at(&"a", 10), Some(1)); // a now most-recent
        c.put_at("c", 3, 20); // evicts b
        assert_eq!(c.get_at(&"b", 30), None);
        assert_eq!(c.get_at(&"a", 30), Some(1));
        assert_eq!(c.stats().evictions, 1);
        // TTL: a stored at 0 with 1000ms ttl expires at 1000.
        assert_eq!(c.get_at(&"a", 1_000), None);
        assert_eq!(c.stats().expirations, 1);
        assert!(c.stats().hits >= 2 && c.stats().misses >= 2);
    }

    #[test]
    fn overwrite_and_invalidate() {
        let mut c = LruTtlCache::new(4, 10_000);
        c.put_at("k", 1, 0);
        c.put_at("k", 2, 5_000);
        assert_eq!(c.len(), 1);
        assert_eq!(c.get_at(&"k", 14_999), Some(2));
        assert!(c.invalidate(&"k"));
        assert!(!c.invalidate(&"k"));
        assert!(c.is_empty());
    }
}
