#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]

mod install;
mod sentry_setup;
mod ui;

use std::process::ExitCode;

fn main() -> ExitCode {
    let opts = install::parse_cli_args(std::env::args());

    // Helper mode: pack `.tar.zst` payload during CI build without needing external CLI tools
    if let Some((ref src_dir, ref out_file)) = opts.pack_payload {
        install::attach_parent_console();
        return match install::pack_payload_archive(src_dir, out_file) {
            Ok(len) => {
                println!("Packed payload archive {} ({} bytes)", out_file.display(), len);
                ExitCode::SUCCESS
            }
            Err(err) => {
                let err_path = std::path::PathBuf::from(format!("{}.err.txt", out_file.display()));
                let _ = std::fs::write(&err_path, format!("{err:#}\n"));
                eprintln!("Failed packing payload: {err:#}");
                ExitCode::from(2)
            }
        };
    }

    // Internal post-exit cleanup helper for unins000.exe
    if let Some(ref target_dir) = opts.self_delete_dir {
        install::run_self_delete_helper(target_dir);
        return ExitCode::SUCCESS;
    }

    let version = env!("KRYPTON_SETUP_VERSION").to_string();
    let sentry_guard = sentry_setup::init_setup_sentry(&version);

    if opts.uninstall {
        if opts.silent {
            install::attach_parent_console();
        }
        let code = match install::run_uninstall(opts.dir_override.as_deref()) {
            Ok(()) => ExitCode::SUCCESS,
            Err(err) => {
                sentry_setup::capture_setup_error("uninstall", &err);
                if opts.silent {
                    eprintln!("Uninstall failed: {err:#}");
                }
                ExitCode::from(1)
            }
        };
        sentry_guard.flush();
        return code;
    }

    let install_dir = opts
        .dir_override
        .clone()
        .unwrap_or_else(install::default_install_dir);
    let create_assoc = !opts.no_tasks;

    if opts.silent {
        install::attach_parent_console();
        let res = install::run_install(&install_dir, create_assoc, &version, |_| {});
        let code = match res {
            Ok(()) => {
                if opts.launch_after {
                    if let Err(err) = install::launch_installed_app(&install_dir) {
                        sentry_setup::capture_setup_error("silent_launch", &err);
                        eprintln!("Installed, but launch failed: {err:#}");
                        sentry_guard.flush();
                        return ExitCode::from(1);
                    }
                }
                ExitCode::SUCCESS
            }
            Err(err) => {
                sentry_setup::capture_setup_error("silent_install", &err);
                eprintln!("Silent installation failed: {err:#}");
                ExitCode::from(1)
            }
        };
        sentry_guard.flush();
        return code;
    }

    let exit = ui::run_gui(version, install_dir, create_assoc);
    sentry_guard.flush();
    ExitCode::from((exit & 0xFF) as u8)
}
