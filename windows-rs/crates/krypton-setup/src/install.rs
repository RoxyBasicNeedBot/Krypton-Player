use anyhow::{bail, Context, Result};
use std::fs::{self, File};
use std::io::{self, BufReader, BufWriter, Cursor, Read, Write};
use std::path::{Component, Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant};

pub const APP_DISPLAY_NAME: &str = "Krypton Player";
pub const APP_PUBLISHER: &str = "RoxyBasicNeedBot";
pub const MAIN_EXE_NAME: &str = "Krypton Player.exe";
pub const UNINSTALL_EXE_NAME: &str = "unins000.exe";
pub const PROG_ID: &str = "KryptonPlayer.Media";
pub const UNINSTALL_KEY_NAME: &str = "KryptonPlayer";
pub const LEGACY_INNO_KEY_NAME: &str = "{9B7E4F3A-8C12-4F5A-9D01-7F6A3C8B2E10}_is1";
pub const IPC_PIPE_NAME: &str = r"\\.\pipe\KryptonPlayerIPC";

/// Complete 33-extension media + subtitle registry list matching Krypton Media Scanner & MSIX.
pub const REGISTERED_EXTENSIONS: &[&str] = &[
    ".mp4", ".mkv", ".webm", ".mov", ".avi", ".flv", ".m4v", ".ts", ".wmv", ".mpg", ".mpeg",
    ".m2ts", ".mts", ".vob", ".3gp", ".3g2", ".ogv", ".rmvb", ".asf", ".divx", ".f4v", ".mp3",
    ".flac", ".m4a", ".aac", ".opus", ".wav", ".srt", ".ass", ".ssa", ".vtt", ".sub", ".ttml",
];

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SetupCliOptions {
    pub silent: bool,
    pub uninstall: bool,
    pub launch_after: bool,
    pub no_tasks: bool,
    pub dir_override: Option<PathBuf>,
    pub pack_payload: Option<(PathBuf, PathBuf)>,
    pub self_delete_dir: Option<PathBuf>,
}

impl Default for SetupCliOptions {
    fn default() -> Self {
        Self {
            silent: false,
            uninstall: false,
            launch_after: false,
            no_tasks: false,
            dir_override: None,
            pack_payload: None,
            self_delete_dir: None,
        }
    }
}

/// Parses Windows installer CLI arguments cleanly, including malformed trailing quotes like `/DIR="C:\Test\"`.
pub fn parse_cli_args<I>(args: I) -> SetupCliOptions
where
    I: IntoIterator<Item = String>,
{
    let raw: Vec<String> = args.into_iter().collect();
    let mut opts = SetupCliOptions::default();
    let mut i = 1usize; // skip argv[0]
    while i < raw.len() {
        let arg = raw[i].trim();
        let upper = arg.to_ascii_uppercase();
        if matches!(
            upper.as_str(),
            "/S" | "-S" | "/SILENT" | "/VERYSILENT" | "--SILENT"
        ) {
            opts.silent = true;
        } else if matches!(upper.as_str(), "/UNINSTALL" | "-UNINSTALL" | "--UNINSTALL") {
            opts.uninstall = true;
        } else if matches!(upper.as_str(), "/LAUNCH" | "-LAUNCH" | "--LAUNCH") {
            opts.launch_after = true;
        } else if matches!(upper.as_str(), "/NOTASKS" | "/NODESKTOP" | "--NO-TASKS") {
            opts.no_tasks = true;
        } else if upper == "/DIR" || upper == "-DIR" || upper == "--DIR" {
            if let Some(next) = raw.get(i + 1) {
                opts.dir_override = Some(PathBuf::from(clean_dir_arg(next)));
                i += 1;
            }
        } else if upper.starts_with("/DIR=") || upper.starts_with("-DIR=") || upper.starts_with("--DIR=") {
            if let Some((_, rhs)) = arg.split_once('=') {
                opts.dir_override = Some(PathBuf::from(clean_dir_arg(rhs)));
            }
        } else if arg == "--pack-payload" {
            if let (Some(src), Some(out)) = (raw.get(i + 1), raw.get(i + 2)) {
                opts.pack_payload = Some((PathBuf::from(src), PathBuf::from(out)));
                i += 2;
            }
        } else if arg == "--self-delete" {
            if let Some(dir) = raw.get(i + 1) {
                opts.self_delete_dir = Some(PathBuf::from(clean_dir_arg(dir)));
                i += 1;
            }
        }
        i += 1;
    }
    opts
}

pub fn clean_dir_arg(raw: &str) -> String {
    let mut s = raw.trim().to_string();
    s = s.trim_matches('"').to_string();
    // Preserve drive roots such as `C:\`, strip redundant trailing slashes elsewhere
    while s.len() > 3 && (s.ends_with('\\') || s.ends_with('/')) {
        s.pop();
    }
    if s.len() == 2 && s.as_bytes().get(1) == Some(&b':') {
        s.push('\\');
    }
    s
}

/// When the user selects an existing folder in "Change Folder" (e.g. `D:\Apps`),
/// ensures files land inside `<picked>\Krypton Player` unless it already ends cleanly or is an empty folder.
pub fn normalize_picked_folder(picked: &Path) -> PathBuf {
    let clean_str = clean_dir_arg(&picked.to_string_lossy());
    let clean = PathBuf::from(&clean_str);
    let already_named_krypton = clean
        .file_name()
        .and_then(|n| n.to_str())
        .is_some_and(|n| {
            n.eq_ignore_ascii_case("Krypton Player") || n.eq_ignore_ascii_case("KryptonPlayer")
        });
    if already_named_krypton {
        return clean;
    }
    if clean.join(MAIN_EXE_NAME).is_file() {
        return clean;
    }
    let is_empty = fs::read_dir(&clean)
        .map(|mut it| it.next().is_none())
        .unwrap_or(true);
    if is_empty {
        clean
    } else {
        clean.join(APP_DISPLAY_NAME)
    }
}

