use std::env;
#[cfg(windows)]
use std::path::PathBuf;

#[cfg(windows)]
fn parse_version_quad(raw: &str) -> (u16, u16, u16, u16) {
    let core = raw
        .trim()
        .trim_start_matches(['v', 'V'])
        .split('-')
        .next()
        .unwrap_or("0.16.88");
    let mut nums = [0u16; 4];
    for (idx, seg) in core.split('.').take(4).enumerate() {
        nums[idx] = seg.parse::<u16>().unwrap_or(0);
    }
    (nums[0], nums[1], nums[2], nums[3])
}

fn main() {
    println!("cargo:rerun-if-env-changed=APP_VERSION_NAME");
    let version = env::var("APP_VERSION_NAME")
        .ok()
        .filter(|s| !s.trim().is_empty())
        .unwrap_or_else(|| env::var("CARGO_PKG_VERSION").unwrap_or_else(|_| "0.16.88".to_string()));
    let version = version.trim().trim_start_matches(['v', 'V']).to_string();

    let _ = &version;

    #[cfg(windows)]
    if env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        let (maj, min, pat, bld) = parse_version_quad(&version);
        let ver_u64 =
            ((maj as u64) << 48) | ((min as u64) << 32) | ((pat as u64) << 16) | (bld as u64);
        let manifest_dir = PathBuf::from(env::var("CARGO_MANIFEST_DIR").unwrap_or_else(|_| ".".into()));
        let icon_path = manifest_dir.join("../../assets/icons/krypton.ico");

        let manifest_xml = format!(
            r#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<assembly xmlns="urn:schemas-microsoft-com:asm.v1" manifestVersion="1.0" xmlns:asmv3="urn:schemas-microsoft-com:asm.v3">
  <assemblyIdentity version="{maj}.{min}.{pat}.{bld}" processorArchitecture="amd64" name="KryptonPlayer.App" type="win32" />
  <description>Krypton Player — AMOLED Cinema &amp; Telegram Cloud Player</description>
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
        res.set("ProductName", "Krypton Player");
        res.set("FileDescription", "Krypton Player — AMOLED Cinema & Telegram Cloud Player");
        res.set("OriginalFilename", "Krypton Player.exe");
        res.set("CompanyName", "RoxyBasicNeedBot");
        res.set("LegalCopyright", "Copyright (C) 2026 RoxyBasicNeedBot (AGPL-3.0)");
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
