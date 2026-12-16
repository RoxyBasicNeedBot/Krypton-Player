[CmdletBinding()]
param(
    [string]$SourceDir = "",
    [string]$OutputMsix = "",
    [string]$Version = "",
    [string]$IdentityName = "",
    [string]$Publisher = "",
    [string]$AssetsDir = "",
    [string]$TemplatePath = "",
    [string]$StageDir = ""
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path

if ([string]::IsNullOrWhiteSpace($SourceDir)) {
    $SourceDir = Join-Path $RepoRoot "windows-rs\dist-stage-msix"
}
if ([string]::IsNullOrWhiteSpace($OutputMsix)) {
    $OutputMsix = Join-Path $RepoRoot "dist-windows\KryptonPlayer-x64.msix"
}
if ([string]::IsNullOrWhiteSpace($Version)) {
    $Version = if (-not [string]::IsNullOrWhiteSpace($env:APP_VERSION_NAME)) { $env:APP_VERSION_NAME } else { "0.16.88" }
}
if ([string]::IsNullOrWhiteSpace($IdentityName)) {
    $IdentityName = if (-not [string]::IsNullOrWhiteSpace($env:MSIX_IDENTITY_NAME)) { $env:MSIX_IDENTITY_NAME } else { "RoxyBasicNeedBot.KryptonPlayer" }
}
if ([string]::IsNullOrWhiteSpace($Publisher)) {
    $Publisher = if (-not [string]::IsNullOrWhiteSpace($env:MSIX_PUBLISHER)) { $env:MSIX_PUBLISHER } else { "CN=RoxyBasicNeedBot" }
}
if ([string]::IsNullOrWhiteSpace($AssetsDir)) {
    $AssetsDir = Join-Path $RepoRoot "windows-installer\msix\Assets"
}
if ([string]::IsNullOrWhiteSpace($TemplatePath)) {
    $TemplatePath = Join-Path $RepoRoot "windows-installer\msix\AppxManifest.xml.template"
}
if ([string]::IsNullOrWhiteSpace($StageDir)) {
    $StageDir = Join-Path $RepoRoot "windows-installer\build\msix-stage"
}

function ConvertTo-VersionQuad {
    param([string]$RawVersion)
    $cleaned = ($RawVersion -replace '^[vV]', '').Split('-')[0].Split('+')[0].Trim()
    $parts = @()
    foreach ($seg in $cleaned.Split('.')) {
        if ($seg -match '^\d+') {
            $num = [Math]::Min(65535, [int]$Matches[0])
            $parts += $num
        } else {
            $parts += 0
        }
    }
    while ($parts.Count -lt 3) {
        $parts += 0
    }
    # Microsoft Store Partner Center requires 4th quad revision = 0
    $parts = @($parts[0], $parts[1], $parts[2], 0)
    return ($parts -join '.')
}

function Find-WindowsSdkTool {
    param([Parameter(Mandatory = $true)][string]$ToolName)
    $cmd = Get-Command $ToolName -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }

    $roots = @()
    foreach ($regPath in @(
        "HKLM:\SOFTWARE\Microsoft\Windows Kits\Installed Roots",
        "HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows Kits\Installed Roots"
    )) {
        if (Test-Path $regPath) {
            $props = Get-ItemProperty -Path $regPath -ErrorAction SilentlyContinue
            if ($props -and $props.PSObject.Properties["KitsRoot10"] -and $props.KitsRoot10) {
                $roots += [string]$props.KitsRoot10
            }
        }
    }
    $defaultKit = Join-Path ${env:ProgramFiles(x86)} "Windows Kits\10"
    if (Test-Path $defaultKit) { $roots += $defaultKit }

    foreach ($root in ($roots | Select-Object -Unique)) {
        $binDir = Join-Path $root "bin"
        if (-not (Test-Path $binDir)) { continue }
        $verDirs = Get-ChildItem -Path $binDir -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -match '^\d+\.\d+\.\d+\.\d+$' } |
            Sort-Object { [version]$_.Name } -Descending
        foreach ($verDir in $verDirs) {
            $candidate = Join-Path $verDir.FullName (Join-Path "x64" $ToolName)
            if (Test-Path $candidate) { return $candidate }
        }
        $fallbackCandidate = Join-Path $binDir (Join-Path "x64" $ToolName)
        if (Test-Path $fallbackCandidate) { return $fallbackCandidate }
    }
    throw "Unable to locate Windows SDK tool '$ToolName'."
}

if (-not (Test-Path $SourceDir)) {
    throw "MSIX source directory not found: $SourceDir"
}
$MainExe = Join-Path $SourceDir "Krypton Player.exe"
if (-not (Test-Path $MainExe)) {
    throw "Main executable missing from source directory: $MainExe"
}
if (-not (Test-Path $TemplatePath)) {
    throw "AppxManifest template not found: $TemplatePath"
}
if (-not (Test-Path $AssetsDir)) {
    throw "MSIX Assets directory not found: $AssetsDir"
}

$PfxBase64 = if (-not [string]::IsNullOrWhiteSpace($env:MSIX_PFX_BASE64)) {
    $env:MSIX_PFX_BASE64
} elseif (-not [string]::IsNullOrWhiteSpace($env:WINDOWS_PFX_BASE64)) {
    $env:WINDOWS_PFX_BASE64
} else {
    ""
}
$PfxPassword = if (-not [string]::IsNullOrWhiteSpace($env:MSIX_PFX_PASSWORD)) {
    $env:MSIX_PFX_PASSWORD
} elseif (-not [string]::IsNullOrWhiteSpace($env:WINDOWS_PFX_PASSWORD)) {
    $env:WINDOWS_PFX_PASSWORD
} else {
    ""
}
$ExplicitPfxPath = $env:WINDOWS_CERT_PFX_PATH
$TempPfx = $null
$PfxToUse = $ExplicitPfxPath

