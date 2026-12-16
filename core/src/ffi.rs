//! Coarse FFI boundary: one JSON request in, one JSON response out.
//!
//! The Android shell crosses JNI once per batch operation instead of
//! per tiny call. A small C++ JNI shim in the Android project forwards
//! to [`guiltyears_call`]; responses are freed with [`guiltyears_free`].

use serde_json::{json, Value};
use std::ffi::{c_char, CStr, CString};

/// Dispatch one operation. Pure and unit-testable without FFI.
///
/// Requests: `{"op":"version"}`, `{"op":"normalize","text":"..."}`,
/// `{"op":"rank","query":"...","candidates":["...", ...]}`,
/// `{"op":"parse_lyrics","text":"...lrc..."}`,
/// `{"op":"parse_search","json":"...innertube json..."}`,
/// `{"op":"queue","items":["id",...],"current":0,"repeat":"off|all|one",
///   "shuffled":false,"action":"state|next|previous|jump|shuffle|unshuffle|remove|move|insert_next",
///   "index":0,"to":1,"item":"id","seed":42}` — stateless queue plan:
///   the shell sends its queue, core returns the new order/current.
pub fn dispatch(request: &Value) -> Value {
    match request.get("op").and_then(Value::as_str) {
        Some("version") => json!({ "ok": true, "version": crate::version() }),
        Some("normalize") => {
            let text = request.get("text").and_then(Value::as_str).unwrap_or("");
            json!({ "ok": true, "normalized": crate::text::normalize(text) })
        }
        Some("rank") => {
            let query = request.get("query").and_then(Value::as_str).unwrap_or("");
            let candidates: Vec<&str> = request
                .get("candidates")
                .and_then(Value::as_array)
                .map(|a| a.iter().filter_map(Value::as_str).collect())
                .unwrap_or_default();
            let ranked: Vec<Value> = crate::text::rank_candidates(query, &candidates)
                .iter()
                .map(|c| json!({ "index": c.index, "score": c.score }))
                .collect();
            json!({ "ok": true, "ranked": ranked })
        }
        Some("parse_lyrics") => {
            let text = request.get("text").and_then(Value::as_str).unwrap_or("");
            let lyrics = crate::lyrics::Lyrics::parse(text);
            let lines: Vec<Value> = lyrics
                .lines
                .iter()
                .map(|l| {
                    json!({
                        "time_ms": l.time_ms,
                        "text": l.text,
                        "singer": l.singer,
                        "alignment_end": l.alignment_end,
                        "words": l.words.iter()
                            .map(|w| json!({
                                "time_ms": w.time_ms, "text": w.text, "raw": w.raw,
                            }))
                            .collect::<Vec<_>>(),
                    })
                })
                .collect();
            json!({ "ok": true, "offset_ms": lyrics.offset_ms, "lines": lines })
        }
        Some("parse_search") => {
            let text = request.get("json").and_then(Value::as_str).unwrap_or("");
            let include_videos = request
                .get("include_videos")
                .and_then(Value::as_bool)
                .unwrap_or(false);
            match serde_json::from_str::<Value>(text) {
                Ok(root) => {
                    let page = crate::search_page::parse_search_page(&root, include_videos);
                    json!({
                        "ok": true,
                        "rows": page.rows.iter().map(search_row_json).collect::<Vec<_>>(),
                        "continuation": page.continuation,
                    })
                }
                Err(e) => json!({ "ok": false, "error": e.to_string() }),
            }
        }
        Some("queue") => queue_op(request),
        _ => json!({ "ok": false, "error": "unknown op" }),
    }
}

fn search_row_json(row: &crate::search_page::SearchRow) -> Value {
    use crate::search_page::SearchRow;
    match row {
        SearchRow::TopTrack(song) => json!({ "kind": "top_track", "song": search_song_json(song) }),
        SearchRow::Track(song) => json!({ "kind": "track", "song": search_song_json(song) }),
        SearchRow::Browse(item) => json!({
            "kind": "browse",
            "browse_id": item.browse_id,
            "title": item.title,
            "subtitle": item.subtitle,
            "thumbnail_url": item.thumbnail_url,
            "browse_type": item.browse_type,
        }),
    }
}

fn search_song_json(song: &crate::search_page::SearchSong) -> Value {
    json!({
        "video_id": song.video_id,
        "title": song.title,
        "artist": song.artist,
        "artist_segment": song.artist_segment,
        "thumbnail_url": song.thumbnail_url,
        "duration_text": song.duration_text,
        "artist_id": song.artist_id,
        "artists": song.artists.iter()
            .map(|a| json!({ "name": a.name, "browse_id": a.id }))
            .collect::<Vec<_>>(),
        "album_id": song.album_id,
        "album_name": song.album_name,
        "is_video": song.is_video,
        "is_podcast": song.is_podcast,
        "is_explicit": song.is_explicit,
        "set_video_id": song.set_video_id,
        "feedback_token": song.feedback_token,
        "private_upload": song.private_upload,
    })
}

