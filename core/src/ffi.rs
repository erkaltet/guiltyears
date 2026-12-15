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
/// `{"op":"parse_search","json":"...innertube json..."}`.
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
                        "words": l.words.iter()
                            .map(|w| json!({ "time_ms": w.time_ms, "text": w.text }))
                            .collect::<Vec<_>>(),
                    })
                })
                .collect();
            json!({ "ok": true, "offset_ms": lyrics.offset_ms, "lines": lines })
        }
        Some("parse_search") => {
            let text = request.get("json").and_then(Value::as_str).unwrap_or("");
            match crate::innertube::parse_search_json(text) {
                Ok(r) => json!({
                    "ok": true,
                    "tracks": r.tracks.iter().map(|t| json!({
                        "id": t.id, "title": t.title,
                        "artists": t.artists.iter().map(|a| a.name.clone()).collect::<Vec<_>>(),
                        "album": t.album.as_ref().map(|a| a.title.clone()),
                        "duration_ms": t.duration_ms,
                        "thumbnail_url": t.thumbnail_url,
                        "explicit": t.explicit,
                    })).collect::<Vec<_>>(),
                    "albums": r.albums.iter().map(|a| json!({
                        "id": a.id, "title": a.title, "year": a.year,
                    })).collect::<Vec<_>>(),
                    "artists": r.artists.iter().map(|a| json!({
                        "id": a.id, "name": a.name,
                    })).collect::<Vec<_>>(),
                    "playlists": r.playlists.iter().map(|p| json!({
                        "id": p.id, "title": p.title, "track_count": p.track_count,
                    })).collect::<Vec<_>>(),
                    "continuation": r.continuation,
                }),
                Err(e) => json!({ "ok": false, "error": format!("{e:?}") }),
            }
        }
        _ => json!({ "ok": false, "error": "unknown op" }),
    }
}

/// # Safety
/// `request` must be a valid NUL-terminated UTF-8 C string or null.
/// The returned pointer must be freed with [`guiltyears_free`].
#[no_mangle]
pub unsafe extern "C" fn guiltyears_call(request: *const c_char) -> *mut c_char {
    let response = if request.is_null() {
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
    };
    CString::new(response.to_string())
        .map(CString::into_raw)
        .unwrap_or(std::ptr::null_mut())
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