pub fn default_install_dir() -> PathBuf {
    #[cfg(windows)]
    {
        if let Some(existing) = read_existing_install_location() {
            return PathBuf::from(clean_dir_arg(&existing));
        }
    }
    if let Some(local) = std::env::var_os("LOCALAPPDATA") {
        let p = PathBuf::from(local).join("Programs").join(APP_DISPLAY_NAME);
        return p;
    }
    if let Ok(exe) = std::env::current_exe() {
        if let Some(parent) = exe.parent() {
            return parent.join(APP_DISPLAY_NAME);
        }
    }
    PathBuf::from(r"C:\Users\Public\Programs").join(APP_DISPLAY_NAME)
}

pub fn join_install_child(install_dir: &Path, child: &str) -> PathBuf {
    install_dir.join(child)
}

/// Verifies target directory can be created and written by current user BEFORE extracting payload.
pub fn verify_dir_writable(dir: &Path) -> Result<()> {
    fs::create_dir_all(dir).with_context(|| {
        format!(
            "Cannot create install folder `{}` (permission denied or invalid path). Pick a user-writable folder under LocalAppData or Documents.",
            dir.display()
        )
    })?;
    let probe = dir.join(format!(".krypton-write-test-{}.tmp", std::process::id()));
    {
        let mut f = File::create(&probe).with_context(|| {
            format!(
                "Install folder `{}` is read-only or requires administrator privileges.",
                dir.display()
            )
        })?;
        f.write_all(b"ok")?;
    }
    let _ = fs::remove_file(&probe);
    Ok(())
}

/// Packs `<src_dir>` cleanly into a deterministic Zstd-compressed TAR archive for embedding into `krypton-setup.exe`.
pub fn pack_payload_archive(src_dir: &Path, out_archive: &Path) -> Result<u64> {
    if !src_dir.is_dir() {
        bail!("Payload source directory does not exist: {}", src_dir.display());
    }
    if let Some(parent) = out_archive.parent() {
        fs::create_dir_all(parent)?;
    }
    let tmp_out = out_archive.with_extension("tar.zst.tmp");
    let file = File::create(&tmp_out)
        .with_context(|| format!("Failed creating output archive {}", tmp_out.display()))?;
    let writer = BufWriter::with_capacity(256 * 1024, file);
    let encoder = zstd::Encoder::new(writer, 9)?;
    let mut tar = tar::Builder::new(encoder);
    tar.follow_symlinks(false);
    tar.append_dir_all(".", src_dir)
        .with_context(|| format!("Failed packing files from {}", src_dir.display()))?;
    let encoder = tar.into_inner()?;
    let mut writer = encoder.finish()?;
    writer.flush()?;
    drop(writer);
    let _ = fs::remove_file(out_archive);
    fs::rename(&tmp_out, out_archive)?;
    let len = fs::metadata(out_archive)?.len();
    Ok(len)
}

#[derive(Debug, Clone)]
pub struct InstallProgress {
    pub bytes_written: u64,
    pub total_bytes_estimate: u64,
    pub stage_label: String,
}

pub fn embedded_payload_bytes() -> Option<&'static [u8]> {
    #[cfg(has_embedded_payload)]
    {
        Some(include_bytes!(env!("KRYPTON_EMBEDDED_PAYLOAD_ABS")))
    }
    #[cfg(not(has_embedded_payload))]
    {
        None
    }
}

/// Performs full install/upgrade with real byte progress reporting.
pub fn run_install<F>(
    install_dir: &Path,
    create_shortcuts_and_assoc: bool,
    version: &str,
    mut on_progress: F,
) -> Result<()>
where
    F: FnMut(InstallProgress),
{
    let Some(payload) = embedded_payload_bytes() else {
        bail!("No application payload is embedded in this setup binary.");
    };

    on_progress(InstallProgress {
        bytes_written: 0,
        total_bytes_estimate: (payload.len() as u64).saturating_mul(2),
        stage_label: "Checking permissions & closing running instances...".to_string(),
    });

    verify_dir_writable(install_dir)?;
    close_running_app_gracefully(install_dir);

    // Clean obsolete Java/Compose runtime artifacts during upgrade to pure Rust
    for legacy_sub in ["runtime", "app"] {
        let p = install_dir.join(legacy_sub);
        if p.is_dir() {
            let _ = fs::remove_dir_all(&p);
        }
    }

    let estimated_total = (payload.len() as u64).saturating_mul(2).max(1);
    on_progress(InstallProgress {
        bytes_written: 0,
        total_bytes_estimate: estimated_total,
        stage_label: "Extracting Krypton Player runtime & libmpv...".to_string(),
    });

    let written_total = extract_tar_zst_bytes(payload, install_dir, |bytes, path_label| {
        on_progress(InstallProgress {
            bytes_written: bytes,
            total_bytes_estimate: estimated_total.max(bytes),
            stage_label: format!("Extracting {path_label}"),
        });
    })?;

    on_progress(InstallProgress {
        bytes_written: written_total,
        total_bytes_estimate: written_total.max(1),
        stage_label: "Installing uninstaller & desktop integration...".to_string(),
    });

    // Install uninstaller self-copy
    if let Ok(self_exe) = std::env::current_exe() {
        let uninst_dest = join_install_child(install_dir, UNINSTALL_EXE_NAME);
        if self_exe != uninst_dest {
            let _ = fs::copy(&self_exe, &uninst_dest);
        }
    }

    #[cfg(windows)]
    {
        if create_shortcuts_and_assoc {
            let _ = create_shortcuts(install_dir);
            let _ = register_file_associations(install_dir);
        } else {
            let _ = remove_shortcuts(true); // remove desktop shortcut if toggled off on upgrade; keep Start Menu
            let _ = create_start_menu_only(install_dir);
            let _ = unregister_file_associations();
        }
        let estimated_kb = ((written_total / 1024) as u32).max(1024);
        write_uninstall_registry(install_dir, version, estimated_kb)?;
        remove_legacy_inno_uninstall_key();
        notify_shell_assoc_changed();
    }
    #[cfg(not(windows))]
    {
        let _ = (create_shortcuts_and_assoc, version);
    }

    on_progress(InstallProgress {
        bytes_written: written_total.max(1),
        total_bytes_estimate: written_total.max(1),
        stage_label: "Installation complete".to_string(),
    });
    Ok(())
}

