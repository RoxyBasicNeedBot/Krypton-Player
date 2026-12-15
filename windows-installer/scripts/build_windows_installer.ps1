[CmdletBinding()]
param(
    [string]$Version = "",
    [string]$SourceDir = "",
    [string]$OutDir = "",
    [switch]$SkipMsix,
    [switch]$SkipPortable
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$InstallerRoot = Join-Path $RepoRoot "windows-installer"
$BuildDir = Join-Path $InstallerRoot "build"
$SrcDir = Join-Path $InstallerRoot "src"
$InnoScript = Join-Path $InstallerRoot "inno\KryptonPayload.iss"

if ([string]::IsNullOrWhiteSpace($Version)) {
    $Version = if (-not [string]::IsNullOrWhiteSpace($env:APP_VERSION_NAME)) { $env:APP_VERSION_NAME } else { "0.16.84" }
}
$Version = ($Version -replace '^[vV]', '').Trim()
if ([string]::IsNullOrWhiteSpace($SourceDir)) {
    $SourceDir = Join-Path $RepoRoot "desktopApp\build\compose\binaries\main\app\Krypton Player"
}
if ([string]::IsNullOrWhiteSpace($OutDir)) {
    $OutDir = Join-Path $RepoRoot "dist-windows"
}

$SourceDir = $SourceDir.TrimEnd('\', '/')
$OutDir = $OutDir.TrimEnd('\', '/')

function Get-VersionParts {
    param([string]$RawVersion)
    $core = ($RawVersion -replace '^[vV]', '').Split('-')[0].Split('+')[0].Trim()
    $nums = @()
    foreach ($seg in $core.Split('.')) {
        if ($seg -match '^\d+') {
            $nums += [Math]::Min(65535, [int]$Matches[0])
        } else {
            $nums += 0
        }
    }
    while ($nums.Count -lt 4) {
        $nums += 0
    }
    return $nums[0..3]
}

function Find-PythonExe {
    foreach ($candidate in @("python", "python3", "py")) {
        $cmd = Get-Command $candidate -ErrorAction SilentlyContinue
        if ($cmd) {
            return $cmd.Source
        }
    }
    throw "Python 3 not found on PATH."
}

function Find-InnoCompiler {
    $cmd = Get-Command "ISCC.exe" -ErrorAction SilentlyContinue
    if ($cmd) {
        return $cmd.Source
    }

    $candidates = @(
        (Join-Path ${env:ProgramFiles(x86)} "Inno Setup 6\ISCC.exe"),
        (Join-Path $env:ProgramFiles "Inno Setup 6\ISCC.exe"),
        (Join-Path $env:LOCALAPPDATA "Programs\Inno Setup 6\ISCC.exe")
    )
    foreach ($c in $candidates) {
        if ($c -and (Test-Path $c)) {
            return $c
        }
    }

    Write-Host "ISCC.exe not found; attempting automatic Inno Setup 6 installation..."
    if (Get-Command "choco" -ErrorAction SilentlyContinue) {
        & choco install innosetup -y --no-progress
    } elseif (Get-Command "winget" -ErrorAction SilentlyContinue) {
        & winget install --id JRSoftware.InnoSetup -e --accept-source-agreements --accept-package-agreements --silent
    }

    foreach ($c in $candidates) {
        if ($c -and (Test-Path $c)) {
            return $c
        }
    }
    $cmdAfter = Get-Command "ISCC.exe" -ErrorAction SilentlyContinue
    if ($cmdAfter) {
        return $cmdAfter.Source
    }
    throw "Unable to locate or install Inno Setup 6 (ISCC.exe)."
}

function Ensure-MsvcEnvironment {
    if ((Get-Command "cl.exe" -ErrorAction SilentlyContinue) -and (Get-Command "rc.exe" -ErrorAction SilentlyContinue)) {
        return
    }

    $vswhere = Join-Path ${env:ProgramFiles(x86)} "Microsoft Visual Studio\Installer\vswhere.exe"
    if (-not (Test-Path $vswhere)) {
        throw "cl.exe not on PATH and vswhere.exe not found. Run from Visual Studio x64 Developer Command Prompt or ilammy/msvc-dev-cmd."
    }

    $vsInstall = & $vswhere -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath | Select-Object -First 1
    if (-not $vsInstall) {
        throw "Visual Studio C++ x64 build tools installation not found."
    }

    $vsDevCmd = Join-Path $vsInstall "Common7\Tools\VsDevCmd.bat"
    if (-not (Test-Path $vsDevCmd)) {
        throw "VsDevCmd.bat not found at $vsDevCmd"
    }

    Write-Host "Importing MSVC x64 developer environment from $vsInstall..."
    $envLines = & cmd.exe /c "`"$vsDevCmd`" -no_logo -arch=amd64 -host_arch=amd64 && set"
    foreach ($line in $envLines) {
        $eq = $line.IndexOf('=')
        if ($eq -gt 0) {
            $name = $line.Substring(0, $eq)
            $val = $line.Substring($eq + 1)
            [System.Environment]::SetEnvironmentVariable($name, $val, "Process")
        }
    }
}

function Find-WindowsSdkToolOptional {
    param([string]$ToolName)
    $cmd = Get-Command $ToolName -ErrorAction SilentlyContinue
    if ($cmd) {
        return $cmd.Source
    }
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
                        if (Test-Path $cand) {
                            return $cand
                        }
                    }
                }
            }
        }
    }
    return $null
}

New-Item -ItemType Directory -Path $BuildDir -Force | Out-Null
New-Item -ItemType Directory -Path $OutDir -Force | Out-Null

# 1. Generate Windows .ico, installer logo, and Microsoft Store MSIX asset pack
$PythonExe = Find-PythonExe
& $PythonExe -c "import PIL" 2>$null
if ($LASTEXITCODE -ne 0) {
    Write-Host "Installing Pillow for Windows asset generation..."
    & $PythonExe -m pip install --quiet pillow
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to install Python Pillow."
    }
}
$AssetGenScript = Join-Path $PSScriptRoot "generate_windows_assets.py"
& $PythonExe $AssetGenScript --repo-root $RepoRoot
if ($LASTEXITCODE -ne 0) {
    throw "generate_windows_assets.py failed with exit code $LASTEXITCODE"
}

# 2. Validate distributable and stage native Windows binaries + shaders
if (-not (Test-Path $SourceDir)) {
    throw "Distributable directory not found: $SourceDir. Run '.\gradlew.bat :desktopApp:createDistributable' first."
}
$MainExe = Join-Path $SourceDir "Krypton Player.exe"
if (-not (Test-Path $MainExe)) {
    throw "Main application executable not found: $MainExe"
}

$WinResDir = Join-Path $RepoRoot "desktopApp\resources\windows-x64"
$AppResourcesStage = Join-Path $SourceDir "app\resources"
if (Test-Path $WinResDir) {
    New-Item -ItemType Directory -Path $AppResourcesStage -Force | Out-Null
    $nativeFiles = Get-ChildItem -Path $WinResDir -File | Where-Object { $_.Extension -in @(".dll", ".exe") }
    foreach ($nf in $nativeFiles) {
        $inAppRes = Join-Path $AppResourcesStage $nf.Name
        if (-not (Test-Path $inAppRes)) {
            Copy-Item -Path $nf.FullName -Destination $inAppRes -Force
        }
        $inRoot = Join-Path $SourceDir $nf.Name
        if (-not (Test-Path $inRoot)) {
            Copy-Item -Path $nf.FullName -Destination $inRoot -Force
        }
    }
}

$ShaderDest = Join-Path $SourceDir "shaders"
if (-not (Test-Path $ShaderDest)) {
    $CommonShaders = Join-Path $RepoRoot "desktopApp\resources\common\shaders"
    $LinuxShaders = Join-Path $RepoRoot "linux\src\shaders"
    if (Test-Path $CommonShaders) {
        New-Item -ItemType Directory -Path $ShaderDest -Force | Out-Null
        Copy-Item -Path (Join-Path $CommonShaders "*") -Destination $ShaderDest -Recurse -Force
    } elseif (Test-Path $LinuxShaders) {
        New-Item -ItemType Directory -Path $ShaderDest -Force | Out-Null
        Copy-Item -Path (Join-Path $LinuxShaders "*.glsl") -Destination $ShaderDest -Force
    }
}

# 3. Compile universal Inno Setup 6.x payload engine
$VerParts = Get-VersionParts -RawVersion $Version
$VersionQuad = ($VerParts -join '.')
$IsccExe = Find-InnoCompiler
Write-Host "Building Inno Setup payload with $IsccExe (AppVersion=$Version, VersionQuad=$VersionQuad)..."
& $IsccExe "/DSourceDir=$SourceDir" "/DOutputDir=$BuildDir" "/DAppVersion=$Version" "/DVersionQuad=$VersionQuad" $InnoScript
if ($LASTEXITCODE -ne 0) {
    throw "ISCC.exe failed with exit code $LASTEXITCODE"
}
$PayloadExe = Join-Path $BuildDir "KryptonInnoPayload.exe"
if (-not (Test-Path $PayloadExe)) {
    throw "Expected Inno payload binary missing: $PayloadExe"
}

# 4. Compile custom Chrome-style frameless Win32/GDI+ bootstrapper
Ensure-MsvcEnvironment
$RcExe = if (Get-Command "rc.exe" -ErrorAction SilentlyContinue) { "rc.exe" } else { Find-WindowsSdkToolOptional "rc.exe" }
$ClExe = (Get-Command "cl.exe" -ErrorAction Stop).Source
if (-not $RcExe) {
    throw "rc.exe not found."
}

$Utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$SafeVersionMacro = $Version.Replace('\', '\\').Replace('"', '\"')
$VersionHeaderPath = Join-Path $BuildDir "krypton_version.h"
$VersionHeaderContent = @"
#pragma once
#define KRYPTON_APP_VERSION "$SafeVersionMacro"
#define KRYPTON_VER_MAJOR $($VerParts[0])
#define KRYPTON_VER_MINOR $($VerParts[1])
#define KRYPTON_VER_PATCH $($VerParts[2])
#define KRYPTON_VER_BUILD $($VerParts[3])

"@
[System.IO.File]::WriteAllText($VersionHeaderPath, ($VersionHeaderContent.TrimEnd() + "`r`n"), $Utf8NoBom)

$ResOut = Join-Path $BuildDir "KryptonSetup.res"
$ObjOut = Join-Path $BuildDir "KryptonSetup.obj"
$SetupExe = Join-Path $OutDir "KryptonPlayer-Setup-x64.exe"
if (Test-Path $SetupExe) {
    Remove-Item -Path $SetupExe -Force
}

Write-Host "Compiling KryptonSetup resources..."
& $RcExe /nologo /DKRYPTON_USE_BUILD_VERSION_H /I $BuildDir /I $SrcDir /fo $ResOut (Join-Path $SrcDir "KryptonSetup.rc")
if ($LASTEXITCODE -ne 0) {
    throw "rc.exe failed with exit code $LASTEXITCODE"
}

Write-Host "Compiling & linking KryptonPlayer-Setup-x64.exe (/std:c++17 /O2 /MT)..."
& $ClExe /nologo /std:c++17 /O2 /EHsc /MT /W4 /DUNICODE /D_UNICODE /DKRYPTON_USE_BUILD_VERSION_H `
    /I $BuildDir /I $SrcDir `
    (Join-Path $SrcDir "KryptonSetup.cpp") $ResOut `
    "/Fe:$SetupExe" "/Fo:$ObjOut" `
    /link /SUBSYSTEM:WINDOWS /MANIFEST:NO /OPT:REF /OPT:ICF `
    user32.lib gdi32.lib gdiplus.lib dwmapi.lib shell32.lib ole32.lib uuid.lib shlwapi.lib comctl32.lib advapi32.lib
if ($LASTEXITCODE -ne 0) {
    throw "cl.exe failed with exit code $LASTEXITCODE"
}

# Optional Authenticode signing for Setup .exe when CI certificate env is provided
$WinPfxB64 = $env:WINDOWS_PFX_BASE64
$WinPfxPass = $env:WINDOWS_PFX_PASSWORD
$WinPfxPath = $env:WINDOWS_CERT_PFX_PATH
if (-not [string]::IsNullOrWhiteSpace($WinPfxB64) -or (-not [string]::IsNullOrWhiteSpace($WinPfxPath) -and (Test-Path $WinPfxPath))) {
    $SignTool = Find-WindowsSdkToolOptional "SignTool.exe"
    if ($SignTool) {
        $TempPfx = $null
        $PfxFile = $WinPfxPath
        try {
            if (-not [string]::IsNullOrWhiteSpace($WinPfxB64)) {
                $TempPfx = Join-Path ([System.IO.Path]::GetTempPath()) ("krypton-exe-" + [Guid]::NewGuid().ToString("N") + ".pfx")
                [System.IO.File]::WriteAllBytes($TempPfx, [Convert]::FromBase64String($WinPfxB64.Trim()))
                $PfxFile = $TempPfx
            }
            $sArgs = @("sign", "/fd", "SHA256", "/f", $PfxFile)
            if (-not [string]::IsNullOrWhiteSpace($WinPfxPass)) {
                $sArgs += @("/p", $WinPfxPass)
            }
            $sArgs += @("/tr", "http://timestamp.digicert.com", "/td", "SHA256", $SetupExe)
            & $SignTool @sArgs
            if ($LASTEXITCODE -ne 0) {
                Write-Warning "Timestamped SignTool failed for Setup.exe; retrying without timestamp..."
                $fbArgs = @("sign", "/fd", "SHA256", "/f", $PfxFile)
                if (-not [string]::IsNullOrWhiteSpace($WinPfxPass)) {
                    $fbArgs += @("/p", $WinPfxPass)
                }
                $fbArgs += $SetupExe
                & $SignTool @fbArgs
                if ($LASTEXITCODE -ne 0) {
                    throw "SignTool.exe failed signing $SetupExe"
                }
            }
            Write-Host "Signed installer binary: $SetupExe"
        } finally {
            if ($TempPfx -and (Test-Path $TempPfx)) {
                Remove-Item -Path $TempPfx -Force -ErrorAction SilentlyContinue
            }
        }
    }
}

$Artifacts = New-Object System.Collections.Generic.List[string]
$Artifacts.Add($SetupExe)

# 5. Package Microsoft Store MSIX
if (-not $SkipMsix) {
    $MsixPath = Join-Path $OutDir "KryptonPlayer-x64.msix"
    & (Join-Path $PSScriptRoot "package_msix.ps1") -SourceDir $SourceDir -OutputMsix $MsixPath -Version $Version
    if ($LASTEXITCODE -ne 0) {
        throw "package_msix.ps1 failed with exit code $LASTEXITCODE"
    }
    $Artifacts.Add($MsixPath)
}

# 6. Package portable x64 ZIP
if (-not $SkipPortable) {
    $PortableZip = Join-Path $OutDir "KryptonPlayer-win-x64-portable.zip"
    if (Test-Path $PortableZip) {
        Remove-Item -Path $PortableZip -Force
    }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [System.IO.Compression.ZipFile]::CreateFromDirectory(
        $SourceDir,
        $PortableZip,
        [System.IO.Compression.CompressionLevel]::Optimal,
        $true
    )
    $Artifacts.Add($PortableZip)
}

# 7. Emit SHA-256 manifest matching scripts/distribute_release_telegram.py expectations (UTF-8 without BOM)
$ShaPath = Join-Path $OutDir "KryptonPlayer-windows.sha256"
$ShaLines = foreach ($item in $Artifacts) {
    $h = (Get-FileHash -Path $item -Algorithm SHA256).Hash.ToLowerInvariant()
    $name = [System.IO.Path]::GetFileName($item)
    "$h  $name"
}
[System.IO.File]::WriteAllText($ShaPath, (($ShaLines -join "`n") + "`n"), $Utf8NoBom)

Write-Host "Windows release artifacts ready in ${OutDir}:"
Get-ChildItem -Path $OutDir | Format-Table Name, Length -AutoSize
