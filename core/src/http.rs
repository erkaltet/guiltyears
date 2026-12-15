//! Thin HTTP boundary + InnerTube search client.
//!
//! The core never opens sockets: the Android shell implements
//! [`HttpClient`] with its own stack, tests use [`StubHttpClient`].
//! Endpoint and API key are supplied by the shell; nothing is
//! hardcoded and no account credentials live in the core.

use crate::innertube::{parse_search_response, ParseError};
use crate::model::SearchResults;
use serde_json::{json, Value};
use std::collections::VecDeque;

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum HttpError {
    Transport(String),
    Status(u16),
    Parse(String),
}

impl From<ParseError> for HttpError {
    fn from(e: ParseError) -> Self {
        match e {
            ParseError::InvalidJson(m) => HttpError::Parse(m),
        }
    }
}

pub trait HttpClient {
    fn post_json(
        &self,
        url: &str,
        body: &Value,
        headers: &[(String, String)],
    ) -> Result<Value, HttpError>;
}

/// Offline stub: returns queued responses and records requests.
#[derive(Default)]
pub struct StubHttpClient {
    pub responses: std::cell::RefCell<VecDeque<Result<Value, HttpError>>>,
    pub requests: std::cell::RefCell<Vec<(String, Value)>>,
}

impl StubHttpClient {
    pub fn with_response(response: Value) -> Self {
        let stub = Self::default();
        stub.responses.borrow_mut().push_back(Ok(response));
        stub
    }
}

impl HttpClient for StubHttpClient {
    fn post_json(
        &self,
        url: &str,
        body: &Value,
        _headers: &[(String, String)],
    ) -> Result<Value, HttpError> {
        self.requests
            .borrow_mut()
            .push((url.to_string(), body.clone()));
        self.responses
            .borrow_mut()
            .pop_front()
            .unwrap_or_else(|| Err(HttpError::Transport("no stubbed response".into())))
    }
}

/// Search client speaking the InnerTube request shape. Live behavior
/// is unverified until run against the real service with a key the
/// shell provides; parsing is covered by fixture tests.
pub struct SearchClient<C: HttpClient> {
    http: C,
    endpoint: String,
    api_key: String,
    locale: String,
}

impl<C: HttpClient> SearchClient<C> {
    pub fn new(http: C, endpoint: impl Into<String>, api_key: impl Into<String>) -> Self {
        Self {
            http,
            endpoint: endpoint.into(),
            api_key: api_key.into(),
            locale: "en".into(),
        }
    }

    pub fn with_locale(mut self, locale: impl Into<String>) -> Self {
        self.locale = locale.into();
        self
    }

    fn context(&self) -> Value {
        json!({
            "context": {
                "client": {
                    "clientName": "WEB_REMIX",
                    "clientVersion": "1.0",
                    "hl": self.locale,
                }
            }
        })
    }

    pub fn search(&self, query: &str) -> Result<SearchResults, HttpError> {
        let mut body = self.context();
        body["query"] = json!(query);
        let url = format!(
            "{}/search?key={}",
            self.endpoint.trim_end_matches('/'),
            self.api_key
        );
        let response = self.http.post_json(&url, &body, &[])?;
        Ok(parse_search_response(&response))
    }

    pub fn search_continuation(&self, token: &str) -> Result<SearchResults, HttpError> {
        let mut body = self.context();
        body["continuation"] = json!(token);
        let url = format!(
            "{}/search?key={}",
            self.endpoint.trim_end_matches('/'),
            self.api_key
        );
        let response = self.http.post_json(&url, &body, &[])?;
        Ok(parse_search_response(&response))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn search_roundtrip_offline() {
        let fixture = json!({"contents": []});
        let client = SearchClient::new(
            StubHttpClient::with_response(fixture),
            "https://example.invalid/youtubei/v1/",
            "TEST_KEY",
        );
        let results = client.search("midnight").unwrap();
        assert!(results.is_empty());
    }

    #[test]
    fn transport_error_propagates() {
        let stub = StubHttpClient::default();
        stub.responses
            .borrow_mut()
            .push_back(Err(HttpError::Status(403)));
        let client = SearchClient::new(stub, "https://example.invalid", "K");
        assert_eq!(client.search("x"), Err(HttpError::Status(403)));
    }
}