/// Extracts `.tar.zst` safely with canonical path validation (rejects `..` or absolute paths).
pub fn extract_tar_zst_bytes<F>(
    archive_bytes: &[u8],
    dest_dir: &Path,
    mut on_entry: F,
) -> Result<u64>
where
    F: FnMut(u64, &str),
{
    fs::create_dir_all(dest_dir)?;
    let cursor = Cursor::new(archive_bytes);
    let decoder = zstd::Decoder::new(BufReader::new(cursor))?;
    let mut archive = tar::Archive::new(decoder);

    let mut written_total: u64 = 0;
    let mut last_ui_report = Instant::now();
    let entries = archive.entries()?;

    for entry_res in entries {
        let mut entry = entry_res?;
        let rel = entry.path()?.into_owned();
        let mut clean_rel = PathBuf::new();
        for comp in rel.components() {
            match comp {
                Component::CurDir => {}
                Component::Normal(part) => clean_rel.push(part),
                Component::ParentDir | Component::RootDir | Component::Prefix(_) => {
                    bail!("Unsafe tar path component rejected: {}", rel.display());
                }
            }
        }
        if clean_rel.as_os_str().is_empty() {
            continue;
        }
        let target = dest_dir.join(&clean_rel);
        if entry.header().entry_type().is_dir() {
            fs::create_dir_all(&target)?;
            continue;
        }
        if !entry.header().entry_type().is_file() {
            continue;
        }
        if let Some(parent) = target.parent() {
            fs::create_dir_all(parent)?;
        }
        // Remove read-only or in-use replacement target cleanly before writing
        let _ = fs::remove_file(&target);
        let out_file = File::create(&target)
            .with_context(|| format!("Failed writing {}", target.display()))?;
        let mut writer = BufWriter::with_capacity(128 * 1024, out_file);
        let copied = io::copy(&mut entry, &mut writer)?;
        writer.flush()?;
        written_total = written_total.saturating_add(copied);

        if last_ui_report.elapsed() >= Duration::from_millis(60) {
            let label = clean_rel
                .file_name()
                .and_then(|s| s.to_str())
                .unwrap_or("files");
            on_entry(written_total, label);
            last_ui_report = Instant::now();
        }
    }
    on_entry(written_total, "finalizing");
    Ok(written_total)
}

/// Synchronously removes application files, shortcuts, and registry entries BEFORE returning exit `0`.
pub fn run_uninstall(dir_override: Option<&Path>) -> Result<()> {
    let target_dir = dir_override
        .map(Path::to_path_buf)
        .or_else(|| {
            #[cfg(windows)]
            {
                read_existing_install_location().map(|s| PathBuf::from(clean_dir_arg(&s)))
            }
            #[cfg(not(windows))]
            {
                None
            }
        })
        .unwrap_or_else(default_install_dir);

    close_running_app_gracefully(&target_dir);

    #[cfg(windows)]
    {
        let _ = remove_shortcuts(false);
        let _ = unregister_file_associations();
        remove_uninstall_registry();
        remove_legacy_inno_uninstall_key();
        notify_shell_assoc_changed();
    }

    // Move CWD out of target_dir so Windows does not hold an open directory lock handle on uninstall
    if let Ok(cwd) = std::env::current_dir() {
        if cwd.starts_with(&target_dir) {
            let _ = std::env::set_current_dir(std::env::temp_dir());
        }
    }

    // Synchronously delete Krypton Player.exe and all payload artifacts except a currently running uninstaller binary
    let self_exe = std::env::current_exe().ok();
    if target_dir.is_dir() {
        delete_tree_except(&target_dir, self_exe.as_deref());
    }

    // If running directly from `<target_dir>\unins000.exe`, schedule self-delete cleanup of remaining binary + empty folder
    #[cfg(windows)]
    if let Some(ref exe) = self_exe {
        if exe.starts_with(&target_dir) {
            schedule_self_delete_cleanup(exe, &target_dir);
        } else {
            let _ = fs::remove_dir_all(&target_dir);
        }
    }

    #[cfg(not(windows))]
    {
        let _ = fs::remove_dir_all(&target_dir);
    }

    Ok(())
}

fn delete_tree_except(root: &Path, skip_file: Option<&Path>) {
    let Ok(rd) = fs::read_dir(root) else {
        return;
    };
    for entry in rd.flatten() {
        let path = entry.path();
        if path.is_dir() {
            delete_tree_except(&path, skip_file);
            let _ = fs::remove_dir(&path);
        } else if skip_file.is_some_and(|s| paths_same_file(s, &path)) {
            continue;
        } else {
            let _ = fs::remove_file(&path);
        }
    }
    let _ = fs::remove_dir(root);
}

