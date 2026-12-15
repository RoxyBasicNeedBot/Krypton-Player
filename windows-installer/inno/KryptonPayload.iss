; Krypton Player Universal Inno Setup 6.x Payload Engine
; Per-user Chrome-like installation into %LOCALAPPDATA%\Programs\Krypton Player (no UAC elevation required).
; Typically compiled via build_windows_installer.ps1 and embedded into KryptonPlayer-Setup-x64.exe.

#ifndef AppName
  #define AppName "Krypton Player"
#endif
#ifndef AppPublisher
  #define AppPublisher "RoxyBasicNeedBot"
#endif
#ifndef AppVersion
  #define AppVersion "0.16.84"
#endif
#ifndef VersionQuad
  #define VersionQuad "0.16.84.0"
#endif
#ifndef SourceDir
  #define SourceDir "..\..\desktopApp\build\compose\binaries\main\app\Krypton Player"
#endif
#ifndef OutputDir
  #define OutputDir "..\build"
#endif

[Setup]
AppId={{9B7E4F3A-8C12-4F5A-9D01-7F6A3C8B2E10}
AppName={#AppName}
AppVersion={#AppVersion}
AppVerName={#AppName} {#AppVersion}
AppPublisher={#AppPublisher}
AppPublisherURL=https://github.com/RoxyBasicNeedBot/Krypton-Player
AppSupportURL=https://github.com/RoxyBasicNeedBot/Krypton-Player/issues
AppUpdatesURL=https://github.com/RoxyBasicNeedBot/Krypton-Player/releases
VersionInfoVersion={#VersionQuad}
VersionInfoTextVersion={#AppVersion}
VersionInfoCompany={#AppPublisher}
VersionInfoDescription={#AppName} Setup Payload
VersionInfoProductName={#AppName}
VersionInfoProductVersion={#VersionQuad}
PrivilegesRequired=lowest
WizardStyle=modern
Compression=lzma2/max
SolidCompression=yes
LZMAUseSeparateProcess=yes
ArchitecturesAllowed=x64
ArchitecturesInstallIn64BitMode=x64
DefaultDirName={localappdata}\Programs\Krypton Player
DefaultGroupName=Krypton Player
DisableProgramGroupPage=yes
AllowNoIcons=yes
SetupIconFile=..\..\desktopApp\packaging\icons\krypton.ico
UninstallDisplayIcon={app}\Krypton Player.exe
UninstallDisplayName={#AppName}
OutputDir={#OutputDir}
OutputBaseFilename=KryptonInnoPayload
ChangesAssociations=yes
CloseApplications=yes
CloseApplicationsFilter=*.exe,*.dll
RestartApplications=no

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"
Name: "associatefiles"; Description: "Register supported video, audio, and subtitle file associations"; GroupDescription: "File Associations:"

[Files]
; Bundles Krypton Player.exe, runtime\, app\, libmpv-2.dll, tdjni.dll, OpenSSL/zlib DLLs, and shaders
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
; Inno Setup automatically appends .lnk to icon filenames
Name: "{autoprograms}\Krypton Player"; Filename: "{app}\Krypton Player.exe"; WorkingDir: "{app}"; IconFilename: "{app}\Krypton Player.exe"
Name: "{autodesktop}\Krypton Player"; Filename: "{app}\Krypton Player.exe"; WorkingDir: "{app}"; IconFilename: "{app}\Krypton Player.exe"; Tasks: desktopicon

[Registry]
; Per-user ProgID registration under HKCU\Software\Classes (zero admin privileges required)
Root: HKCU; Subkey: "Software\Classes\KryptonPlayer.Media"; ValueType: string; ValueName: ""; ValueData: "Krypton Player Media"; Flags: uninsdeletekey; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\KryptonPlayer.Media"; ValueType: string; ValueName: "FriendlyTypeName"; ValueData: "Krypton Player Media"; Flags: uninsdeletekey; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\KryptonPlayer.Media\DefaultIcon"; ValueType: string; ValueName: ""; ValueData: """{app}\Krypton Player.exe"",0"; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\KryptonPlayer.Media\shell\open"; ValueType: string; ValueName: "FriendlyAppName"; ValueData: "Krypton Player"; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\KryptonPlayer.Media\shell\open\command"; ValueType: string; ValueName: ""; ValueData: """{app}\Krypton Player.exe"" ""%1"""; Tasks: associatefiles

; Per-user Application registration + SupportedTypes
Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe"; ValueType: string; ValueName: "FriendlyAppName"; ValueData: "Krypton Player"; Flags: uninsdeletekey; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\DefaultIcon"; ValueType: string; ValueName: ""; ValueData: """{app}\Krypton Player.exe"",0"; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\shell\open\command"; ValueType: string; ValueName: ""; ValueData: """{app}\Krypton Player.exe"" ""%1"""; Tasks: associatefiles

; Windows Default Apps Capabilities registration (per-user HKCU)
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities"; ValueType: string; ValueName: "ApplicationName"; ValueData: "Krypton Player"; Flags: uninsdeletekey; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities"; ValueType: string; ValueName: "ApplicationDescription"; ValueData: "Liquid Glass Media & Telegram Cloud Player"; Flags: uninsdeletekey; Tasks: associatefiles
Root: HKCU; Subkey: "Software\RegisteredApplications"; ValueType: string; ValueName: "KryptonPlayer"; ValueData: "Software\KryptonPlayer\Capabilities"; Flags: uninsdeletevalue; Tasks: associatefiles

; Media & Subtitle Extensions: SupportedTypes, OpenWithProgids, and Capabilities\FileAssociations
Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".mp4"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.mp4\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mp4"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".mkv"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.mkv\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mkv"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".webm"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.webm\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".webm"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".mov"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.mov\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mov"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".avi"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.avi\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".avi"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".flv"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.flv\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".flv"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".m4v"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.m4v\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".m4v"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".ts"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.ts\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".ts"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".wmv"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.wmv\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".wmv"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".mp3"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.mp3\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mp3"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".flac"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.flac\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".flac"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".srt"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.srt\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".srt"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".ass"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.ass\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".ass"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

Root: HKCU; Subkey: "Software\Classes\Applications\Krypton Player.exe\SupportedTypes"; ValueType: string; ValueName: ".vtt"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\Classes\.vtt\OpenWithProgids"; ValueType: string; ValueName: "KryptonPlayer.Media"; ValueData: ""; Flags: uninsdeletevalue; Tasks: associatefiles
Root: HKCU; Subkey: "Software\KryptonPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".vtt"; ValueData: "KryptonPlayer.Media"; Flags: uninsdeletevalue; Tasks: associatefiles

[Run]
; Direct launch from Inno GUI mode only (silent bootstrapper handles auto-launch cleanly)
Filename: "{app}\Krypton Player.exe"; Description: "{cm:LaunchProgram,Krypton Player}"; Flags: nowait postinstall skipifsilent
