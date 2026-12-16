use std::collections::HashMap;
use std::env;
use std::fs;
use std::path::{Path, PathBuf};

fn parse_kv_file(path: &Path) -> HashMap<String, String> {
    let mut map = HashMap::new();
    let Ok(content) = fs::read_to_string(path) else {
        return map;
    };
    for raw_line in content.lines() {
        let line = raw_line.trim();
        if line.is_empty() || line.starts_with('#') {
            continue;
        }
        if let Some((k, v)) = line.split_once('=') {
            let key = k.trim().to_string();
            let val = v.trim().trim_matches('"').trim_matches('\'').to_string();
            if !key.is_empty() {
                map.entry(key).or_insert(val);
            }
        }
    }
    map
}

fn resolve_secret(key: &str, props: &HashMap<String, String>, env_map: &HashMap<String, String>) -> String {
    if let Ok(val) = env::var(key) {
        let trimmed = val.replace(['\r', '\n'], "").trim().to_string();
        if !trimmed.is_empty() {
            return trimmed;
        }
    }
    if let Some(val) = props.get(key) {
        let trimmed = val.replace(['\r', '\n'], "").trim().to_string();
        if !trimmed.is_empty() {
            return trimmed;
        }
    }
    if let Some(val) = env_map.get(key) {
        let trimmed = val.replace(['\r', '\n'], "").trim().to_string();
        if !trimmed.is_empty() {
            return trimmed;
        }
    }
    String::new()
}

fn sanitize_sentry_dsn(raw: &str) -> String {
    let lower = raw.to_ascii_lowercase();
    if raw.is_empty()
        || lower.contains("your_sentry_dsn")
        || lower.contains("your-sentry")
        || lower.contains("example.com")
    {
        return String::new();
    }
    raw.to_string()
}

fn parse_version_quad(raw: &str) -> (u16, u16, u16, u16) {
    let core = raw.trim().trim_start_matches(['v', 'V']).split('-').next().unwrap_or("0.16.88");
    let mut nums = [0u16; 4];
    for (idx, seg) in core.split('.').take(4).enumerate() {
        nums[idx] = seg.parse::<u16>().unwrap_or(0);
    }
    (nums[0], nums[1], nums[2], nums[3])
}

fn main() {
    println!("cargo:rustc-check-cfg=cfg(has_embedded_payload)");
    println!("cargo:rerun-if-env-changed=KRYPTON_PAYLOAD_PATH");
    println!("cargo:rerun-if-env-changed=APP_VERSION_NAME");
    println!("cargo:rerun-if-env-changed=SENTRY_DSN");

    let manifest_dir = PathBuf::from(env::var("CARGO_MANIFEST_DIR").unwrap_or_else(|_| ".".into()));
    let repo_root = manifest_dir
        .parent()
        .and_then(|p| p.parent())
        .and_then(|p| p.parent())
        .map(Path::to_path_buf)
        .unwrap_or_else(|| PathBuf::from("../../../.."));

    let local_props = repo_root.join("local.properties");
    let dot_env = repo_root.join(".env");
    if local_props.exists() {
        println!("cargo:rerun-if-changed={}", local_props.display());
    }
    if dot_env.exists() {
        println!("cargo:rerun-if-changed={}", dot_env.display());
    }

    let props = parse_kv_file(&local_props);
    let env_map = parse_kv_file(&dot_env);

    let mut version = resolve_secret("APP_VERSION_NAME", &props, &env_map);
    if version.is_empty() {
        version = env::var("CARGO_PKG_VERSION").unwrap_or_else(|_| "0.16.88".to_string());
    }
    let version = version.trim_start_matches(['v', 'V']).to_string();
    let dsn = sanitize_sentry_dsn(&resolve_secret("SENTRY_DSN", &props, &env_map));

    println!("cargo:rustc-env=KRYPTON_SETUP_VERSION={version}");
    println!("cargo:rustc-env=SENTRY_DSN={dsn}");

    if let Ok(payload_path) = env::var("KRYPTON_PAYLOAD_PATH") {
        let p = PathBuf::from(payload_path.trim());
        if p.is_file() {
            let abs = fs::canonicalize(&p).unwrap_or(p);
            println!("cargo:rerun-if-changed={}", abs.display());
            println!("cargo:rustc-cfg=has_embedded_payload");
            println!("cargo:rustc-env=KRYPTON_EMBEDDED_PAYLOAD_ABS={}", abs.display());
        }
    }

    if env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        let (maj, min, pat, bld) = parse_version_quad(&version);
        let ver_u64 = ((maj as u64) << 48) | ((min as u64) << 32) | ((pat as u64) << 16) | (bld as u64);
        let icon_path = manifest_dir.join("../../assets/icons/krypton.ico");
        let manifest_xml = format!(
            r#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<assembly xmlns="urn:schemas-microsoft-com:asm.v1" manifestVersion="1.0" xmlns:asmv3="urn:schemas-microsoft-com:asm.v3">
  <assemblyIdentity version="{maj}.{min}.{pat}.{bld}" processorArchitecture="amd64" name="KryptonPlayer.Setup" type="win32" />
  <description>Krypton Player Installer</description>
  <trustInfo xmlns="urn:schemas-microsoft-com:asm.v3">
    <security>
      <requestedPrivileges>
        <requestedExecutionLevel level="asInvoker" uiAccess="false" />
      </requestedPrivileges>
    </security>
  </trustInfo>
  <dependency>
    <dependentAssembly>
      <assemblyIdentity type="win32" name="Microsoft.Windows.Common-Controls" version="6.0.0.0" processorArchitecture="*" publicKeyToken="6595b64144ccf1df" language="*" />
    </dependentAssembly>
  </dependency>
  <compatibility xmlns="urn:schemas-microsoft-com:compatibility.v1">
    <application>
      <supportedOS Id="{{8e0f7a12-bfb3-4fe8-b9a5-48fd50a15a9a}}" />
    </application>
  </compatibility>
  <asmv3:application>
    <asmv3:windowsSettings>
      <dpiAware xmlns="http://schemas.microsoft.com/SMI/2005/WindowsSettings">true/pm</dpiAware>
      <dpiAwareness xmlns="http://schemas.microsoft.com/SMI/2016/WindowsSettings">PerMonitorV2</dpiAwareness>
      <longPathAware xmlns="http://schemas.microsoft.com/SMI/2016/WindowsSettings">true</longPathAware>
      <activeCodePage xmlns="http://schemas.microsoft.com/SMI/2019/WindowsSettings">UTF-8</activeCodePage>
    </asmv3:windowsSettings>
  </asmv3:application>
</assembly>
"#
        );

        let mut res = winresource::WindowsResource::new();
        if icon_path.is_file() {
            println!("cargo:rerun-if-changed={}", icon_path.display());
            res.set_icon(&icon_path.to_string_lossy());
        }
        res.set("ProductName", "Krypton Player Setup");
        res.set("FileDescription", "Krypton Player Installer");
        res.set("CompanyName", "RoxyBasicNeedBot");
        res.set("LegalCopyright", "Copyright (C) 2026 RoxyBasicNeedBot");
        res.set("ProductVersion", &version);
        res.set("FileVersion", &version);
        res.set_version_info(winresource::VersionInfo::FILEVERSION, ver_u64);
        res.set_version_info(winresource::VersionInfo::PRODUCTVERSION, ver_u64);
        res.set_manifest(&manifest_xml);
        if let Err(err) = res.compile() {
            println!("cargo:warning=winresource compile skipped/failed: {err}");
        }
    }
}