fn queue_op(request: &Value) -> Value {
    use crate::queue::{PlayQueue, RepeatMode};
    let items: Vec<String> = request
        .get("items")
        .and_then(Value::as_array)
        .map(|a| {
            a.iter()
                .filter_map(Value::as_str)
                .map(str::to_string)
                .collect()
        })
        .unwrap_or_default();
    let mut q = PlayQueue::from_items(items);
    if let Some(cur) = request.get("current").and_then(Value::as_u64) {
        q.jump_to(cur as usize);
    }
    q.set_repeat(match request.get("repeat").and_then(Value::as_str) {
        Some("all") => RepeatMode::All,
        Some("one") => RepeatMode::One,
        _ => RepeatMode::Off,
    });
    // `items` is the play order the shell is showing; `base_items` is
    // the unshuffled order, needed only to unshuffle statelessly.
    let mut shuffled = request
        .get("shuffled")
        .and_then(Value::as_bool)
        .unwrap_or(false);
    let index = request.get("index").and_then(Value::as_u64).unwrap_or(0) as usize;
    match request
        .get("action")
        .and_then(Value::as_str)
        .unwrap_or("state")
    {
        "next" => {
            q.next_track();
        }
        "previous" => {
            q.previous_track();
        }
        "jump" => {
            q.jump_to(index);
        }
        "shuffle" => {
            q.shuffle(request.get("seed").and_then(Value::as_u64).unwrap_or(42));
            shuffled = true;
        }
        "unshuffle" => {
            if let Some(base) = request.get("base_items").and_then(Value::as_array) {
                let cur_id = q.current().cloned();
                let base: Vec<String> = base
                    .iter()
                    .filter_map(Value::as_str)
                    .map(str::to_string)
                    .collect();
                let pos = cur_id.and_then(|id| base.iter().position(|b| *b == id));
                q = PlayQueue::from_items(base);
                if let Some(pos) = pos {
                    q.jump_to(pos);
                }
            }
            shuffled = false;
        }
        "remove" => {
            q.remove(index);
        }
        "move" => {
            let to = request.get("to").and_then(Value::as_u64).unwrap_or(0) as usize;
            q.move_item(index, to);
            shuffled = false;
        }
        "insert_next" => {
            if let Some(item) = request.get("item").and_then(Value::as_str) {
                q.insert_next(item.to_string());
            }
        }
        "push" => {
            if let Some(item) = request.get("item").and_then(Value::as_str) {
                q.push(item.to_string());
            }
        }
        _ => {}
    }
    json!({
        "ok": true,
        "items": q.items(),
        "current": q.current_index(),
        "repeat": match q.repeat() {
            RepeatMode::All => "all",
            RepeatMode::One => "one",
            RepeatMode::Off => "off",
        },
        "shuffled": shuffled,
    })
}

/// # Safety
/// `request` must be a valid NUL-terminated UTF-8 C string or null.
/// The returned pointer must be freed with [`guiltyears_free`].
#[no_mangle]
pub unsafe extern "C" fn guiltyears_call(request: *const c_char) -> *mut c_char {
    // A core panic must come back as an error the shell can fall
    // back from, never as a process abort mid-playback.
    let response = match std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| dispatch_c(request))) {
        Ok(response) => response,
        Err(_) => json!({ "ok": false, "error": "core panic" }),
    };
    CString::new(response.to_string())
        .map(CString::into_raw)
        .unwrap_or(std::ptr::null_mut())
}

/// # Safety
/// Same contract as [`guiltyears_call`].
unsafe fn dispatch_c(request: *const c_char) -> Value {
    if request.is_null() {
        json!({ "ok": false, "error": "null request" })
    } else {
        // SAFETY: caller guarantees a valid C string.
        match unsafe { CStr::from_ptr(request) }.to_str() {
            Ok(s) => match serde_json::from_str::<Value>(s) {
                Ok(v) => dispatch(&v),
                Err(e) => json!({ "ok": false, "error": e.to_string() }),
            },
            Err(_) => json!({ "ok": false, "error": "invalid utf-8" }),
        }
    }
}

/// # Safety
/// `ptr` must come from [`guiltyears_call`] and be freed at most once.
#[no_mangle]
pub unsafe extern "C" fn guiltyears_free(ptr: *mut c_char) {
    if !ptr.is_null() {
        // SAFETY: pointer came from CString::into_raw in guiltyears_call.
        drop(unsafe { CString::from_raw(ptr) });
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dispatch_ops() {
        assert_eq!(dispatch(&json!({"op": "version"}))["ok"], true);
        let r = dispatch(&json!({"op": "normalize", "text": "Beyoncé"}));
        assert_eq!(r["normalized"], "beyonce");
        let r = dispatch(&json!({
            "op": "rank", "query": "daft punk",
            "candidates": ["Metallica", "Daft Punk"]
        }));
        assert_eq!(r["ranked"][0]["index"], 1);
        let r = dispatch(&json!({"op": "parse_lyrics", "text": "[00:01.00]hi"}));
        assert_eq!(r["lines"][0]["time_ms"], 1000);
        assert_eq!(dispatch(&json!({"op": "nope"}))["ok"], false);
        let r = dispatch(&json!({"op": "queue", "items": ["a", "b", "c"],
            "current": 0, "action": "next"}));
        assert_eq!(r["current"], 1);
        let r = dispatch(&json!({"op": "queue", "items": ["a", "b"],
            "current": 1, "repeat": "all", "action": "next"}));
        assert_eq!(r["current"], 0);
        let r = dispatch(&json!({"op": "queue", "items": ["a", "b", "c", "d"],
            "current": 0, "action": "shuffle", "seed": 7}));
        assert_eq!(r["shuffled"], true);
        assert_eq!(r["items"].as_array().unwrap().len(), 4);
    }

    #[test]
    fn c_abi_roundtrip() {
        let req = CString::new(r#"{"op":"normalize","text":"Sigur Rós"}"#).unwrap();
        // SAFETY: req is a valid C string; response freed once.
        unsafe {
            let ptr = guiltyears_call(req.as_ptr());
            assert!(!ptr.is_null());
            let out = CStr::from_ptr(ptr).to_str().unwrap().to_string();
            guiltyears_free(ptr);
            assert!(out.contains("sigur ros"));
            let null_out = guiltyears_call(std::ptr::null());
            assert!(!null_out.is_null());
            guiltyears_free(null_out);
        }
    }
}
