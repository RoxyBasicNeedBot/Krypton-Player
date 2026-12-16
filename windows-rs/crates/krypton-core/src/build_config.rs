include!(concat!(env!("OUT_DIR"), "/build_config_gen.rs"));

/// Returns `true` when `ARCH_API_URL` is configured with a real, non-placeholder gateway URL.
pub fn is_gateway_configured() -> bool {
    let url = ARCH_API_URL.trim();
    if url.is_empty() {
        return false;
    }
    let lower = url.to_ascii_lowercase();
    !lower.contains("streamlit.app")
        && !lower.contains("onrender.com")
        && !lower.contains("your-worker.domain.workers.dev")
        && !lower.contains("example.com")
}

/// Returns `true` when a non-empty Sentry DSN was baked at compile time.
pub fn is_sentry_configured() -> bool {
    !SENTRY_DSN.trim().is_empty()
}

/// Returns the normalized Arch API gateway base URL when configured.
pub fn gateway_base_url() -> Option<&'static str> {
    if is_gateway_configured() {
        Some(ARCH_API_URL)
    } else {
        None
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn build_config_version_and_update_flags_are_valid() {
        assert!(!APP_VERSION_NAME.trim().is_empty());
        assert!(APP_VERSION_CODE > 0);
        if cfg!(feature = "store-msix") {
            assert!(!ENABLE_SELF_UPDATE);
        }
    }

    #[test]
    fn gateway_helper_matches_constant() {
        assert_eq!(gateway_base_url().is_some(), is_gateway_configured());
    }
}
