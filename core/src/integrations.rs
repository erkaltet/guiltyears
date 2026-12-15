//! Account integrations that need the user's own credentials or a
//! platform sign-in flow. These are interfaces + documented stubs:
//! they report `NotConfigured` instead of pretending to work.

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum IntegrationError {
    NotConfigured(&'static str),
    Unsupported(&'static str),
}

pub trait Integration {
    fn name(&self) -> &'static str;
    fn is_configured(&self) -> bool;
}

/// Google account sign-in (library, likes, uploads). Needs the
/// Android account flow in the shell; core only tracks state.
#[derive(Debug, Default)]
pub struct GoogleSignIn {
    pub account_email: Option<String>,
}

impl Integration for GoogleSignIn {
    fn name(&self) -> &'static str {
        "google-sign-in"
    }
    fn is_configured(&self) -> bool {
        self.account_email.is_some()
    }
}

impl GoogleSignIn {
    pub fn require_account(&self) -> Result<&str, IntegrationError> {
        self.account_email
            .as_deref()
            .ok_or(IntegrationError::NotConfigured(
                "sign in with a Google account in the Android shell first",
            ))
    }
}

/// Spotify playlist import. Needs the user's Spotify app credentials
/// and OAuth flow; payload mapping lands once credentials exist.
#[derive(Debug, Default)]
pub struct SpotifyImport {
    pub client_id: Option<String>,
}

impl Integration for SpotifyImport {
    fn name(&self) -> &'static str {
        "spotify-import"
    }
    fn is_configured(&self) -> bool {
        self.client_id.is_some()
    }
}

impl SpotifyImport {
    pub fn import_playlist(&self, _playlist_url: &str) -> Result<Vec<String>, IntegrationError> {
        if !self.is_configured() {
            return Err(IntegrationError::NotConfigured(
                "Spotify client id / OAuth not configured",
            ));
        }
        Err(IntegrationError::Unsupported(
            "Spotify import mapping not implemented yet",
        ))
    }
}

/// Discord Rich Presence. Needs a Discord application id registered
/// by the user; presence payload shape is ready to fill in.
#[derive(Debug, Default)]
pub struct DiscordPresence {
    pub application_id: Option<String>,
}

impl Integration for DiscordPresence {
    fn name(&self) -> &'static str {
        "discord-presence"
    }
    fn is_configured(&self) -> bool {
        self.application_id.is_some()
    }
}

impl DiscordPresence {
    pub fn set_activity(&self, _details: &str, _state: &str) -> Result<(), IntegrationError> {
        if !self.is_configured() {
            return Err(IntegrationError::NotConfigured(
                "Discord application id not configured",
            ));
        }
        Err(IntegrationError::Unsupported(
            "Discord IPC transport lives in the shell, not implemented yet",
        ))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn stubs_report_not_configured() {
        assert!(GoogleSignIn::default().require_account().is_err());
        assert!(SpotifyImport::default().import_playlist("x").is_err());
        assert!(DiscordPresence::default().set_activity("a", "b").is_err());
        let g = GoogleSignIn {
            account_email: Some("user@example.com".into()),
        };
        assert!(g.is_configured());
        assert_eq!(g.require_account().unwrap(), "user@example.com");
    }
}