fn paths_same_file(a: &Path, b: &Path) -> bool {
    a.to_string_lossy().eq_ignore_ascii_case(&b.to_string_lossy())
}

pub fn attach_parent_console() {
    #[cfg(windows)]
    unsafe {
        use windows_sys::Win32::System::Console::{AttachConsole, ATTACH_PARENT_PROCESS};
        let _ = AttachConsole(ATTACH_PARENT_PROCESS);
    }
}

pub fn launch_installed_app(install_dir: &Path) -> Result<()> {
    let exe = join_install_child(install_dir, MAIN_EXE_NAME);
    if !exe.is_file() {
        bail!("Installed executable not found: {}", exe.display());
    }
    #[cfg(windows)]
    {
        use std::os::windows::ffi::OsStrExt;
        use windows_sys::Win32::Foundation::CloseHandle;
        use windows_sys::Win32::System::Threading::{
            CreateProcessW, CREATE_NEW_PROCESS_GROUP, PROCESS_INFORMATION, STARTUPINFOW,
        };
        let exe_w: Vec<u16> = exe.as_os_str().encode_wide().chain(Some(0)).collect();
        let cwd_w: Vec<u16> = install_dir.as_os_str().encode_wide().chain(Some(0)).collect();
        let mut si: STARTUPINFOW = unsafe { std::mem::zeroed() };
        si.cb = std::mem::size_of::<STARTUPINFOW>() as u32;
        let mut pi: PROCESS_INFORMATION = unsafe { std::mem::zeroed() };
        let ok = unsafe {
            CreateProcessW(
                exe_w.as_ptr(),
                std::ptr::null_mut(),
                std::ptr::null(),
                std::ptr::null(),
                0,
                CREATE_NEW_PROCESS_GROUP,
                std::ptr::null(),
                cwd_w.as_ptr(),
                &si,
                &mut pi,
            )
        };
        if ok == 0 {
            return Err(io::Error::last_os_error()).context("CreateProcessW failed launching app");
        }
        unsafe {
            let _ = CloseHandle(pi.hThread);
            let _ = CloseHandle(pi.hProcess);
        }
    }
    Ok(())
}

fn close_running_app_gracefully(_install_dir: &Path) {
    #[cfg(windows)]
    {
        use std::os::windows::ffi::OsStrExt;
        use windows_sys::Win32::Foundation::{CloseHandle, GENERIC_WRITE, INVALID_HANDLE_VALUE};
        use windows_sys::Win32::Storage::FileSystem::{
            CreateFileW, FlushFileBuffers, WriteFile, FILE_ATTRIBUTE_NORMAL, OPEN_EXISTING,
        };

        let pipe_w: Vec<u16> = std::ffi::OsStr::new(IPC_PIPE_NAME)
            .encode_wide()
            .chain(Some(0))
            .collect();
        let handle = unsafe {
            CreateFileW(
                pipe_w.as_ptr(),
                GENERIC_WRITE,
                0,
                std::ptr::null(),
                OPEN_EXISTING,
                FILE_ATTRIBUTE_NORMAL,
                std::ptr::null_mut(),
            )
        };
        if handle != INVALID_HANDLE_VALUE && !handle.is_null() {
            let cmd = b"{\"command\":\"quit_for_upgrade\"}\n";
            let mut written: u32 = 0;
            unsafe {
                let _ = WriteFile(
                    handle,
                    cmd.as_ptr(),
                    cmd.len() as u32,
                    &mut written,
                    std::ptr::null_mut(),
                );
                let _ = FlushFileBuffers(handle);
                let _ = CloseHandle(handle);
            }
            std::thread::sleep(Duration::from_millis(800));
        }

        // Wait briefly or terminate stale locked process if still present
        let _ = std::process::Command::new("taskkill.exe")
            .args(["/IM", MAIN_EXE_NAME, "/T"])
            .output();
        std::thread::sleep(Duration::from_millis(250));
    }
}

#[cfg(windows)]
fn schedule_self_delete_cleanup(unins_exe: &Path, install_dir: &Path) {
    use std::os::windows::ffi::OsStrExt;
    use windows_sys::Win32::Storage::FileSystem::{MoveFileExW, MOVEFILE_DELAY_UNTIL_REBOOT};

    let tmp_helper = std::env::temp_dir().join(format!("krypton-cleanup-{}.exe", std::process::id()));
    if fs::copy(unins_exe, &tmp_helper).is_ok() {
        let mut cmd = std::process::Command::new(&tmp_helper);
        cmd.arg("--self-delete").arg(install_dir);
        #[allow(unused_imports)]
        {
            use std::os::windows::process::CommandExt;
            const CREATE_NO_WINDOW: u32 = 0x0800_0000;
            cmd.creation_flags(CREATE_NO_WINDOW);
        }
        if cmd.spawn().is_ok() {
            let helper_w: Vec<u16> = tmp_helper.as_os_str().encode_wide().chain(Some(0)).collect();
            unsafe {
                let _ = MoveFileExW(helper_w.as_ptr(), std::ptr::null(), MOVEFILE_DELAY_UNTIL_REBOOT);
            }
            return;
        }
    }
    let exe_w: Vec<u16> = unins_exe.as_os_str().encode_wide().chain(Some(0)).collect();
    let dir_w: Vec<u16> = install_dir.as_os_str().encode_wide().chain(Some(0)).collect();
    unsafe {
        let _ = MoveFileExW(exe_w.as_ptr(), std::ptr::null(), MOVEFILE_DELAY_UNTIL_REBOOT);
        let _ = MoveFileExW(dir_w.as_ptr(), std::ptr::null(), MOVEFILE_DELAY_UNTIL_REBOOT);
    }
}