if (-not [string]::IsNullOrWhiteSpace($PfxBase64)) {
    $TempPfx = Join-Path ([System.IO.Path]::GetTempPath()) ("krypton-msix-" + [Guid]::NewGuid().ToString("N") + ".pfx")
    [System.IO.File]::WriteAllBytes($TempPfx, [Convert]::FromBase64String($PfxBase64.Trim()))
    $PfxToUse = $TempPfx
}

try {
    # Validate Publisher matches signing cert Subject when PFX is provided so SignTool never fails 0x8007000B
    if ($PfxToUse -and (Test-Path $PfxToUse)) {
        try {
            $certFlags = [System.Security.Cryptography.X509Certificates.X509KeyStorageFlags]::EphemeralKeySet
            $cert = if ([string]::IsNullOrWhiteSpace($PfxPassword)) {
                [System.Security.Cryptography.X509Certificates.X509Certificate2]::new($PfxToUse, "", $certFlags)
            } else {
                [System.Security.Cryptography.X509Certificates.X509Certificate2]::new($PfxToUse, $PfxPassword, $certFlags)
            }
            if ($cert.Subject -and ($cert.Subject -ne $Publisher)) {
                Write-Host "Aligning MSIX Publisher to certificate Subject: $($cert.Subject)"
                $Publisher = $cert.Subject
            }
            $cert.Dispose()
        } catch {
            Write-Warning "Could not inspect PFX certificate Subject pre-pack: $_"
        }
    }

    $VersionQuad = ConvertTo-VersionQuad -RawVersion $Version
    $MakeAppxExe = Find-WindowsSdkTool -ToolName "MakeAppx.exe"
    Write-Host "Using MakeAppx: $MakeAppxExe (MSIX Identity=$IdentityName, Publisher=$Publisher, Version=$VersionQuad)"

    if (Test-Path $StageDir) {
        Remove-Item -Path $StageDir -Recurse -Force
    }
    New-Item -ItemType Directory -Path $StageDir -Force | Out-Null
    Copy-Item -Path (Join-Path $SourceDir "*") -Destination $StageDir -Recurse -Force

    $StageAssets = Join-Path $StageDir "Assets"
    New-Item -ItemType Directory -Path $StageAssets -Force | Out-Null
    Copy-Item -Path (Join-Path $AssetsDir "*.png") -Destination $StageAssets -Force

    $Utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    $TemplateContent = [System.IO.File]::ReadAllText($TemplatePath, $Utf8NoBom)
    $EscIdentity = [System.Security.SecurityElement]::Escape($IdentityName)
    $EscPublisher = [System.Security.SecurityElement]::Escape($Publisher)
    $EscVersion = [System.Security.SecurityElement]::Escape($VersionQuad)

    $ManifestXml = $TemplateContent.
        Replace("@IDENTITY_NAME@", $EscIdentity).
        Replace("@PUBLISHER@", $EscPublisher).
        Replace("@VERSION_QUAD@", $EscVersion)

    $ManifestOutPath = Join-Path $StageDir "AppxManifest.xml"
    [System.IO.File]::WriteAllText($ManifestOutPath, $ManifestXml, $Utf8NoBom)

    $OutParent = Split-Path -Parent $OutputMsix
    if (-not [string]::IsNullOrWhiteSpace($OutParent)) {
        New-Item -ItemType Directory -Path $OutParent -Force | Out-Null
    }
    if (Test-Path $OutputMsix) {
        Remove-Item -Path $OutputMsix -Force
    }

    & $MakeAppxExe pack /o /d $StageDir /p $OutputMsix
    if ($LASTEXITCODE -ne 0) {
        throw "MakeAppx.exe failed with exit code $LASTEXITCODE"
    }

    if ($PfxToUse -and (Test-Path $PfxToUse)) {
        $SignToolExe = Find-WindowsSdkTool -ToolName "SignTool.exe"
        $signArgs = @("sign", "/fd", "SHA256", "/f", $PfxToUse)
        if (-not [string]::IsNullOrWhiteSpace($PfxPassword)) {
            $signArgs += @("/p", $PfxPassword)
        }
        $signArgs += @("/tr", "http://timestamp.digicert.com", "/td", "SHA256", $OutputMsix)
        & $SignToolExe @signArgs
        if ($LASTEXITCODE -ne 0) {
            Write-Warning "Timestamped SignTool failed ($LASTEXITCODE); retrying MSIX signing without timestamp..."
            $fallbackArgs = @("sign", "/fd", "SHA256", "/f", $PfxToUse)
            if (-not [string]::IsNullOrWhiteSpace($PfxPassword)) {
                $fallbackArgs += @("/p", $PfxPassword)
            }
            $fallbackArgs += $OutputMsix
            & $SignToolExe @fallbackArgs
            if ($LASTEXITCODE -ne 0) {
                throw "SignTool.exe failed signing MSIX with exit code $LASTEXITCODE"
            }
        }
        & $SignToolExe verify /pa $OutputMsix
        if ($LASTEXITCODE -ne 0) {
            Write-Warning "SignTool verify /pa returned $LASTEXITCODE (expected if self-signed test cert is not in machine trust store)."
        }
        Write-Host "Signed MSIX package: $OutputMsix"
    } else {
        Write-Host "MSIX signing skipped (unsigned Store/CI package created at $OutputMsix)."
    }

    Write-Host "MSIX packaged successfully: $OutputMsix"
} finally {
    if ($TempPfx -and (Test-Path $TempPfx)) {
        Remove-Item -Path $TempPfx -Force -ErrorAction SilentlyContinue
    }
}
