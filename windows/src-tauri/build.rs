fn main() {
    use std::io::Read;
    let dll = std::path::Path::new("binaries/libmpv-2.dll");
    // Ensure build.rs re-runs on every build so archive extractors (7z/tar)
    // preserving old modification timestamps (mtime) when unpacking libmpv-2.dll
    // never leave a stale LMPV_PACKAGED_MPV_HASH in the compiled binary.
    println!("cargo:rerun-if-changed=binaries/libmpv-2.dll");
    println!("cargo:rerun-if-changed=../scripts/animejanai-dependencies.json");
    println!("cargo:rerun-if-env-changed=LMPV_FORCE_MPV_HASH_RECALC");
    println!("cargo:rerun-if-env-changed=SENTRY_DSN");
    println!("cargo:rerun-if-env-changed=ARCH_API_URL");
    println!("cargo:rerun-if-env-changed=ARCH_CLIENT_KEY");
    println!("cargo:rerun-if-env-changed=TMDB_API_KEY");
    println!("cargo:rerun-if-env-changed=FANART_API_KEY");
    println!("cargo:rerun-if-env-changed=OPENSUBTITLES_API_KEY");
    println!("cargo:rerun-if-env-changed=TRAKT_CLIENT_ID");
    println!("cargo:rerun-if-env-changed=SIMKL_CLIENT_ID");
    println!("cargo:rerun-if-env-changed=WETRAKR_CLIENT_ID");
    println!("cargo:rerun-if-env-changed=MDBLIST_DEVICE_CLIENT_ID");
    println!("cargo:rerun-if-env-changed=ANILIST_CLIENT_ID");
    println!("cargo:rerun-if-env-changed=MAL_CLIENT_ID");
    println!("cargo:rerun-if-env-changed=TVDB_API_KEY");
    println!("cargo:rerun-if-env-changed=OMDB_API_KEY");
    // Non-existent virtual marker forces Cargo to recompute the libmpv-2.dll hash
    // on every pass (~90 ms for 122 MB via BLAKE3), preventing any mtime desync.
    println!("cargo:rerun-if-changed=binaries/.always-rehash-libmpv");
    let hash = if dll.is_file() {
        let mut file = std::fs::File::open(dll).expect("Read packaged libmpv");
        let mut hasher = blake3::Hasher::new();
        let mut buffer = [0u8; 256 * 1024];
        loop {
            let n = file.read(&mut buffer).expect("Hash packaged libmpv");
            if n == 0 {
                break;
            }
            hasher.update(&buffer[..n]);
        }
        hasher.finalize().to_hex().to_string()
    } else {
        "unavailable".to_owned()
    };
    println!("cargo:rustc-env=LMPV_PACKAGED_MPV_HASH={hash}");
    tauri_build::build()
}