pub fn run_self_delete_helper(target_dir: &Path) {
    for _ in 0..20 {
        std::thread::sleep(Duration::from_millis(80));
        if fs::remove_dir_all(target_dir).is_ok() || !target_dir.exists() {
            break;
        }
    }
}

// ── Windows Registry & COM IShellLinkW Helpers ───────────────────────────────

#[cfg(windows)]
fn to_wide(s: &str) -> Vec<u16> {
    use std::os::windows::ffi::OsStrExt;
    std::ffi::OsStr::new(s).encode_wide().chain(Some(0)).collect()
}

#[cfg(windows)]
fn reg_set_sz(subkey: &str, value_name: Option<&str>, data: &str) -> Result<()> {
    use windows_sys::Win32::System::Registry::{
        RegCloseKey, RegCreateKeyExW, RegSetValueExW, HKEY_CURRENT_USER, KEY_WRITE, REG_SZ,
    };
    let key_w = to_wide(subkey);
    let mut hkey = std::ptr::null_mut();
    let mut disp: u32 = 0;
    let rc = unsafe {
        RegCreateKeyExW(
            HKEY_CURRENT_USER,
            key_w.as_ptr(),
            0,
            std::ptr::null(),
            0,
            KEY_WRITE,
            std::ptr::null(),
            &mut hkey,
            &mut disp,
        )
    };
    if rc != 0 {
        return Err(io::Error::from_raw_os_error(rc as i32)).with_context(|| format!("RegCreateKeyExW {subkey}"));
    }
    let val_w = value_name.map(to_wide);
    let data_w = to_wide(data);
    let rc2 = unsafe {
        RegSetValueExW(
            hkey,
            val_w.as_ref().map_or(std::ptr::null(), |v| v.as_ptr()),
            0,
            REG_SZ,
            data_w.as_ptr() as *const u8,
            (data_w.len() * 2) as u32,
        )
    };
    unsafe {
        let _ = RegCloseKey(hkey);
    }
    if rc2 != 0 {
        return Err(io::Error::from_raw_os_error(rc2 as i32)).with_context(|| format!("RegSetValueExW {subkey}"));
    }
    Ok(())
}

#[cfg(windows)]
fn reg_set_dword(subkey: &str, value_name: &str, data: u32) -> Result<()> {
    use windows_sys::Win32::System::Registry::{
        RegCloseKey, RegCreateKeyExW, RegSetValueExW, HKEY_CURRENT_USER, KEY_WRITE, REG_DWORD,
    };
    let key_w = to_wide(subkey);
    let mut hkey = std::ptr::null_mut();
    let mut disp: u32 = 0;
    let rc = unsafe {
        RegCreateKeyExW(
            HKEY_CURRENT_USER,
            key_w.as_ptr(),
            0,
            std::ptr::null(),
            0,
            KEY_WRITE,
            std::ptr::null(),
            &mut hkey,
            &mut disp,
        )
    };
    if rc != 0 {
        return Err(io::Error::from_raw_os_error(rc as i32)).with_context(|| format!("RegCreateKeyExW {subkey}"));
    }
    let val_w = to_wide(value_name);
    let bytes = data.to_le_bytes();
    let rc2 = unsafe {
        RegSetValueExW(
            hkey,
            val_w.as_ptr(),
            0,
            REG_DWORD,
            bytes.as_ptr(),
            4,
        )
    };
    unsafe {
        let _ = RegCloseKey(hkey);
    }
    if rc2 != 0 {
        return Err(io::Error::from_raw_os_error(rc2 as i32)).with_context(|| format!("RegSetValueExW {subkey}"));
    }
    Ok(())
}

#[cfg(windows)]
fn reg_query_sz(root: windows_sys::Win32::System::Registry::HKEY, subkey: &str, value_name: &str) -> Option<String> {
    use windows_sys::Win32::System::Registry::{RegCloseKey, RegOpenKeyExW, RegQueryValueExW, KEY_READ, REG_SZ};
    let key_w = to_wide(subkey);
    let mut hkey = std::ptr::null_mut();
    if unsafe { RegOpenKeyExW(root, key_w.as_ptr(), 0, KEY_READ, &mut hkey) } != 0 {
        return None;
    }
    let val_w = to_wide(value_name);
    let mut ty: u32 = 0;
    let mut buf = vec![0u16; 1024];
    let mut byte_len = (buf.len() * 2) as u32;
    let rc = unsafe {
        RegQueryValueExW(
            hkey,
            val_w.as_ptr(),
            std::ptr::null_mut(),
            &mut ty,
            buf.as_mut_ptr() as *mut u8,
            &mut byte_len,
        )
    };
    unsafe {
        let _ = RegCloseKey(hkey);
    }
    if rc != 0 || ty != REG_SZ {
        return None;
    }
    let words = (byte_len as usize) / 2;
    let slice = &buf[..words.min(buf.len())];
    let end = slice.iter().position(|&c| c == 0).unwrap_or(slice.len());
    let s = String::from_utf16_lossy(&slice[..end]).trim().to_string();
    if s.is_empty() { None } else { Some(s) }
}

