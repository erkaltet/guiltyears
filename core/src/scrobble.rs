//! Scrobble payload builders for the public Last.fm and
//! ListenBrainz submission formats. Building only: sending needs the
//! user's own API credentials, supplied by the shell at runtime.

use md5::{Digest, Md5};
use serde_json::{json, Value};
use std::collections::BTreeMap;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Scrobble {
    pub artist: String,
    pub track: String,
    pub album: Option<String>,
    pub album_artist: Option<String>,
    pub duration_s: Option<u32>,
    /// Unix seconds when playback started.
    pub timestamp: i64,
}

impl Scrobble {
    /// Common scrobble eligibility: track longer than 30s and played
    /// at least half or 4 minutes, whichever comes first.
    pub fn is_eligible(duration_s: u32, played_s: u32) -> bool {
        duration_s > 30 && (played_s * 2 >= duration_s || played_s >= 240)
    }

    fn validate(&self) -> Result<(), &'static str> {
        if self.artist.trim().is_empty() || self.track.trim().is_empty() {
            return Err("artist and track are required");
        }
        if self.timestamp <= 0 {
            return Err("timestamp must be positive unix seconds");
        }
        Ok(())
    }

    /// Last.fm `track.scrobble` parameters, signed. `api_key`,
    /// `session_key` and `secret` are the user's own credentials.
    pub fn lastfm_params(
        &self,
        api_key: &str,
        session_key: &str,
        secret: &str,
    ) -> Result<BTreeMap<String, String>, &'static str> {
        self.validate()?;
        let mut p = BTreeMap::new();
        p.insert("method".into(), "track.scrobble".into());
        p.insert("api_key".into(), api_key.into());
        p.insert("sk".into(), session_key.into());
        p.insert("artist".into(), self.artist.clone());
        p.insert("track".into(), self.track.clone());
        p.insert("timestamp".into(), self.timestamp.to_string());
        if let Some(album) = &self.album {
            p.insert("album".into(), album.clone());
        }
        if let Some(aa) = &self.album_artist {
            p.insert("albumArtist".into(), aa.clone());
        }
        if let Some(d) = self.duration_s {
            p.insert("duration".into(), d.to_string());
        }
        let sig = lastfm_signature(&p, secret);
        p.insert("api_sig".into(), sig);
        p.insert("format".into(), "json".into());
        Ok(p)
    }

    /// ListenBrainz submit-listens payload for one finished listen.
    pub fn listenbrainz_payload(&self) -> Result<Value, &'static str> {
        self.validate()?;
        Ok(json!({
            "listen_type": "single",
            "payload": [self.listenbrainz_entry()],
        }))
    }

    /// ListenBrainz "playing now" payload (no timestamp).
    pub fn listenbrainz_now_playing(&self) -> Result<Value, &'static str> {
        if self.artist.trim().is_empty() || self.track.trim().is_empty() {
            return Err("artist and track are required");
        }
        let mut entry = self.listenbrainz_entry();
        entry
            .as_object_mut()
            .expect("entry is object")
            .remove("listened_at");
        Ok(json!({ "listen_type": "playing_now", "payload": [entry] }))
    }

    fn listenbrainz_entry(&self) -> Value {
        let mut meta = json!({
            "artist_name": self.artist,
            "track_name": self.track,
        });
        if let Some(album) = &self.album {
            meta["release_name"] = json!(album);
        }
        if let Some(d) = self.duration_s {
            meta["additional_info"] = json!({ "duration": d });
        }
        json!({ "listened_at": self.timestamp, "track_metadata": meta })
    }
}

/// Last.fm API signature: MD5 of sorted `key+value` pairs (excluding
/// `format`/`callback`) followed by the shared secret.
pub fn lastfm_signature(params: &BTreeMap<String, String>, secret: &str) -> String {
    let mut base = String::new();
    for (k, v) in params {
        if k != "format" && k != "callback" && k != "api_sig" {
            base.push_str(k);
            base.push_str(v);
        }
    }
    base.push_str(secret);
    format!("{:x}", Md5::digest(base.as_bytes()))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample() -> Scrobble {
        Scrobble {
            artist: "The Examples".into(),
            track: "Midnight Run".into(),
            album: Some("Night Drive".into()),
            album_artist: None,
            duration_s: Some(225),
            timestamp: 1_700_000_000,
        }
    }

    #[test]
    fn eligibility() {
        assert!(!Scrobble::is_eligible(30, 30));
        assert!(Scrobble::is_eligible(225, 113));
        assert!(!Scrobble::is_eligible(225, 60));
        assert!(Scrobble::is_eligible(900, 240));
    }

    #[test]
    fn lastfm_signed_params() {
        let p = sample().lastfm_params("KEY", "SK", "SECRET").unwrap();
        assert_eq!(p["method"], "track.scrobble");
        assert_eq!(p["timestamp"], "1700000000");
        assert_eq!(p["api_sig"].len(), 32);
        // Signature is stable and excludes format.
        assert_eq!(p["api_sig"], lastfm_signature(&p, "SECRET"));
    }

    #[test]
    fn listenbrainz_shapes() {
        let v = sample().listenbrainz_payload().unwrap();
        assert_eq!(v["listen_type"], "single");
        assert_eq!(v["payload"][0]["listened_at"], 1_700_000_000);
        assert_eq!(
            v["payload"][0]["track_metadata"]["release_name"],
            "Night Drive"
        );
        let np = sample().listenbrainz_now_playing().unwrap();
        assert_eq!(np["listen_type"], "playing_now");
        assert!(np["payload"][0].get("listened_at").is_none());
    }

    #[test]
    fn validation() {
        let mut s = sample();
        s.artist = " ".into();
        assert!(s.listenbrainz_payload().is_err());
        let mut s = sample();
        s.timestamp = 0;
        assert!(s.lastfm_params("k", "sk", "secret").is_err());
    }
}
