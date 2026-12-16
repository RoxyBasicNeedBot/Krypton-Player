[CmdletBinding()]
param(
    [string]$Version = "",
    [string]$SourceDir = "",
    [string]$StoreSourceDir = "",
    [string]$OutDir = "",
    [switch]$SkipMsix,
    [switch]$SkipPortable
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$RustRoot = Join-Path $RepoRoot "windows-rs"
$InstallerRoot = Join-Path $RepoRoot "windows-installer"
$BuildDir = Join-Path $InstallerRoot "build"

if ([string]::IsNullOrWhiteSpace($Version)) {
    $Version = if (-not [string]::IsNullOrWhiteSpace($env:APP_VERSION_NAME)) { $env:APP_VERSION_NAME } else { "0.16.88" }
}
$Version = ($Version -replace '^[vV]', '').Trim()
if ([string]::IsNullOrWhiteSpace($SourceDir)) {
    $SourceDir = Join-Path $BuildDir "stage-standard"
}
if ([string]::IsNullOrWhiteSpace($StoreSourceDir)) {
    $StoreSourceDir = Join-Path $BuildDir "stage-msix"
}
if ([string]::IsNullOrWhiteSpace($OutDir)) {
    $OutDir = Join-Path $RepoRoot "dist-windows"
}

$SourceDir = $SourceDir.TrimEnd('\', '/')
$StoreSourceDir = $StoreSourceDir.TrimEnd('\', '/')
$OutDir = $OutDir.TrimEnd('\', '/')

function Find-PythonExe {
    foreach ($candidate in @("python", "python3", "py")) {
        $cmd = Get-Command $candidate -ErrorAction SilentlyContinue
        if ($cmd) { return $cmd.Source }
    }
    throw "Python 3 not found on PATH."
}

function Find-WindowsSdkToolOptional {
    param([string]$ToolName)
    $cmd = Get-Command $ToolName -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    foreach ($regPath in @(
        "HKLM:\SOFTWARE\Microsoft\Windows Kits\Installed Roots",
        "HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows Kits\Installed Roots"
    )) {
        if (Test-Path $regPath) {
            $props = Get-ItemProperty -Path $regPath -ErrorAction SilentlyContinue
            if ($props -and $props.PSObject.Properties["KitsRoot10"] -and $props.KitsRoot10) {
                $binDir = Join-Path $props.KitsRoot10 "bin"
                if (Test-Path $binDir) {
                    $verDirs = Get-ChildItem -Path $binDir -Directory -ErrorAction SilentlyContinue |
                        Where-Object { $_.Name -match '^\d+\.\d+\.\d+\.\d+$' } |
                        Sort-Object { [version]$_.Name } -Descending
                    foreach ($v in $verDirs) {
                        $cand = Join-Path $v.FullName (Join-Path "x64" $ToolName)
                        if (Test-Path $cand) { return $cand }
                    }
                }
            }
        }
    }
    return $null
}

function Invoke-AuthenticodeSign {
    param([string]$FilePath)
    $WinPfxB64 = $env:WINDOWS_PFX_BASE64
    $WinPfxPass = $env:WINDOWS_PFX_PASSWORD
    $WinPfxPath = $env:WINDOWS_CERT_PFX_PATH
    if ([string]::IsNullOrWhiteSpace($WinPfxB64) -and ([string]::IsNullOrWhiteSpace($WinPfxPath) -or -not (Test-Path $WinPfxPath))) {
        return
    }
    $SignTool = Find-WindowsSdkToolOptional "SignTool.exe"
    if (-not $SignTool) {
        Write-Warning "SignTool.exe not found; skipping signing for $FilePath"
        return
    }
    $TempPfx = $null
    $PfxFile = $WinPfxPath
    try {
        if (-not [string]::IsNullOrWhiteSpace($WinPfxB64)) {
            $TempPfx = Join-Path ([System.IO.Path]::GetTempPath()) ("krypton-sign-" + [Guid]::NewGuid().ToString("N") + ".pfx")
            [System.IO.File]::WriteAllBytes($TempPfx, [Convert]::FromBase64String($WinPfxB64.Trim()))
            $PfxFile = $TempPfx
        }
        $sArgs = @("sign", "/fd", "SHA256", "/f", $PfxFile)
        if (-not [string]::IsNullOrWhiteSpace($WinPfxPass)) { $sArgs += @("/p", $WinPfxPass) }
        $sArgs += @("/tr", "http://timestamp.digicert.com", "/td", "SHA256", $FilePath)
        & $SignTool @sArgs
        if ($LASTEXITCODE -ne 0) {
            Write-Warning "Timestamped SignTool failed ($LASTEXITCODE); retrying without timestamp..."
            $fbArgs = @("sign", "/fd", "SHA256", "/f", $PfxFile)
            if (-not [string]::IsNullOrWhiteSpace($WinPfxPass)) { $fbArgs += @("/p", $WinPfxPass) }
            $fbArgs += $FilePath
            & $SignTool @fbArgs
            if ($LASTEXITCODE -ne 0) { throw "SignTool.exe failed signing $FilePath" }
        }
        Write-Host "Signed binary: $FilePath"
    } finally {
        if ($TempPfx -and (Test-Path $TempPfx)) {
            Remove-Item -Path $TempPfx -Force -ErrorAction SilentlyContinue
        }
    }
}

function Populate-StagedRuntime {
    param([string]$AppBinary, [string]$DestDir)
    if (Test-Path $DestDir) { Remove-Item -Path $DestDir -Recurse -Force }
    New-Item -ItemType Directory -Path $DestDir -Force | Out-Null

    $MainExe = Join-Path $DestDir "Krypton Player.exe"
    Copy-Item -Path $AppBinary -Destination $MainExe -Force
    Invoke-AuthenticodeSign -FilePath $MainExe

    # Copy bundled Windows native DLLs ONCE (libmpv-2.dll + optional tdjson.dll/OpenSSL/zlib/CRT)
    $NativeDir = Join-Path $RustRoot "native\windows-x64"
    if (Test-Path $NativeDir) {
        Get-ChildItem -Path $NativeDir -File | Where-Object { $_.Extension -in @(".dll", ".exe") } | ForEach-Object {
            $targetDll = Join-Path $DestDir $_.Name
            if (-not (Test-Path $targetDll)) {
                Copy-Item -Path $_.FullName -Destination $targetDll -Force
            }
        }
    }

    if (-not (Test-Path (Join-Path $DestDir "libmpv-2.dll"))) {
        throw "CRITICAL: libmpv-2.dll missing from staged runtime directory $DestDir"
    }

    # Copy GLSL shaders cleanly ONCE under shaders/
    $ShadersSrc = Join-Path $RustRoot "assets\shaders"
    $ShadersDst = Join-Path $DestDir "shaders"
    if (Test-Path $ShadersSrc) {
        New-Item -ItemType Directory -Path $ShadersDst -Force | Out-Null
        Copy-Item -Path (Join-Path $ShadersSrc "*") -Destination $ShadersDst -Recurse -Force
    }
}

New-Item -ItemType Directory -Path $BuildDir -Force | Out-Null
New-Item -ItemType Directory -Path $OutDir -Force | Out-Null

$env:APP_VERSION_NAME = $Version

# 1. Generate hybrid ICO (16..128 DIB + 256 PNG) + HiDPI MSIX asset pack BEFORE building Rust binaries
$PythonExe = Find-PythonExe
& $PythonExe -c "import PIL" 2>$null
if ($LASTEXITCODE -ne 0) {
    & $PythonExe -m pip install --quiet pillow
    if ($LASTEXITCODE -ne 0) { throw "Failed to install Pillow." }
}
& $PythonExe (Join-Path $PSScriptRoot "generate_windows_assets.py") --repo-root $RepoRoot
if ($LASTEXITCODE -ne 0) { throw "generate_windows_assets.py failed." }

# 2. Build pure-Rust krypton-app release binary (standard self-update build)
Push-Location $RustRoot
try {
    Write-Host "Building krypton-app (release, pure Rust v$Version)..."
    & cargo build --release -p krypton-app
    if ($LASTEXITCODE -ne 0) { throw "cargo build -p krypton-app failed." }

    $StdExe = Join-Path $RustRoot "target\release\krypton-app.exe"
    if (-not (Test-Path $StdExe)) { throw "Missing compiled binary: $StdExe" }
    Populate-StagedRuntime -AppBinary $StdExe -DestDir $SourceDir

    # 3. Build krypton-setup (first without embedded payload to pack .tar.zst deterministically)
    $Env:KRYPTON_PAYLOAD_PATH = ""
    Write-Host "Building krypton-setup payload packer..."
    & cargo build --release -p krypton-setup
    if ($LASTEXITCODE -ne 0) { throw "cargo build -p krypton-setup (packer) failed." }

    $PackerExe = Join-Path $RustRoot "target\release\krypton-setup.exe"
    $PayloadZst = Join-Path $BuildDir "krypton-payload.tar.zst"
    if (Test-Path $PayloadZst) { Remove-Item -Path $PayloadZst -Force }
    $packProc = Start-Process -FilePath $PackerExe -ArgumentList "--pack-payload", "`"$SourceDir`"", "`"$PayloadZst`"" -Wait -PassThru
    if ($packProc.ExitCode -ne 0 -or -not (Test-Path $PayloadZst)) {
        $errHint = ""
        $errFile = "$PayloadZst.err.txt"
        if (Test-Path $errFile) { $errHint = " Details: " + (Get-Content $errFile -Raw) }
        throw "krypton-setup --pack-payload failed (exit=$($packProc.ExitCode), exists=$(Test-Path $PayloadZst)).$errHint"
    }
    Write-Host "Packed payload archive: $PayloadZst ($((Get-Item $PayloadZst).Length) bytes)"

    # 4. Rebuild krypton-setup with compressed payload embedded directly inside binary
    $SetupExe = Join-Path $OutDir "KryptonPlayer-Setup-x64.exe"
    if (Test-Path $SetupExe) { Remove-Item -Path $SetupExe -Force }
    $Env:KRYPTON_PAYLOAD_PATH = $PayloadZst
    Write-Host "Embedding Zstd+TAR payload & compiling final KryptonPlayer-Setup-x64.exe..."
    & cargo build --release -p krypton-setup
    if ($LASTEXITCODE -ne 0) { throw "cargo build -p krypton-setup (final) failed." }
    Copy-Item -Path $PackerExe -Destination $SetupExe -Force
    $Env:KRYPTON_PAYLOAD_PATH = ""
    Invoke-AuthenticodeSign -FilePath $SetupExe

    $Artifacts = New-Object System.Collections.Generic.List[string]
    $Artifacts.Add($SetupExe)

    # 5. Build Microsoft Store compliant MSIX variant (--features store-msix disables external self-updater)
    if (-not $SkipMsix) {
        Write-Host "Building krypton-app (--features store-msix)..."
        & cargo build --release -p krypton-app --features store-msix
        if ($LASTEXITCODE -ne 0) { throw "cargo build -p krypton-app --features store-msix failed." }
        $StoreExe = Join-Path $RustRoot "target\release\krypton-app.exe"
        Populate-StagedRuntime -AppBinary $StoreExe -DestDir $StoreSourceDir

        $MsixPath = Join-Path $OutDir "KryptonPlayer-x64.msix"
        & (Join-Path $PSScriptRoot "package_msix.ps1") -SourceDir $StoreSourceDir -OutputMsix $MsixPath -Version $Version
        if ($LASTEXITCODE -ne 0) { throw "package_msix.ps1 failed." }
        $Artifacts.Add($MsixPath)
    }

    # 6. Package portable x64 ZIP (standard build)
    if (-not $SkipPortable) {
        $PortableZip = Join-Path $OutDir "KryptonPlayer-win-x64-portable.zip"
        if (Test-Path $PortableZip) { Remove-Item -Path $PortableZip -Force }
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        [System.IO.Compression.ZipFile]::CreateFromDirectory(
            $SourceDir,
            $PortableZip,
            [System.IO.Compression.CompressionLevel]::Optimal,
            $false
        )
        $Artifacts.Add($PortableZip)
    }

    # 7. Write UTF-8 (no BOM, LF) SHA-256 manifest matching KryptonPlayer release scripts
    $ShaManifestPath = Join-Path $OutDir "KryptonPlayer-windows.sha256"
    $ShaLines = New-Object System.Collections.Generic.List[string]
    foreach ($art in $Artifacts) {
        $h = (Get-FileHash -Path $art -Algorithm SHA256).Hash.ToLowerInvariant()
        $name = [System.IO.Path]::GetFileName($art)
        $ShaLines.Add("$h  $name")
    }
    $Utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($ShaManifestPath, (($ShaLines -join "`n") + "`n"), $Utf8NoBom)

    Write-Host "Generated Windows artifacts:"
    Get-ChildItem -Path $OutDir | Format-Table Name, Length -AutoSize
} finally {
    Pop-Location
}