#[cfg(windows)]
fn read_existing_install_location() -> Option<String> {
    use windows_sys::Win32::System::Registry::{HKEY_CURRENT_USER, HKEY_LOCAL_MACHINE};
    let subkeys = [
        format!(r"Software\Microsoft\Windows\CurrentVersion\Uninstall\{UNINSTALL_KEY_NAME}"),
        format!(r"Software\Microsoft\Windows\CurrentVersion\Uninstall\{LEGACY_INNO_KEY_NAME}"),
    ];
    for root in [HKEY_CURRENT_USER, HKEY_LOCAL_MACHINE] {
        for key in &subkeys {
            if let Some(loc) = reg_query_sz(root, key, "InstallLocation") {
                return Some(loc);
            }
        }
    }
    None
}

#[cfg(windows)]
fn register_file_associations(install_dir: &Path) -> Result<()> {
    let exe = join_install_child(install_dir, MAIN_EXE_NAME);
    let exe_str = exe.to_string_lossy();
    let icon_spec = format!("\"{exe_str}\",0");
    let open_cmd = format!("\"{exe_str}\" \"%1\"");

    reg_set_sz(&format!(r"Software\Classes\{PROG_ID}"), None, "Krypton Player Media")?;
    reg_set_sz(&format!(r"Software\Classes\{PROG_ID}"), Some("FriendlyTypeName"), "Krypton Player Media")?;
    reg_set_sz(&format!(r"Software\Classes\{PROG_ID}\DefaultIcon"), None, &icon_spec)?;
    reg_set_sz(&format!(r"Software\Classes\{PROG_ID}\shell\open\command"), None, &open_cmd)?;
    reg_set_sz(
        &format!(r"Software\Classes\Applications\{MAIN_EXE_NAME}\shell\open\command"),
        None,
        &open_cmd,
    )?;

    for ext in REGISTERED_EXTENSIONS {
        let open_with_key = format!(r"Software\Classes\{ext}\OpenWithProgids");
        let _ = reg_set_sz(&open_with_key, Some(PROG_ID), "");
    }
    Ok(())
}

#[cfg(windows)]
fn unregister_file_associations() -> Result<()> {
    use windows_sys::Win32::System::Registry::{RegCloseKey, RegDeleteValueW, RegOpenKeyExW, RegDeleteTreeW, HKEY_CURRENT_USER, KEY_WRITE};
    let prog_key = to_wide(&format!(r"Software\Classes\{PROG_ID}"));
    unsafe {
        let _ = RegDeleteTreeW(HKEY_CURRENT_USER, prog_key.as_ptr());
    }
    let app_key = to_wide(&format!(r"Software\Classes\Applications\{MAIN_EXE_NAME}"));
    unsafe {
        let _ = RegDeleteTreeW(HKEY_CURRENT_USER, app_key.as_ptr());
    }
    let prog_val = to_wide(PROG_ID);
    for ext in REGISTERED_EXTENSIONS {
        let key_w = to_wide(&format!(r"Software\Classes\{ext}\OpenWithProgids"));
        let mut hkey = std::ptr::null_mut();
        if unsafe { RegOpenKeyExW(HKEY_CURRENT_USER, key_w.as_ptr(), 0, KEY_WRITE, &mut hkey) } == 0 {
            unsafe {
                let _ = RegDeleteValueW(hkey, prog_val.as_ptr());
                let _ = RegCloseKey(hkey);
            }
        }
    }
    Ok(())
}

#[cfg(windows)]
fn write_uninstall_registry(install_dir: &Path, version: &str, estimated_kb: u32) -> Result<()> {
    let subkey = format!(r"Software\Microsoft\Windows\CurrentVersion\Uninstall\{UNINSTALL_KEY_NAME}");
    let exe = join_install_child(install_dir, MAIN_EXE_NAME);
    let unins = join_install_child(install_dir, UNINSTALL_EXE_NAME);
    let dir_str = install_dir.to_string_lossy();
    let unins_cmd = format!("\"{}\" /UNINSTALL", unins.to_string_lossy());
    let quiet_cmd = format!("\"{}\" /UNINSTALL /S", unins.to_string_lossy());

    reg_set_sz(&subkey, Some("DisplayName"), APP_DISPLAY_NAME)?;
    reg_set_sz(&subkey, Some("DisplayVersion"), version)?;
    reg_set_sz(&subkey, Some("Publisher"), APP_PUBLISHER)?;
    reg_set_sz(&subkey, Some("InstallLocation"), &dir_str)?;
    reg_set_sz(&subkey, Some("DisplayIcon"), &exe.to_string_lossy())?;
    reg_set_sz(&subkey, Some("UninstallString"), &unins_cmd)?;
    reg_set_sz(&subkey, Some("QuietUninstallString"), &quiet_cmd)?;
    reg_set_sz(&subkey, Some("URLInfoAbout"), "https://roxybasicneedbot.github.io/Krypton-Player/")?;
    reg_set_dword(&subkey, "NoModify", 1)?;
    reg_set_dword(&subkey, "NoRepair", 1)?;
    reg_set_dword(&subkey, "EstimatedSize", estimated_kb)?;
    Ok(())
}

#[cfg(windows)]
fn remove_uninstall_registry() {
    use windows_sys::Win32::System::Registry::{RegDeleteTreeW, HKEY_CURRENT_USER};
    let key_w = to_wide(&format!(
        r"Software\Microsoft\Windows\CurrentVersion\Uninstall\{UNINSTALL_KEY_NAME}"
    ));
    unsafe {
        let _ = RegDeleteTreeW(HKEY_CURRENT_USER, key_w.as_ptr());
    }
}

#[cfg(windows)]
fn remove_legacy_inno_uninstall_key() {
    use windows_sys::Win32::System::Registry::{RegDeleteTreeW, HKEY_CURRENT_USER};
    let key_w = to_wide(&format!(
        r"Software\Microsoft\Windows\CurrentVersion\Uninstall\{LEGACY_INNO_KEY_NAME}"
    ));
    unsafe {
        let _ = RegDeleteTreeW(HKEY_CURRENT_USER, key_w.as_ptr());
    }
}

#[cfg(windows)]
fn notify_shell_assoc_changed() {
    use windows_sys::Win32::UI::Shell::{SHChangeNotify, SHCNE_ASSOCCHANGED, SHCNF_IDLIST};
    unsafe {
        SHChangeNotify(SHCNE_ASSOCCHANGED as i32, SHCNF_IDLIST, std::ptr::null(), std::ptr::null());
    }
}

#[cfg(windows)]
fn known_folder_path(id: &windows_sys::core::GUID) -> Option<PathBuf> {
    use windows_sys::Win32::System::Com::CoTaskMemFree;
    use windows_sys::Win32::UI::Shell::SHGetKnownFolderPath;
    let mut ptr: windows_sys::core::PWSTR = std::ptr::null_mut();
    let hr = unsafe { SHGetKnownFolderPath(id as *const _, 0, std::ptr::null_mut(), &mut ptr) };
    if hr < 0 || ptr.is_null() {
        return None;
    }
    let mut len = 0usize;
    unsafe {
        while *ptr.add(len) != 0 {
            len += 1;
        }
        let s = String::from_utf16_lossy(std::slice::from_raw_parts(ptr, len));
        CoTaskMemFree(ptr as *const _);
        Some(PathBuf::from(s))
    }
}

#[cfg(windows)]
fn create_shortcuts(install_dir: &Path) -> Result<()> {
    create_start_menu_only(install_dir)?;
    if let Some(desktop) = known_folder_path(&windows_sys::Win32::UI::Shell::FOLDERID_Desktop) {
        let lnk = desktop.join(format!("{APP_DISPLAY_NAME}.lnk"));
        let exe = join_install_child(install_dir, MAIN_EXE_NAME);
        create_lnk(&lnk, &exe, install_dir, "Launch Krypton Player")?;
    }
    Ok(())
}

#[cfg(windows)]
fn create_start_menu_only(install_dir: &Path) -> Result<()> {
    if let Some(programs) = known_folder_path(&windows_sys::Win32::UI::Shell::FOLDERID_Programs) {
        let folder = programs.join(APP_DISPLAY_NAME);
        let _ = fs::create_dir_all(&folder);
        let exe = join_install_child(install_dir, MAIN_EXE_NAME);
        create_lnk(
            &folder.join(format!("{APP_DISPLAY_NAME}.lnk")),
            &exe,
            install_dir,
            "Krypton Player — Cinema & Telegram Cloud Player",
        )?;
        let unins = join_install_child(install_dir, UNINSTALL_EXE_NAME);
        let _ = create_lnk_with_args(
            &folder.join("Uninstall Krypton Player.lnk"),
            &unins,
            "/UNINSTALL",
            install_dir,
            "Uninstall Krypton Player",
        );
    }
    Ok(())
}

#[cfg(windows)]
fn remove_shortcuts(desktop_only: bool) -> Result<()> {
    if let Some(desktop) = known_folder_path(&windows_sys::Win32::UI::Shell::FOLDERID_Desktop) {
        let _ = fs::remove_file(desktop.join(format!("{APP_DISPLAY_NAME}.lnk")));
    }
    if !desktop_only {
        if let Some(programs) = known_folder_path(&windows_sys::Win32::UI::Shell::FOLDERID_Programs) {
            let _ = fs::remove_dir_all(programs.join(APP_DISPLAY_NAME));
        }
    }
    Ok(())
}

#[cfg(windows)]
fn create_lnk(lnk_path: &Path, target: &Path, work_dir: &Path, desc: &str) -> Result<()> {
    create_lnk_with_args(lnk_path, target, "", work_dir, desc)
}

#[cfg(windows)]
fn create_lnk_with_args(
    lnk_path: &Path,
    target: &Path,
    args: &str,
    work_dir: &Path,
    desc: &str,
) -> Result<()> {
    use std::ffi::c_void;
    use windows_sys::core::{GUID, PCWSTR};
    use windows_sys::Win32::System::Com::{
        CoCreateInstance, CoInitializeEx, CLSCTX_INPROC_SERVER, COINIT_APARTMENTTHREADED,
    };

    const CLSID_SHELL_LINK: GUID = GUID::from_u128(0x00021401_0000_0000_C000_000000000046);
    const IID_ISHELL_LINK_W: GUID = GUID::from_u128(0x000214F9_0000_0000_C000_000000000046);
    const IID_IPERSIST_FILE: GUID = GUID::from_u128(0x0000010B_0000_0000_C000_000000000046);

    #[repr(C)]
    struct IShellLinkWVtbl {
        query_interface: unsafe extern "system" fn(*mut c_void, *const GUID, *mut *mut c_void) -> i32,
        add_ref: unsafe extern "system" fn(*mut c_void) -> u32,
        release: unsafe extern "system" fn(*mut c_void) -> u32,
        get_path: *const c_void,
        get_id_list: *const c_void,
        set_id_list: *const c_void,
        get_description: *const c_void,
        set_description: unsafe extern "system" fn(*mut c_void, PCWSTR) -> i32,
        get_working_directory: *const c_void,
        set_working_directory: unsafe extern "system" fn(*mut c_void, PCWSTR) -> i32,
        get_arguments: *const c_void,
        set_arguments: unsafe extern "system" fn(*mut c_void, PCWSTR) -> i32,
        get_hotkey: *const c_void,
        set_hotkey: *const c_void,
        get_show_cmd: *const c_void,
        set_show_cmd: *const c_void,
        get_icon_location: *const c_void,
        set_icon_location: unsafe extern "system" fn(*mut c_void, PCWSTR, i32) -> i32,
        set_relative_path: *const c_void,
        resolve: *const c_void,
        set_path: unsafe extern "system" fn(*mut c_void, PCWSTR) -> i32,
    }

    #[repr(C)]
    struct IPersistFileVtbl {
        query_interface: unsafe extern "system" fn(*mut c_void, *const GUID, *mut *mut c_void) -> i32,
        add_ref: unsafe extern "system" fn(*mut c_void) -> u32,
        release: unsafe extern "system" fn(*mut c_void) -> u32,
        get_class_id: *const c_void,
        is_dirty: *const c_void,
        load: *const c_void,
        save: unsafe extern "system" fn(*mut c_void, PCWSTR, i32) -> i32,
        save_completed: *const c_void,
        get_cur_file: *const c_void,
    }

    unsafe {
        let _ = CoInitializeEx(std::ptr::null(), COINIT_APARTMENTTHREADED as u32);
        let mut link_ptr: *mut c_void = std::ptr::null_mut();
        let hr = CoCreateInstance(
            &CLSID_SHELL_LINK,
            std::ptr::null_mut(),
            CLSCTX_INPROC_SERVER,
            &IID_ISHELL_LINK_W,
            &mut link_ptr,
        );
        if hr < 0 || link_ptr.is_null() {
            bail!("CoCreateInstance IShellLinkW failed (0x{:08X})", hr as u32);
        }
        let vtbl = *(link_ptr as *const *const IShellLinkWVtbl);
        let target_w = to_wide(&target.to_string_lossy());
        let dir_w = to_wide(&work_dir.to_string_lossy());
        let desc_w = to_wide(desc);

        ((*vtbl).set_path)(link_ptr, target_w.as_ptr());
        ((*vtbl).set_working_directory)(link_ptr, dir_w.as_ptr());
        ((*vtbl).set_description)(link_ptr, desc_w.as_ptr());
        ((*vtbl).set_icon_location)(link_ptr, target_w.as_ptr(), 0);
        if !args.is_empty() {
            let args_w = to_wide(args);
            ((*vtbl).set_arguments)(link_ptr, args_w.as_ptr());
        }

        let mut pf_ptr: *mut c_void = std::ptr::null_mut();
        let hr_pf = ((*vtbl).query_interface)(link_ptr, &IID_IPERSIST_FILE, &mut pf_ptr);
        if hr_pf >= 0 && !pf_ptr.is_null() {
            let pf_vtbl = *(pf_ptr as *const *const IPersistFileVtbl);
            let lnk_w = to_wide(&lnk_path.to_string_lossy());
            let _ = ((*pf_vtbl).save)(pf_ptr, lnk_w.as_ptr(), 1);
            ((*pf_vtbl).release)(pf_ptr);
        }
        ((*vtbl).release)(link_ptr);
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_cli_flags_including_escaped_quote() {
        let args = vec![
            "setup.exe".into(),
            "/S".into(),
            r#"/DIR="C:\Test\""#.into(),
            "/LAUNCH".into(),
            "/NOTASKS".into(),
        ];
        let parsed = parse_cli_args(args);
        assert!(parsed.silent);
        assert!(parsed.launch_after);
        assert!(parsed.no_tasks);
        assert!(!parsed.uninstall);
        assert_eq!(parsed.dir_override, Some(PathBuf::from(r"C:\Test")));
    }

    #[test]
    fn preserves_drive_root_without_double_backslash() {
        assert_eq!(clean_dir_arg(r#""C:\""#), r"C:\");
        assert_eq!(clean_dir_arg(r"D:"), r"D:\");
        let joined = join_install_child(Path::new(r"C:\"), MAIN_EXE_NAME);
        assert_eq!(joined, PathBuf::from(r"C:\").join(MAIN_EXE_NAME));
    }

    #[test]
    fn normalizes_picked_folder_without_scattering_files() {
        let base = std::env::temp_dir().join(format!("krypton-setup-test-{}", std::process::id()));
        let non_empty = base.join("MyApps");
        let _ = fs::create_dir_all(&non_empty);
        let _ = fs::write(non_empty.join("other_app.txt"), b"x");

        assert_eq!(
            normalize_picked_folder(&non_empty),
            non_empty.join(APP_DISPLAY_NAME)
        );
        let already = base.join("Krypton Player");
        assert_eq!(normalize_picked_folder(&already), already);

        let _ = fs::remove_dir_all(&base);
    }

    #[test]
    fn roundtrip_pack_and_extract_tar_zst() {
        let root = std::env::temp_dir().join(format!("krypton-tarzst-{}", std::process::id()));
        let src = root.join("src");
        let out = root.join("out");
        let archive = root.join("payload.tar.zst");
        let _ = fs::create_dir_all(src.join("shaders/anime4k"));
        fs::write(src.join("Krypton Player.exe"), b"MZdummy").unwrap();
        fs::write(src.join("shaders/anime4k/a.glsl"), b"// glsl").unwrap();

        let packed_len = pack_payload_archive(&src, &archive).unwrap();
        assert!(packed_len > 0);

        let bytes = fs::read(&archive).unwrap();
        let extracted = extract_tar_zst_bytes(&bytes, &out, |_, _| {}).unwrap();
        assert_eq!(extracted, 14);
        assert_eq!(fs::read(out.join("Krypton Player.exe")).unwrap(), b"MZdummy");
        assert_eq!(
            fs::read(out.join("shaders/anime4k/a.glsl")).unwrap(),
            b"// glsl"
        );

        let _ = fs::remove_dir_all(&root);
    }
}
