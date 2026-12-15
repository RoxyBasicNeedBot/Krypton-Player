// Krypton Player Custom Frameless Liquid Glass Windows Bootstrapper (Win32 / GDI+ / C++17)
// Static CRT (/MT), Per-Monitor V2 DPI aware, zero external DLL dependencies.

#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif

#include <windows.h>
#include <windowsx.h>
#include <dwmapi.h>
#include <objidl.h>
#include <shlobj.h>
#include <shobjidl.h>
#include <shellapi.h>
#include <shlwapi.h>
#include <commctrl.h>

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

namespace Gdiplus {
using std::max;
using std::min;
}  // namespace Gdiplus

#include <gdiplus.h>

#include "resource.h"

#ifdef KRYPTON_USE_BUILD_VERSION_H
#include "krypton_version.h"
#endif

#ifndef KRYPTON_APP_VERSION
#define KRYPTON_APP_VERSION "0.16.84"
#endif

#pragma comment(lib, "user32.lib")
#pragma comment(lib, "gdi32.lib")
#pragma comment(lib, "gdiplus.lib")
#pragma comment(lib, "dwmapi.lib")
#pragma comment(lib, "shell32.lib")
#pragma comment(lib, "ole32.lib")
#pragma comment(lib, "uuid.lib")
#pragma comment(lib, "shlwapi.lib")
#pragma comment(lib, "comctl32.lib")
#pragma comment(lib, "advapi32.lib")

namespace {

constexpr wchar_t kWindowClassName[] = L"KryptonPlayerSetupWindow";
constexpr wchar_t kUninstallRegKey[] =
    L"Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\{9B7E4F3A-8C12-4F5A-9D01-7F6A3C8B2E10}_is1";
constexpr int kCardWidthDip = 560;
constexpr int kCardHeightDip = 370;
constexpr UINT_PTR kAnimTimerId = 1;
constexpr UINT kMsgInstallDone = WM_APP + 1;
constexpr DWORD kDwmWindowCornerPreference = 33;
constexpr DWORD kDwmBorderColor = 34;
constexpr DWORD kDwmRoundCorner = 2;

enum class SetupPage {
    Ready,
    Installing,
    Error,
};

enum class HitTarget {
    None,
    CloseBtn,
    ChangeFolderBtn,
    ToggleRow,
    InstallBtn,
    RetryBtn,
    ErrorCloseBtn,
};

struct CliOptions {
    bool silent = false;
    bool uninstall = false;
    bool launchAfterSilent = false;
    bool createShortcutsAndAssoc = true;
    std::wstring installDir;
};

struct LayoutMetrics {
    Gdiplus::RectF closeBtn;
    Gdiplus::RectF folderPill;
    Gdiplus::RectF changeFolderBtn;
    Gdiplus::RectF toggleRow;
    Gdiplus::RectF toggleSwitch;
    Gdiplus::RectF installBtn;
    Gdiplus::RectF progressTrack;
    Gdiplus::RectF errorBox;
    Gdiplus::RectF retryBtn;
    Gdiplus::RectF errorCloseBtn;
};

struct TempFileGuard {
    std::wstring path;
    ~TempFileGuard() {
        if (!path.empty()) {
            DeleteFileW(path.c_str());
        }
    }
};

inline std::wstring ToWideLiteral(const wchar_t* s) {
    return s ? std::wstring(s) : std::wstring();
}

inline std::wstring ToWideLiteral(const char* s) {
    if (!s || !*s) {
        return std::wstring();
    }
    int len = MultiByteToWideChar(CP_UTF8, 0, s, -1, nullptr, 0);
    if (len <= 1) {
        return std::wstring();
    }
    std::wstring out(static_cast<size_t>(len - 1), L'\0');
    MultiByteToWideChar(CP_UTF8, 0, s, -1, &out[0], len);
    return out;
}

inline std::wstring TrimQuotesAndTrailingSlash(std::wstring s) {
    while (!s.empty() && (s.front() == L' ' || s.front() == L'\t')) {
        s.erase(s.begin());
    }
    while (!s.empty() && (s.back() == L' ' || s.back() == L'\t')) {
        s.pop_back();
    }
    if (s.size() >= 2 && s.front() == L'"' && s.back() == L'"') {
        s = s.substr(1, s.size() - 2);
    }
    while (s.size() > 3 && (s.back() == L'\\' || s.back() == L'/')) {
        s.pop_back();
    }
    return s;
}

inline bool EqualsIgnoreCase(const wchar_t* a, const wchar_t* b) {
    return _wcsicmp(a, b) == 0;
}

inline bool StartsWithIgnoreCase(const std::wstring& value, const wchar_t* prefix) {
    size_t plen = wcslen(prefix);
    if (value.size() < plen) {
        return false;
    }
    return _wcsnicmp(value.c_str(), prefix, plen) == 0;
}

UINT QueryWindowDpi(HWND hwnd) {
    using GetDpiForWindowFn = UINT(WINAPI*)(HWND);
    static auto fn = reinterpret_cast<GetDpiForWindowFn>(
        GetProcAddress(GetModuleHandleW(L"user32.dll"), "GetDpiForWindow"));
    if (fn && hwnd) {
        UINT d = fn(hwnd);
        if (d >= 72) {
            return d;
        }
    }
    HDC hdc = GetDC(hwnd);
    int px = hdc ? GetDeviceCaps(hdc, LOGPIXELSX) : 96;
    if (hdc) {
        ReleaseDC(hwnd, hdc);
    }
    return px >= 72 ? static_cast<UINT>(px) : 96u;
}

inline int ScaleDip(int dip, UINT dpi) {
    return static_cast<int>(std::lround(static_cast<double>(dip) * static_cast<double>(dpi) / 96.0));
}

inline float ScaleDipF(float dip, UINT dpi) {
    return dip * (static_cast<float>(dpi) / 96.0f);
}

std::wstring GetDefaultInstallDir() {
    PWSTR localAppData = nullptr;
    std::wstring base;
    if (SUCCEEDED(SHGetKnownFolderPath(FOLDERID_LocalAppData, 0, nullptr, &localAppData)) && localAppData) {
        base = localAppData;
        CoTaskMemFree(localAppData);
    } else {
        wchar_t buf[MAX_PATH] = {};
        DWORD n = GetEnvironmentVariableW(L"LOCALAPPDATA", buf, MAX_PATH);
        if (n > 0 && n < MAX_PATH) {
            base = buf;
        } else {
            base = L"C:\\Users\\Public";
        }
    }
    base = TrimQuotesAndTrailingSlash(base);
    return base + L"\\Programs\\Krypton Player";
}

std::wstring ReadRegStringValue(HKEY root, const wchar_t* subkey, const wchar_t* valueName) {
    HKEY hKey = nullptr;
    if (RegOpenKeyExW(root, subkey, 0, KEY_READ, &hKey) != ERROR_SUCCESS) {
        return L"";
    }
    DWORD type = 0;
    DWORD bytes = 0;
    std::wstring result;
    if (RegQueryValueExW(hKey, valueName, nullptr, &type, nullptr, &bytes) == ERROR_SUCCESS &&
        (type == REG_SZ || type == REG_EXPAND_SZ) && bytes >= sizeof(wchar_t)) {
        std::wstring buf(bytes / sizeof(wchar_t), L'\0');
        if (RegQueryValueExW(hKey, valueName, nullptr, &type, reinterpret_cast<BYTE*>(&buf[0]), &bytes) ==
            ERROR_SUCCESS) {
            while (!buf.empty() && buf.back() == L'\0') {
                buf.pop_back();
            }
            result = buf;
        }
    }
    RegCloseKey(hKey);
    return result;
}

CliOptions ParseCommandLineOptions() {
    CliOptions opts;
    opts.installDir = GetDefaultInstallDir();

    int argc = 0;
    LPWSTR* argv = CommandLineToArgvW(GetCommandLineW(), &argc);
    if (!argv) {
        return opts;
    }

    for (int i = 1; i < argc; ++i) {
        std::wstring arg = argv[i] ? argv[i] : L"";
        if (EqualsIgnoreCase(arg.c_str(), L"/S") ||
            EqualsIgnoreCase(arg.c_str(), L"-S") ||
            EqualsIgnoreCase(arg.c_str(), L"/SILENT") ||
            EqualsIgnoreCase(arg.c_str(), L"/VERYSILENT") ||
            EqualsIgnoreCase(arg.c_str(), L"--silent")) {
            opts.silent = true;
        } else if (EqualsIgnoreCase(arg.c_str(), L"/UNINSTALL") ||
                   EqualsIgnoreCase(arg.c_str(), L"-UNINSTALL") ||
                   EqualsIgnoreCase(arg.c_str(), L"--uninstall")) {
            opts.uninstall = true;
        } else if (EqualsIgnoreCase(arg.c_str(), L"/LAUNCH") ||
                   EqualsIgnoreCase(arg.c_str(), L"--launch")) {
            opts.launchAfterSilent = true;
        } else if (EqualsIgnoreCase(arg.c_str(), L"/NOTASKS") ||
                   EqualsIgnoreCase(arg.c_str(), L"/NODESKTOP")) {
            opts.createShortcutsAndAssoc = false;
        } else if (StartsWithIgnoreCase(arg, L"/DIR=")) {
            std::wstring val = TrimQuotesAndTrailingSlash(arg.substr(5));
            if (!val.empty()) {
                opts.installDir = val;
            }
        } else if (StartsWithIgnoreCase(arg, L"-DIR=")) {
            std::wstring val = TrimQuotesAndTrailingSlash(arg.substr(5));
            if (!val.empty()) {
                opts.installDir = val;
            }
        } else if (EqualsIgnoreCase(arg.c_str(), L"/DIR") && i + 1 < argc) {
            std::wstring val = TrimQuotesAndTrailingSlash(argv[++i]);
            if (!val.empty()) {
                opts.installDir = val;
            }
        }
    }

    LocalFree(argv);
    return opts;
}

std::wstring FormatWin32Error(DWORD code) {
    LPWSTR msgBuf = nullptr;
    DWORD flags = FORMAT_MESSAGE_ALLOCATE_BUFFER | FORMAT_MESSAGE_FROM_SYSTEM | FORMAT_MESSAGE_IGNORE_INSERTS;
    DWORD len = FormatMessageW(flags, nullptr, code, 0, reinterpret_cast<LPWSTR>(&msgBuf), 0, nullptr);
    std::wstring text;
    if (len > 0 && msgBuf) {
        text.assign(msgBuf, len);
        while (!text.empty() && (text.back() == L'\r' || text.back() == L'\n' || text.back() == L' ')) {
            text.pop_back();
        }
        LocalFree(msgBuf);
    }
    if (text.empty()) {
        text = L"Error code " + std::to_wstring(code);
    }
    return text;
}

bool ExtractEmbeddedPayload(
    HINSTANCE hInst,
    const std::wstring& destPath,
    const std::function<void(double)>& onProgress,
    std::wstring& outError) {
    HRSRC hRes = FindResourceW(hInst, MAKEINTRESOURCEW(IDR_INNO_PAYLOAD), RT_RCDATA);
    if (!hRes) {
        outError = L"Embedded installer payload resource not found (" + FormatWin32Error(GetLastError()) + L").";
        return false;
    }

    DWORD totalSize = SizeofResource(hInst, hRes);
    HGLOBAL hMem = LoadResource(hInst, hRes);
    const void* rawPtr = hMem ? LockResource(hMem) : nullptr;
    if (!rawPtr || totalSize == 0) {
        outError = L"Failed to load embedded installer payload (" + FormatWin32Error(GetLastError()) + L").";
        return false;
    }

    HANDLE hFile = CreateFileW(
        destPath.c_str(),
        GENERIC_WRITE,
        0,
        nullptr,
        CREATE_ALWAYS,
        FILE_ATTRIBUTE_TEMPORARY,
        nullptr);
    if (hFile == INVALID_HANDLE_VALUE) {
        outError = L"Unable to create temporary setup file (" + FormatWin32Error(GetLastError()) + L").";
        return false;
    }

    const uint8_t* bytes = static_cast<const uint8_t*>(rawPtr);
    DWORD offset = 0;
    constexpr DWORD kChunkSize = 1024 * 1024;
    while (offset < totalSize) {
        DWORD toWrite = std::min<DWORD>(kChunkSize, totalSize - offset);
        DWORD written = 0;
        if (!WriteFile(hFile, bytes + offset, toWrite, &written, nullptr) || written != toWrite) {
            DWORD err = GetLastError();
            CloseHandle(hFile);
            outError = L"Failed writing temporary installer payload (" + FormatWin32Error(err) + L").";
            return false;
        }
        offset += written;
        if (onProgress) {
            onProgress(static_cast<double>(offset) / static_cast<double>(totalSize));
        }
    }

    FlushFileBuffers(hFile);
    CloseHandle(hFile);
    return true;
}

std::wstring BuildTempPayloadPath() {
    wchar_t tempDir[MAX_PATH] = {};
    DWORD len = GetTempPathW(MAX_PATH, tempDir);
    std::wstring base = (len > 0 && len < MAX_PATH) ? std::wstring(tempDir) : L"C:\\Windows\\Temp\\";
    if (!base.empty() && base.back() != L'\\') {
        base.push_back(L'\\');
    }
    return base + L"KryptonPayload_" + std::to_wstring(GetCurrentProcessId()) + L".exe";
}

DWORD ExecuteProcessAndWait(
    const std::wstring& exePath,
    const std::wstring& args,
    bool suppressConsoleWindow,
    std::wstring& outError) {
    std::wstring cmdLine = args.empty()
                               ? (L"\"" + exePath + L"\"")
                               : (L"\"" + exePath + L"\" " + args);
    STARTUPINFOW si = {};
    si.cb = sizeof(si);
    PROCESS_INFORMATION pi = {};
    DWORD flags = suppressConsoleWindow ? CREATE_NO_WINDOW : 0;

    if (!CreateProcessW(
            exePath.c_str(),
            &cmdLine[0],
            nullptr,
            nullptr,
            FALSE,
            flags,
            nullptr,
            nullptr,
            &si,
            &pi)) {
        DWORD err = GetLastError();
        outError = L"Failed to start installer engine (" + FormatWin32Error(err) + L").";
        return err ? err : 1;
    }

    WaitForSingleObject(pi.hProcess, INFINITE);
    DWORD exitCode = 1;
    if (!GetExitCodeProcess(pi.hProcess, &exitCode)) {
        exitCode = 1;
    }
    CloseHandle(pi.hThread);
    CloseHandle(pi.hProcess);

    if (exitCode != 0) {
        outError = L"Installer engine exited with code " + std::to_wstring(exitCode) + L".";
    }
    return exitCode;
}

bool LaunchInstalledApp(const std::wstring& installDir) {
    std::wstring cleanDir = TrimQuotesAndTrailingSlash(installDir);
    std::wstring exePath = cleanDir + L"\\Krypton Player.exe";
    HINSTANCE res = ShellExecuteW(nullptr, L"open", exePath.c_str(), nullptr, cleanDir.c_str(), SW_SHOWNORMAL);
    if (reinterpret_cast<INT_PTR>(res) > 32) {
        return true;
    }

    std::wstring cmdLine = L"\"" + exePath + L"\"";
    STARTUPINFOW si = {};
    si.cb = sizeof(si);
    PROCESS_INFORMATION pi = {};
    if (CreateProcessW(
            exePath.c_str(),
            &cmdLine[0],
            nullptr,
            nullptr,
            FALSE,
            0,
            nullptr,
            cleanDir.c_str(),
            &si,
            &pi)) {
        CloseHandle(pi.hThread);
        CloseHandle(pi.hProcess);
        return true;
    }
    return false;
}

int RunUninstallMode(const CliOptions& opts) {
    std::wstring uninstallerPath;
    std::wstring candidate = TrimQuotesAndTrailingSlash(opts.installDir) + L"\\unins000.exe";
    if (GetFileAttributesW(candidate.c_str()) != INVALID_FILE_ATTRIBUTES) {
        uninstallerPath = candidate;
    } else {
        std::wstring regLoc = TrimQuotesAndTrailingSlash(
            ReadRegStringValue(HKEY_CURRENT_USER, kUninstallRegKey, L"InstallLocation"));
        if (!regLoc.empty()) {
            std::wstring fromLoc = regLoc + L"\\unins000.exe";
            if (GetFileAttributesW(fromLoc.c_str()) != INVALID_FILE_ATTRIBUTES) {
                uninstallerPath = fromLoc;
            }
        }
        if (uninstallerPath.empty()) {
            std::wstring uninstStr = TrimQuotesAndTrailingSlash(
                ReadRegStringValue(HKEY_CURRENT_USER, kUninstallRegKey, L"UninstallString"));
            if (!uninstStr.empty() && GetFileAttributesW(uninstStr.c_str()) != INVALID_FILE_ATTRIBUTES) {
                uninstallerPath = uninstStr;
            }
        }
    }

    if (uninstallerPath.empty()) {
        if (!opts.silent) {
            MessageBoxW(
                nullptr,
                L"Krypton Player does not appear to be installed in the selected folder.",
                L"Krypton Player Uninstall",
                MB_OK | MB_ICONINFORMATION);
        }
        return ERROR_FILE_NOT_FOUND;
    }

    std::wstring args = opts.silent ? L"/VERYSILENT /SUPPRESSMSGBOXES /NORESTART" : L"";
    std::wstring err;
    DWORD code = ExecuteProcessAndWait(uninstallerPath, args, opts.silent, err);
    return static_cast<int>(code);
}

int RunSilentInstallMode(HINSTANCE hInst, const CliOptions& opts) {
    TempFileGuard payloadGuard{BuildTempPayloadPath()};
    std::wstring err;
    if (!ExtractEmbeddedPayload(hInst, payloadGuard.path, nullptr, err)) {
        return 1;
    }

    std::wstring cleanDir = TrimQuotesAndTrailingSlash(opts.installDir);
    std::wstring tasks = opts.createShortcutsAndAssoc
                             ? L"desktopicon,associatefiles"
                             : L"!desktopicon,!associatefiles";
    std::wstring args =
        L"/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /CLOSEAPPLICATIONS /DIR=\"" + cleanDir +
        L"\" /TASKS=\"" + tasks + L"\"";

    DWORD code = ExecuteProcessAndWait(payloadGuard.path, args, true, err);
    if (code == 0 && opts.launchAfterSilent) {
        LaunchInstalledApp(cleanDir);
    }
    return static_cast<int>(code);
}

std::unique_ptr<Gdiplus::Bitmap> LoadEmbeddedPngBitmap(HINSTANCE hInst, UINT resourceId) {
    HRSRC hRes = FindResourceW(hInst, MAKEINTRESOURCEW(resourceId), RT_RCDATA);
    if (!hRes) {
        return nullptr;
    }
    DWORD size = SizeofResource(hInst, hRes);
    HGLOBAL hMem = LoadResource(hInst, hRes);
    const void* raw = hMem ? LockResource(hMem) : nullptr;
    if (!raw || size == 0) {
        return nullptr;
    }
    IStream* stream = SHCreateMemStream(static_cast<const BYTE*>(raw), size);
    if (!stream) {
        return nullptr;
    }
    std::unique_ptr<Gdiplus::Bitmap> bmp(Gdiplus::Bitmap::FromStream(stream));
    stream->Release();
    if (!bmp || bmp->GetLastStatus() != Gdiplus::Ok) {
        return nullptr;
    }
    return bmp;
}

void AddRoundedRectPath(Gdiplus::GraphicsPath& path, const Gdiplus::RectF& rect, float radius) {
    float r = std::min(radius, std::min(rect.Width, rect.Height) * 0.5f);
    if (r <= 0.5f) {
        path.AddRectangle(rect);
        return;
    }
    float d = r * 2.0f;
    path.AddArc(rect.X, rect.Y, d, d, 180.0f, 90.0f);
    path.AddArc(rect.GetRight() - d, rect.Y, d, d, 270.0f, 90.0f);
    path.AddArc(rect.GetRight() - d, rect.GetBottom() - d, d, d, 0.0f, 90.0f);
    path.AddArc(rect.X, rect.GetBottom() - d, d, d, 90.0f, 90.0f);
    path.CloseFigure();
}

void FillRoundedRect(
    Gdiplus::Graphics& g,
    const Gdiplus::RectF& rect,
    float radius,
    const Gdiplus::Brush& brush) {
    Gdiplus::GraphicsPath path;
    AddRoundedRectPath(path, rect, radius);
    g.FillPath(&brush, &path);
}

void DrawRoundedRect(
    Gdiplus::Graphics& g,
    const Gdiplus::RectF& rect,
    float radius,
    const Gdiplus::Pen& pen) {
    Gdiplus::GraphicsPath path;
    AddRoundedRectPath(path, rect, radius);
    g.DrawPath(&pen, &path);
}

LayoutMetrics ComputeLayout(UINT dpi) {
    auto f = [dpi](float dip) { return ScaleDipF(dip, dpi); };
    LayoutMetrics m;
    m.closeBtn = Gdiplus::RectF(f(514.0f), f(14.0f), f(30.0f), f(30.0f));
    m.folderPill = Gdiplus::RectF(f(34.0f), f(196.0f), f(492.0f), f(42.0f));
    m.changeFolderBtn = Gdiplus::RectF(f(414.0f), f(203.0f), f(104.0f), f(28.0f));
    m.toggleRow = Gdiplus::RectF(f(34.0f), f(250.0f), f(492.0f), f(38.0f));
    m.toggleSwitch = Gdiplus::RectF(f(44.0f), f(260.0f), f(34.0f), f(18.0f));
    m.installBtn = Gdiplus::RectF(f(352.0f), f(302.0f), f(174.0f), f(42.0f));
    m.progressTrack = Gdiplus::RectF(f(34.0f), f(244.0f), f(492.0f), f(12.0f));
    m.errorBox = Gdiplus::RectF(f(34.0f), f(216.0f), f(492.0f), f(70.0f));
    m.errorCloseBtn = Gdiplus::RectF(f(282.0f), f(302.0f), f(108.0f), f(42.0f));
    m.retryBtn = Gdiplus::RectF(f(402.0f), f(302.0f), f(124.0f), f(42.0f));
    return m;
}

bool ContainsPoint(const Gdiplus::RectF& r, int x, int y) {
    return r.Contains(static_cast<Gdiplus::REAL>(x), static_cast<Gdiplus::REAL>(y));
}

struct InstallerAppState {
    HINSTANCE hInst = nullptr;
    HWND hwnd = nullptr;
    UINT dpi = 96;
    bool useWin10FallbackRegion = false;

    std::wstring appVersion;
    std::wstring installDir;
    bool createShortcutsAndAssoc = true;

    SetupPage page = SetupPage::Ready;
    HitTarget hoverTarget = HitTarget::None;
    HitTarget pressedTarget = HitTarget::None;
    bool trackingMouseLeave = false;

    std::unique_ptr<Gdiplus::Bitmap> logoBitmap;

    std::thread worker;
    mutable std::mutex errorMutex;
    std::wstring errorMessage;
    std::atomic<int> stepPhase{0};
    std::atomic<double> targetProgress{0.0};
    std::atomic<DWORD> childExitCode{0};
    double displayedProgress = 0.0;
    double shimmerPhase = 0.0;
    bool launchPending = false;
    ULONGLONG launchTickStart = 0;
};

HitTarget HitTestControls(const InstallerAppState& st, int x, int y) {
    LayoutMetrics m = ComputeLayout(st.dpi);

    if (st.page != SetupPage::Installing && ContainsPoint(m.closeBtn, x, y)) {
        return HitTarget::CloseBtn;
    }

    if (st.page == SetupPage::Ready) {
        if (ContainsPoint(m.changeFolderBtn, x, y)) {
            return HitTarget::ChangeFolderBtn;
        }
        if (ContainsPoint(m.toggleRow, x, y)) {
            return HitTarget::ToggleRow;
        }
        if (ContainsPoint(m.installBtn, x, y)) {
            return HitTarget::InstallBtn;
        }
    } else if (st.page == SetupPage::Error) {
        if (ContainsPoint(m.errorCloseBtn, x, y)) {
            return HitTarget::ErrorCloseBtn;
        }
        if (ContainsPoint(m.retryBtn, x, y)) {
            return HitTarget::RetryBtn;
        }
    }
    return HitTarget::None;
}

std::wstring BrowseForInstallFolder(HWND owner, const std::wstring& initialPath) {
    IFileOpenDialog* dlg = nullptr;
    HRESULT hr = CoCreateInstance(
        CLSID_FileOpenDialog,
        nullptr,
        CLSCTX_INPROC_SERVER,
        IID_PPV_ARGS(&dlg));
    if (FAILED(hr) || !dlg) {
        return L"";
    }

    DWORD options = 0;
    if (SUCCEEDED(dlg->GetOptions(&options))) {
        dlg->SetOptions(options | FOS_PICKFOLDERS | FOS_PATHMUSTEXIST | FOS_FORCEFILESYSTEM);
    }
    dlg->SetTitle(L"Choose Krypton Player Install Folder");

    // Walk up to the nearest existing ancestor folder so FileOpenDialog opens cleanly
    std::wstring probe = TrimQuotesAndTrailingSlash(initialPath);
    while (!probe.empty() && GetFileAttributesW(probe.c_str()) == INVALID_FILE_ATTRIBUTES) {
        size_t pos = probe.find_last_of(L"\\/");
        if (pos == std::wstring::npos || pos <= 2) {
            probe.clear();
            break;
        }
        probe = probe.substr(0, pos);
    }

    IShellItem* startItem = nullptr;
    if (!probe.empty() &&
        SUCCEEDED(SHCreateItemFromParsingName(probe.c_str(), nullptr, IID_PPV_ARGS(&startItem)))) {
        dlg->SetFolder(startItem);
        startItem->Release();
    }

    std::wstring chosen;
    if (SUCCEEDED(dlg->Show(owner))) {
        IShellItem* resultItem = nullptr;
        if (SUCCEEDED(dlg->GetResult(&resultItem)) && resultItem) {
            PWSTR rawPath = nullptr;
            if (SUCCEEDED(resultItem->GetDisplayName(SIGDN_FILESYSPATH, &rawPath)) && rawPath) {
                chosen = TrimQuotesAndTrailingSlash(rawPath);
                CoTaskMemFree(rawPath);
            }
            resultItem->Release();
        }
    }
    dlg->Release();
    return chosen;
}

void StartInstallation(InstallerAppState& st) {
    if (st.page == SetupPage::Installing) {
        return;
    }
    if (st.worker.joinable()) {
        st.worker.join();
    }

    {
        std::lock_guard<std::mutex> lock(st.errorMutex);
        st.errorMessage.clear();
    }
    st.page = SetupPage::Installing;
    st.hoverTarget = HitTarget::None;
    st.pressedTarget = HitTarget::None;
    st.stepPhase.store(0);
    st.targetProgress.store(0.06);
    st.childExitCode.store(0);
    st.displayedProgress = 0.04;
    st.shimmerPhase = 0.0;
    st.launchPending = false;

    SetTimer(st.hwnd, kAnimTimerId, 16, nullptr);
    InvalidateRect(st.hwnd, nullptr, FALSE);

    HINSTANCE hInst = st.hInst;
    HWND hwnd = st.hwnd;
    std::wstring targetDir = TrimQuotesAndTrailingSlash(st.installDir);
    bool withTasks = st.createShortcutsAndAssoc;

    st.worker = std::thread([&st, hInst, hwnd, targetDir, withTasks]() {
        TempFileGuard payloadGuard{BuildTempPayloadPath()};
        std::wstring err;

        bool extracted = ExtractEmbeddedPayload(
            hInst,
            payloadGuard.path,
            [&st](double frac) {
                st.stepPhase.store(0);
                st.targetProgress.store(0.06 + frac * 0.22);
            },
            err);

        DWORD code = 1;
        if (extracted) {
            st.stepPhase.store(1);
            st.targetProgress.store(0.38);

            std::wstring tasks = withTasks
                                     ? L"desktopicon,associatefiles"
                                     : L"!desktopicon,!associatefiles";
            std::wstring args =
                L"/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /CLOSEAPPLICATIONS /DIR=\"" +
                targetDir + L"\" /TASKS=\"" + tasks + L"\"";
            code = ExecuteProcessAndWait(payloadGuard.path, args, true, err);
        }

        if (code != 0) {
            std::lock_guard<std::mutex> lock(st.errorMutex);
            st.errorMessage = err.empty() ? L"Unknown installer failure." : err;
        } else {
            st.stepPhase.store(3);
            st.targetProgress.store(1.0);
        }
        st.childExitCode.store(code);
        PostMessageW(hwnd, kMsgInstallDone, 0, 0);
    });
}

void ApplyDwmStyle(HWND hwnd, InstallerAppState& st) {
    HRESULT hr = DwmSetWindowAttribute(
        hwnd,
        kDwmWindowCornerPreference,
        &kDwmRoundCorner,
        sizeof(kDwmRoundCorner));
    st.useWin10FallbackRegion = FAILED(hr);

    COLORREF borderColor = RGB(0x2C, 0x2F, 0x3A);
    DwmSetWindowAttribute(hwnd, kDwmBorderColor, &borderColor, sizeof(borderColor));

    if (st.useWin10FallbackRegion) {
        RECT rc = {};
        GetClientRect(hwnd, &rc);
        int r = ScaleDip(12, st.dpi);
        HRGN rgn = CreateRoundRectRgn(0, 0, rc.right + 1, rc.bottom + 1, r * 2, r * 2);
        SetWindowRgn(hwnd, rgn, TRUE);
    }
}

Gdiplus::Font MakeFont(const Gdiplus::FontFamily& family, float dipSize, UINT dpi, int style) {
    float px = ScaleDipF(dipSize, dpi);
    return Gdiplus::Font(&family, px, style, Gdiplus::UnitPixel);
}

void DrawCloseIcon(Gdiplus::Graphics& g, const Gdiplus::RectF& btn, UINT dpi, bool hovered, bool pressed, bool enabled) {
    if (!enabled) {
        Gdiplus::SolidBrush dimBrush(Gdiplus::Color(40, 255, 255, 255));
        g.FillEllipse(&dimBrush, btn);
        Gdiplus::Pen dimPen(Gdiplus::Color(70, 180, 188, 204), ScaleDipF(1.4f, dpi));
        float pad = ScaleDipF(10.0f, dpi);
        g.DrawLine(&dimPen, btn.X + pad, btn.Y + pad, btn.GetRight() - pad, btn.GetBottom() - pad);
        g.DrawLine(&dimPen, btn.GetRight() - pad, btn.Y + pad, btn.X + pad, btn.GetBottom() - pad);
        return;
    }

    Gdiplus::Color bgColor = pressed
                                 ? Gdiplus::Color(235, 214, 62, 68)
                                 : (hovered ? Gdiplus::Color(255, 42, 47, 60) : Gdiplus::Color(255, 22, 25, 34));
    Gdiplus::SolidBrush bgBrush(bgColor);
    g.FillEllipse(&bgBrush, btn);

    Gdiplus::Pen ringPen(
        hovered ? Gdiplus::Color(255, 72, 80, 102) : Gdiplus::Color(255, 44, 47, 58),
        ScaleDipF(1.0f, dpi));
    g.DrawEllipse(&ringPen, btn);

    Gdiplus::Color xColor = (hovered || pressed) ? Gdiplus::Color(255, 255, 255, 255) : Gdiplus::Color(255, 188, 196, 212);
    Gdiplus::Pen xPen(xColor, ScaleDipF(1.5f, dpi));
    xPen.SetStartCap(Gdiplus::LineCapRound);
    xPen.SetEndCap(Gdiplus::LineCapRound);

    float pad = ScaleDipF(10.5f, dpi);
    g.DrawLine(&xPen, btn.X + pad, btn.Y + pad, btn.GetRight() - pad, btn.GetBottom() - pad);
    g.DrawLine(&xPen, btn.GetRight() - pad, btn.Y + pad, btn.X + pad, btn.GetBottom() - pad);
}

void RenderSetupWindow(HDC targetDc, const RECT& clientRect, const InstallerAppState& st) {
    int width = clientRect.right - clientRect.left;
    int height = clientRect.bottom - clientRect.top;
    if (width <= 0 || height <= 0) {
        return;
    }

    HDC memDc = CreateCompatibleDC(targetDc);
    HBITMAP memBmp = CreateCompatibleBitmap(targetDc, width, height);
    HGDIOBJ oldBmp = SelectObject(memDc, memBmp);

    {
        Gdiplus::Graphics g(memDc);
        g.SetSmoothingMode(Gdiplus::SmoothingModeHighQuality);
        g.SetInterpolationMode(Gdiplus::InterpolationModeHighQualityBicubic);
        g.SetPixelOffsetMode(Gdiplus::PixelOffsetModeHighQuality);
        g.SetTextRenderingHint(Gdiplus::TextRenderingHintClearTypeGridFit);

        UINT dpi = st.dpi;
        auto f = [dpi](float dip) { return ScaleDipF(dip, dpi); };

        // Base matte Mochi Obsidian canvas (#0B0C10)
        Gdiplus::SolidBrush bgBrush(Gdiplus::Color(255, 11, 12, 16));
        g.FillRectangle(&bgBrush, 0, 0, width, height);

        // Subtle Liquid Glass radial glow behind header & hero
        {
            Gdiplus::GraphicsPath glowPath;
            glowPath.AddEllipse(f(-40.0f), f(-90.0f), f(360.0f), f(300.0f));
            Gdiplus::PathGradientBrush pgb(&glowPath);
            pgb.SetCenterPoint(Gdiplus::PointF(f(120.0f), f(70.0f)));
            pgb.SetCenterColor(Gdiplus::Color(44, 255, 213, 79));
            Gdiplus::Color surround[] = {Gdiplus::Color(0, 11, 12, 16)};
            int count = 1;
            pgb.SetSurroundColors(surround, &count);
            g.FillPath(&pgb, &glowPath);
        }
        {
            Gdiplus::GraphicsPath coolGlow;
            coolGlow.AddEllipse(f(220.0f), f(-120.0f), f(400.0f), f(280.0f));
            Gdiplus::PathGradientBrush pgb(&coolGlow);
            pgb.SetCenterPoint(Gdiplus::PointF(f(420.0f), f(20.0f)));
            pgb.SetCenterColor(Gdiplus::Color(36, 130, 155, 220));
            Gdiplus::Color surround[] = {Gdiplus::Color(0, 11, 12, 16)};
            int count = 1;
            pgb.SetSurroundColors(surround, &count);
            g.FillPath(&pgb, &coolGlow);
        }

        // Crisp 1px card border (#2C2F3A)
        {
            Gdiplus::RectF cardRect(0.5f, 0.5f, static_cast<float>(width) - 1.5f, static_cast<float>(height) - 1.5f);
            Gdiplus::Pen borderPen(Gdiplus::Color(255, 44, 47, 58), f(1.0f));
            float corner = st.useWin10FallbackRegion ? f(11.5f) : f(8.0f);
            DrawRoundedRect(g, cardRect, corner, borderPen);
        }

        Gdiplus::FontFamily uiFamily(L"Segoe UI");
        const Gdiplus::FontFamily& fontFam =
            (uiFamily.GetLastStatus() == Gdiplus::Ok) ? uiFamily : *Gdiplus::FontFamily::GenericSansSerif();

        LayoutMetrics m = ComputeLayout(dpi);

        // Top micro label + Close X button
        {
            Gdiplus::Font microFont = MakeFont(fontFam, 9.5f, dpi, Gdiplus::FontStyleBold);
            Gdiplus::SolidBrush microBrush(Gdiplus::Color(255, 112, 120, 138));
            g.DrawString(L"KRYPTON SETUP", -1, &microFont, Gdiplus::PointF(f(34.0f), f(20.0f)), &microBrush);

            DrawCloseIcon(
                g,
                m.closeBtn,
                dpi,
                st.hoverTarget == HitTarget::CloseBtn,
                st.pressedTarget == HitTarget::CloseBtn,
                st.page != SetupPage::Installing);
        }

        // Hero section: embedded logo + Title + Subtitle + Version badge
        {
            Gdiplus::RectF logoRect(f(34.0f), f(54.0f), f(86.0f), f(86.0f));
            if (st.logoBitmap) {
                g.DrawImage(st.logoBitmap.get(), logoRect);
            } else {
                Gdiplus::SolidBrush fallbackBrush(Gdiplus::Color(255, 24, 28, 38));
                FillRoundedRect(g, logoRect, f(20.0f), fallbackBrush);
            }

            Gdiplus::Font titleFont = MakeFont(fontFam, 26.0f, dpi, Gdiplus::FontStyleBold);
            Gdiplus::SolidBrush titleBrush(Gdiplus::Color(255, 245, 247, 250));
            g.DrawString(L"Krypton Player", -1, &titleFont, Gdiplus::PointF(f(138.0f), f(56.0f)), &titleBrush);

            Gdiplus::Font subFont = MakeFont(fontFam, 12.5f, dpi, Gdiplus::FontStyleRegular);
            Gdiplus::SolidBrush subBrush(Gdiplus::Color(255, 152, 160, 178));
            g.DrawString(
                L"Liquid Glass Media & Telegram Cloud Player",
                -1,
                &subFont,
                Gdiplus::PointF(f(139.0f), f(92.0f)),
                &subBrush);

            // Version badge pill
            std::wstring badgeText = L"v" + st.appVersion + L"  \x2022  Windows x64";
            Gdiplus::Font badgeFont = MakeFont(fontFam, 10.5f, dpi, Gdiplus::FontStyleBold);
            Gdiplus::RectF measured;
            g.MeasureString(badgeText.c_str(), -1, &badgeFont, Gdiplus::PointF(0, 0), &measured);

            float pillW = measured.Width + f(30.0f);
            float pillH = f(24.0f);
            Gdiplus::RectF badgeRect(f(139.0f), f(120.0f), pillW, pillH);
            Gdiplus::SolidBrush pillFill(Gdiplus::Color(255, 21, 24, 34));
            Gdiplus::Pen pillBorder(Gdiplus::Color(255, 44, 47, 58), f(1.0f));
            FillRoundedRect(g, badgeRect, pillH * 0.5f, pillFill);
            DrawRoundedRect(g, badgeRect, pillH * 0.5f, pillBorder);

            // Accent dot inside version badge
            Gdiplus::SolidBrush dotBrush(Gdiplus::Color(255, 255, 213, 79));
            g.FillEllipse(&dotBrush, badgeRect.X + f(10.0f), badgeRect.Y + f(9.0f), f(6.0f), f(6.0f));

            Gdiplus::SolidBrush badgeTextBrush(Gdiplus::Color(255, 206, 214, 228));
            g.DrawString(
                badgeText.c_str(),
                -1,
                &badgeFont,
                Gdiplus::PointF(badgeRect.X + f(21.0f), badgeRect.Y + f(4.5f)),
                &badgeTextBrush);
        }

        // Subtle divider line
        {
            Gdiplus::Pen divPen(Gdiplus::Color(255, 30, 34, 46), f(1.0f));
            g.DrawLine(&divPen, f(34.0f), f(164.0f), f(526.0f), f(164.0f));
        }

        if (st.page == SetupPage::Ready) {
            // Install location header
            Gdiplus::Font labelFont = MakeFont(fontFam, 11.0f, dpi, Gdiplus::FontStyleRegular);
            Gdiplus::SolidBrush labelBrush(Gdiplus::Color(255, 130, 138, 156));
            g.DrawString(L"Install folder", -1, &labelFont, Gdiplus::PointF(f(34.0f), f(174.0f)), &labelBrush);

            // Install folder pill
            Gdiplus::SolidBrush boxFill(Gdiplus::Color(255, 18, 20, 28));
            Gdiplus::Pen boxBorder(
                st.hoverTarget == HitTarget::ChangeFolderBtn
                    ? Gdiplus::Color(255, 68, 76, 98)
                    : Gdiplus::Color(255, 39, 43, 56),
                f(1.0f));
            FillRoundedRect(g, m.folderPill, f(10.0f), boxFill);
            DrawRoundedRect(g, m.folderPill, f(10.0f), boxBorder);

            // Folder path text with path ellipsis
            Gdiplus::Font pathFont = MakeFont(fontFam, 11.5f, dpi, Gdiplus::FontStyleRegular);
            Gdiplus::SolidBrush pathBrush(Gdiplus::Color(255, 224, 229, 240));
            Gdiplus::StringFormat pathFmt;
            pathFmt.SetTrimming(Gdiplus::StringTrimmingEllipsisPath);
            pathFmt.SetFormatFlags(Gdiplus::StringFormatFlagsNoWrap);
            pathFmt.SetLineAlignment(Gdiplus::StringAlignmentCenter);
            Gdiplus::RectF pathTextRect(
                m.folderPill.X + f(14.0f),
                m.folderPill.Y,
                m.folderPill.Width - f(128.0f),
                m.folderPill.Height);
            g.DrawString(st.installDir.c_str(), -1, &pathFont, pathTextRect, &pathFmt, &pathBrush);

            // Change Folder link pill
            if (st.hoverTarget == HitTarget::ChangeFolderBtn || st.pressedTarget == HitTarget::ChangeFolderBtn) {
                Gdiplus::SolidBrush chgBg(
                    st.pressedTarget == HitTarget::ChangeFolderBtn
                        ? Gdiplus::Color(255, 38, 42, 56)
                        : Gdiplus::Color(255, 29, 32, 44));
                FillRoundedRect(g, m.changeFolderBtn, f(7.0f), chgBg);
            }
            Gdiplus::Font linkFont = MakeFont(fontFam, 11.5f, dpi, Gdiplus::FontStyleBold);
            Gdiplus::SolidBrush linkBrush(
                st.hoverTarget == HitTarget::ChangeFolderBtn
                    ? Gdiplus::Color(255, 255, 226, 122)
                    : Gdiplus::Color(255, 255, 213, 79));
            Gdiplus::StringFormat centerFmt;
            centerFmt.SetAlignment(Gdiplus::StringAlignmentCenter);
            centerFmt.SetLineAlignment(Gdiplus::StringAlignmentCenter);
            g.DrawString(L"Change Folder", -1, &linkFont, m.changeFolderBtn, &centerFmt, &linkBrush);

            // Toggle row: Desktop shortcut & media associations
            if (st.hoverTarget == HitTarget::ToggleRow || st.pressedTarget == HitTarget::ToggleRow) {
                Gdiplus::SolidBrush rowHover(Gdiplus::Color(255, 17, 19, 27));
                Gdiplus::Pen rowBorder(Gdiplus::Color(255, 34, 38, 50), f(1.0f));
                FillRoundedRect(g, m.toggleRow, f(10.0f), rowHover);
                DrawRoundedRect(g, m.toggleRow, f(10.0f), rowBorder);
            }

            // Custom liquid glass switch pill
            {
                bool on = st.createShortcutsAndAssoc;
                Gdiplus::SolidBrush trackBrush(
                    on ? Gdiplus::Color(255, 56, 48, 24) : Gdiplus::Color(255, 26, 29, 40));
                Gdiplus::Pen trackPen(
                    on ? Gdiplus::Color(255, 255, 213, 79) : Gdiplus::Color(255, 56, 62, 80),
                    f(1.2f));
                FillRoundedRect(g, m.toggleSwitch, m.toggleSwitch.Height * 0.5f, trackBrush);
                DrawRoundedRect(g, m.toggleSwitch, m.toggleSwitch.Height * 0.5f, trackPen);

                float knobSize = f(12.0f);
                float knobY = m.toggleSwitch.Y + (m.toggleSwitch.Height - knobSize) * 0.5f;
                float knobX = on
                                  ? (m.toggleSwitch.GetRight() - knobSize - f(3.5f))
                                  : (m.toggleSwitch.X + f(3.5f));
                Gdiplus::SolidBrush knobBrush(
                    on ? Gdiplus::Color(255, 255, 213, 79) : Gdiplus::Color(255, 128, 136, 156));
                g.FillEllipse(&knobBrush, knobX, knobY, knobSize, knobSize);
            }

            Gdiplus::Font toggleFont = MakeFont(fontFam, 12.0f, dpi, Gdiplus::FontStyleRegular);
            Gdiplus::SolidBrush toggleBrush(Gdiplus::Color(255, 214, 220, 232));
            Gdiplus::StringFormat leftCenterFmt;
            leftCenterFmt.SetLineAlignment(Gdiplus::StringAlignmentCenter);
            Gdiplus::RectF toggleTextRect(
                m.toggleSwitch.GetRight() + f(12.0f),
                m.toggleRow.Y,
                m.toggleRow.Width - f(60.0f),
                m.toggleRow.Height);
            g.DrawString(
                L"Desktop shortcut & media associations",
                -1,
                &toggleFont,
                toggleTextRect,
                &leftCenterFmt,
                &toggleBrush);

            // Bottom hint + primary matte white pill button "Install & Launch"
            Gdiplus::Font hintFont = MakeFont(fontFam, 10.8f, dpi, Gdiplus::FontStyleRegular);
            Gdiplus::SolidBrush hintBrush(Gdiplus::Color(255, 110, 118, 138));
            Gdiplus::RectF hintRect(f(34.0f), f(304.0f), f(306.0f), f(38.0f));
            g.DrawString(
                L"Per-user install (no UAC) \x2022 MP4, MKV, WEBM, SRT",
                -1,
                &hintFont,
                hintRect,
                &leftCenterFmt,
                &hintBrush);

            // Outer hover glow for primary CTA
            if (st.hoverTarget == HitTarget::InstallBtn) {
                Gdiplus::RectF glowBtn = m.installBtn;
                glowBtn.Inflate(f(3.0f), f(3.0f));
                Gdiplus::SolidBrush halo(Gdiplus::Color(36, 255, 220, 120));
                FillRoundedRect(g, glowBtn, glowBtn.Height * 0.5f, halo);
            }

            Gdiplus::Color btnBg = (st.pressedTarget == HitTarget::InstallBtn)
                                       ? Gdiplus::Color(255, 222, 226, 234)
                                       : (st.hoverTarget == HitTarget::InstallBtn
                                              ? Gdiplus::Color(255, 255, 253, 245)
                                              : Gdiplus::Color(255, 255, 255, 255));
            Gdiplus::SolidBrush btnBrush(btnBg);
            FillRoundedRect(g, m.installBtn, m.installBtn.Height * 0.5f, btnBrush);

            Gdiplus::Font ctaFont = MakeFont(fontFam, 13.0f, dpi, Gdiplus::FontStyleBold);
            Gdiplus::SolidBrush ctaText(Gdiplus::Color(255, 13, 13, 16));
            g.DrawString(L"Install & Launch", -1, &ctaFont, m.installBtn, &centerFmt, &ctaText);

        } else if (st.page == SetupPage::Installing) {
            Gdiplus::Font headingFont = MakeFont(fontFam, 15.5f, dpi, Gdiplus::FontStyleBold);
            Gdiplus::SolidBrush headingBrush(Gdiplus::Color(255, 242, 244, 248));
            g.DrawString(L"Installing Krypton Player", -1, &headingFont, Gdiplus::PointF(f(34.0f), f(184.0f)), &headingBrush);

            int pct = std::clamp(static_cast<int>(std::lround(st.displayedProgress * 100.0)), 0, 100);
            int phase = st.stepPhase.load();
            const wchar_t* caption = L"Extracting runtime & playback engine...";
            if (phase >= 3 || st.displayedProgress >= 0.92) {
                caption = L"Launching Krypton Player...";
            } else if (st.displayedProgress >= 0.60) {
                caption = L"Registering Windows media associations...";
            } else if (phase >= 1 || st.displayedProgress >= 0.25) {
                caption = L"Configuring libmpv & Telegram MTProto...";
            }

            Gdiplus::Font capFont = MakeFont(fontFam, 12.0f, dpi, Gdiplus::FontStyleRegular);
            Gdiplus::SolidBrush capBrush(Gdiplus::Color(255, 174, 182, 200));
            g.DrawString(caption, -1, &capFont, Gdiplus::PointF(f(34.0f), f(213.0f)), &capBrush);

            std::wstring pctStr = std::to_wstring(pct) + L"%";
            Gdiplus::Font pctFont = MakeFont(fontFam, 12.0f, dpi, Gdiplus::FontStyleBold);
            Gdiplus::SolidBrush pctBrush(Gdiplus::Color(255, 255, 213, 79));
            Gdiplus::StringFormat rightFmt;
            rightFmt.SetAlignment(Gdiplus::StringAlignmentFar);
            g.DrawString(
                pctStr.c_str(),
                -1,
                &pctFont,
                Gdiplus::RectF(f(430.0f), f(213.0f), f(96.0f), f(22.0f)),
                &rightFmt,
                &pctBrush);

            // Progress bar track
            Gdiplus::SolidBrush trackFill(Gdiplus::Color(255, 22, 25, 35));
            Gdiplus::Pen trackBorder(Gdiplus::Color(255, 42, 46, 59), f(1.0f));
            FillRoundedRect(g, m.progressTrack, m.progressTrack.Height * 0.5f, trackFill);
            DrawRoundedRect(g, m.progressTrack, m.progressTrack.Height * 0.5f, trackBorder);

            // Animated gradient fill (#FFFFFF -> #FFD54F)
            float fillW = std::max(f(12.0f), m.progressTrack.Width * static_cast<float>(std::clamp(st.displayedProgress, 0.02, 1.0)));
            if (fillW >= 2.0f) {
                Gdiplus::RectF fillRect(m.progressTrack.X, m.progressTrack.Y, fillW, m.progressTrack.Height);
                Gdiplus::GraphicsPath clipPath;
                AddRoundedRectPath(clipPath, fillRect, m.progressTrack.Height * 0.5f);

                Gdiplus::LinearGradientBrush gradBrush(
                    Gdiplus::PointF(fillRect.X, fillRect.Y),
                    Gdiplus::PointF(fillRect.GetRight(), fillRect.Y),
                    Gdiplus::Color(255, 255, 255, 255),
                    Gdiplus::Color(255, 255, 213, 79));
                g.FillPath(&gradBrush, &clipPath);

                // Moving specular sheen inside progress pill
                Gdiplus::GraphicsState saved = g.Save();
                g.SetClip(&clipPath);
                float sheenW = f(64.0f);
                float sheenX = m.progressTrack.X - sheenW +
                               static_cast<float>(std::fmod(st.shimmerPhase, 1.0)) * (m.progressTrack.Width + sheenW * 2.0f);
                Gdiplus::RectF sheenRect(sheenX, fillRect.Y, sheenW, fillRect.Height);
                Gdiplus::LinearGradientBrush sheenBrush(
                    Gdiplus::PointF(sheenRect.X, sheenRect.Y),
                    Gdiplus::PointF(sheenRect.GetRight(), sheenRect.Y),
                    Gdiplus::Color(0, 255, 255, 255),
                    Gdiplus::Color(90, 255, 255, 255));
                sheenBrush.SetGammaCorrection(TRUE);
                g.FillRectangle(&sheenBrush, sheenRect);
                g.Restore(saved);
            }

            // Target directory & quiet notice
            Gdiplus::Font subInfoFont = MakeFont(fontFam, 11.0f, dpi, Gdiplus::FontStyleRegular);
            Gdiplus::SolidBrush subInfoBrush(Gdiplus::Color(255, 118, 126, 148));
            Gdiplus::StringFormat ellipFmt;
            ellipFmt.SetTrimming(Gdiplus::StringTrimmingEllipsisPath);
            ellipFmt.SetFormatFlags(Gdiplus::StringFormatFlagsNoWrap);
            std::wstring destMsg = L"Destination: " + st.installDir;
            g.DrawString(
                destMsg.c_str(),
                -1,
                &subInfoFont,
                Gdiplus::RectF(f(34.0f), f(272.0f), f(492.0f), f(22.0f)),
                &ellipFmt,
                &subInfoBrush);

            Gdiplus::SolidBrush footBrush(Gdiplus::Color(255, 92, 100, 120));
            g.DrawString(
                L"Setting up per-user binaries, shortcuts, and codecs...",
                -1,
                &subInfoFont,
                Gdiplus::PointF(f(34.0f), f(316.0f)),
                &footBrush);

        } else {
            // Error view
            Gdiplus::Font errTitleFont = MakeFont(fontFam, 15.0f, dpi, Gdiplus::FontStyleBold);
            Gdiplus::SolidBrush errTitleBrush(Gdiplus::Color(255, 255, 115, 115));
            g.DrawString(
                L"Installation could not complete",
                -1,
                &errTitleFont,
                Gdiplus::PointF(f(34.0f), f(182.0f)),
                &errTitleBrush);

            Gdiplus::SolidBrush errBoxFill(Gdiplus::Color(255, 24, 17, 22));
            Gdiplus::Pen errBoxBorder(Gdiplus::Color(255, 88, 42, 48), f(1.0f));
            FillRoundedRect(g, m.errorBox, f(10.0f), errBoxFill);
            DrawRoundedRect(g, m.errorBox, f(10.0f), errBoxBorder);

            std::wstring msgCopy;
            {
                std::lock_guard<std::mutex> lock(st.errorMutex);
                msgCopy = st.errorMessage;
            }
            if (msgCopy.empty()) {
                msgCopy = L"An unexpected error occurred while installing Krypton Player.";
            }

            Gdiplus::Font errBodyFont = MakeFont(fontFam, 11.5f, dpi, Gdiplus::FontStyleRegular);
            Gdiplus::SolidBrush errBodyBrush(Gdiplus::Color(255, 236, 214, 218));
            Gdiplus::RectF errTextRect = m.errorBox;
            errTextRect.Inflate(-f(14.0f), -f(10.0f));
            g.DrawString(msgCopy.c_str(), -1, &errBodyFont, errTextRect, nullptr, &errBodyBrush);

            Gdiplus::StringFormat centerFmt;
            centerFmt.SetAlignment(Gdiplus::StringAlignmentCenter);
            centerFmt.SetLineAlignment(Gdiplus::StringAlignmentCenter);

            // Close secondary pill
            Gdiplus::SolidBrush closeFill(
                st.hoverTarget == HitTarget::ErrorCloseBtn
                    ? Gdiplus::Color(255, 36, 40, 52)
                    : Gdiplus::Color(255, 24, 27, 36));
            Gdiplus::Pen closeBorder(Gdiplus::Color(255, 52, 57, 72), f(1.0f));
            FillRoundedRect(g, m.errorCloseBtn, m.errorCloseBtn.Height * 0.5f, closeFill);
            DrawRoundedRect(g, m.errorCloseBtn, m.errorCloseBtn.Height * 0.5f, closeBorder);
            Gdiplus::Font secFont = MakeFont(fontFam, 12.5f, dpi, Gdiplus::FontStyleBold);
            Gdiplus::SolidBrush secBrush(Gdiplus::Color(255, 224, 228, 238));
            g.DrawString(L"Close", -1, &secFont, m.errorCloseBtn, &centerFmt, &secBrush);

            // Retry primary white pill
            Gdiplus::SolidBrush retryFill(
                st.hoverTarget == HitTarget::RetryBtn
                    ? Gdiplus::Color(255, 255, 253, 245)
                    : Gdiplus::Color(255, 255, 255, 255));
            FillRoundedRect(g, m.retryBtn, m.retryBtn.Height * 0.5f, retryFill);
            Gdiplus::SolidBrush retryText(Gdiplus::Color(255, 13, 13, 16));
            g.DrawString(L"Retry", -1, &secFont, m.retryBtn, &centerFmt, &retryText);
        }
    }

    BitBlt(targetDc, 0, 0, width, height, memDc, 0, 0, SRCCOPY);
    SelectObject(memDc, oldBmp);
    DeleteObject(memBmp);
    DeleteDC(memDc);
}

LRESULT CALLBACK SetupWndProc(HWND hwnd, UINT msg, WPARAM wParam, LPARAM lParam) {
    auto* st = reinterpret_cast<InstallerAppState*>(GetWindowLongPtrW(hwnd, GWLP_USERDATA));

    switch (msg) {
        case WM_NCCREATE: {
            auto* cs = reinterpret_cast<CREATESTRUCTW*>(lParam);
            auto* state = reinterpret_cast<InstallerAppState*>(cs->lpCreateParams);
            SetWindowLongPtrW(hwnd, GWLP_USERDATA, reinterpret_cast<LONG_PTR>(state));
            if (state) {
                state->hwnd = hwnd;
            }
            return TRUE;
        }

        case WM_CREATE: {
            if (st) {
                st->dpi = QueryWindowDpi(hwnd);
                ApplyDwmStyle(hwnd, *st);
            }
            return 0;
        }

        case WM_DPICHANGED: {
            if (st) {
                st->dpi = HIWORD(wParam);
                const auto* suggested = reinterpret_cast<const RECT*>(lParam);
                SetWindowPos(
                    hwnd,
                    nullptr,
                    suggested->left,
                    suggested->top,
                    suggested->right - suggested->left,
                    suggested->bottom - suggested->top,
                    SWP_NOZORDER | SWP_NOACTIVATE);
                if (st->useWin10FallbackRegion) {
                    ApplyDwmStyle(hwnd, *st);
                }
                InvalidateRect(hwnd, nullptr, FALSE);
            }
            return 0;
        }

        case WM_ERASEBKGND:
            return 1;

        case WM_NCHITTEST: {
            if (st) {
                POINT pt{GET_X_LPARAM(lParam), GET_Y_LPARAM(lParam)};
                ScreenToClient(hwnd, &pt);
                if (HitTestControls(*st, pt.x, pt.y) != HitTarget::None) {
                    return HTCLIENT;
                }
                if (pt.y >= 0 && pt.y <= ScaleDip(164, st->dpi)) {
                    return HTCAPTION;
                }
            }
            return HTCLIENT;
        }

        case WM_SETCURSOR: {
            if (st && LOWORD(lParam) == HTCLIENT) {
                POINT pt = {};
                GetCursorPos(&pt);
                ScreenToClient(hwnd, &pt);
                if (HitTestControls(*st, pt.x, pt.y) != HitTarget::None) {
                    SetCursor(LoadCursorW(nullptr, IDC_HAND));
                    return TRUE;
                }
            }
            break;
        }

        case WM_MOUSEMOVE: {
            if (st) {
                if (!st->trackingMouseLeave) {
                    TRACKMOUSEEVENT tme{sizeof(tme), TME_LEAVE, hwnd, 0};
                    TrackMouseEvent(&tme);
                    st->trackingMouseLeave = true;
                }
                HitTarget next = HitTestControls(*st, GET_X_LPARAM(lParam), GET_Y_LPARAM(lParam));
                if (next != st->hoverTarget) {
                    st->hoverTarget = next;
                    InvalidateRect(hwnd, nullptr, FALSE);
                }
            }
            return 0;
        }

        case WM_MOUSELEAVE: {
            if (st) {
                st->trackingMouseLeave = false;
                if (st->hoverTarget != HitTarget::None || st->pressedTarget != HitTarget::None) {
                    st->hoverTarget = HitTarget::None;
                    st->pressedTarget = HitTarget::None;
                    InvalidateRect(hwnd, nullptr, FALSE);
                }
            }
            return 0;
        }

        case WM_LBUTTONDOWN: {
            if (st) {
                HitTarget hit = HitTestControls(*st, GET_X_LPARAM(lParam), GET_Y_LPARAM(lParam));
                st->pressedTarget = hit;
                if (hit != HitTarget::None) {
                    SetCapture(hwnd);
                    InvalidateRect(hwnd, nullptr, FALSE);
                }
            }
            return 0;
        }

        case WM_LBUTTONUP: {
            if (st) {
                HitTarget wasPressed = st->pressedTarget;
                st->pressedTarget = HitTarget::None;
                if (GetCapture() == hwnd) {
                    ReleaseCapture();
                }
                HitTarget releasedOver = HitTestControls(*st, GET_X_LPARAM(lParam), GET_Y_LPARAM(lParam));
                InvalidateRect(hwnd, nullptr, FALSE);

                if (wasPressed != HitTarget::None && wasPressed == releasedOver) {
                    switch (releasedOver) {
                        case HitTarget::CloseBtn:
                        case HitTarget::ErrorCloseBtn:
                            if (st->page != SetupPage::Installing) {
                                PostMessageW(hwnd, WM_CLOSE, 0, 0);
                            }
                            break;
                        case HitTarget::ChangeFolderBtn: {
                            std::wstring picked = BrowseForInstallFolder(hwnd, st->installDir);
                            if (!picked.empty()) {
                                st->installDir = picked;
                                InvalidateRect(hwnd, nullptr, FALSE);
                            }
                            break;
                        }
                        case HitTarget::ToggleRow:
                            st->createShortcutsAndAssoc = !st->createShortcutsAndAssoc;
                            InvalidateRect(hwnd, nullptr, FALSE);
                            break;
                        case HitTarget::InstallBtn:
                        case HitTarget::RetryBtn:
                            StartInstallation(*st);
                            break;
                        default:
                            break;
                    }
                }
            }
            return 0;
        }

        case WM_KEYDOWN: {
            if (st) {
                if (wParam == VK_ESCAPE && st->page != SetupPage::Installing) {
                    PostMessageW(hwnd, WM_CLOSE, 0, 0);
                    return 0;
                }
                if (wParam == VK_RETURN && st->page == SetupPage::Ready) {
                    StartInstallation(*st);
                    return 0;
                }
            }
            break;
        }

        case WM_TIMER: {
            if (st && wParam == kAnimTimerId && st->page == SetupPage::Installing) {
                st->shimmerPhase += 0.022;
                double tgt = st->targetProgress.load();
                if (!st->launchPending && st->stepPhase.load() >= 1 && tgt < 0.88) {
                    // Gently ease bar forward while Inno Setup extracts & registers files
                    tgt = std::min(0.88, tgt + 0.0032);
                    st->targetProgress.store(tgt);
                }
                double diff = tgt - st->displayedProgress;
                if (diff > 0.001) {
                    st->displayedProgress += diff * (st->launchPending ? 0.25 : 0.14);
                } else {
                    st->displayedProgress = tgt;
                }

                if (st->launchPending) {
                    ULONGLONG elapsed = GetTickCount64() - st->launchTickStart;
                    if (st->displayedProgress >= 0.992 && elapsed >= 280) {
                        KillTimer(hwnd, kAnimTimerId);
                        st->launchPending = false;
                        LaunchInstalledApp(st->installDir);
                        PostMessageW(hwnd, WM_CLOSE, 0, 0);
                        return 0;
                    }
                }
                InvalidateRect(hwnd, nullptr, FALSE);
            }
            return 0;
        }

        case kMsgInstallDone: {
            if (st) {
                DWORD code = st->childExitCode.load();
                if (code == 0) {
                    st->stepPhase.store(3);
                    st->targetProgress.store(1.0);
                    st->launchPending = true;
                    st->launchTickStart = GetTickCount64();
                } else {
                    KillTimer(hwnd, kAnimTimerId);
                    st->page = SetupPage::Error;
                }
                InvalidateRect(hwnd, nullptr, FALSE);
            }
            return 0;
        }

        case WM_PAINT: {
            PAINTSTRUCT ps = {};
            HDC hdc = BeginPaint(hwnd, &ps);
            if (st && hdc) {
                RECT rc = {};
                GetClientRect(hwnd, &rc);
                RenderSetupWindow(hdc, rc, *st);
            }
            EndPaint(hwnd, &ps);
            return 0;
        }

        case WM_CLOSE:
            if (st && st->page == SetupPage::Installing && !st->launchPending) {
                // Ignore accidental close while child installer is actively writing files
                return 0;
            }
            DestroyWindow(hwnd);
            return 0;

        case WM_DESTROY:
            KillTimer(hwnd, kAnimTimerId);
            if (st && st->worker.joinable()) {
                st->worker.join();
            }
            PostQuitMessage(0);
            return 0;

        default:
            break;
    }

    return DefWindowProcW(hwnd, msg, wParam, lParam);
}

int RunGuiSetup(HINSTANCE hInst, const CliOptions& opts) {
    INITCOMMONCONTROLSEX icc = {sizeof(icc), ICC_STANDARD_CLASSES | ICC_WIN95_CLASSES};
    InitCommonControlsEx(&icc);

    Gdiplus::GdiplusStartupInput gdipInput;
    ULONG_PTR gdipToken = 0;
    if (Gdiplus::GdiplusStartup(&gdipToken, &gdipInput, nullptr) != Gdiplus::Ok) {
        MessageBoxW(nullptr, L"Failed to initialize GDI+ graphics.", L"Krypton Player Setup", MB_OK | MB_ICONERROR);
        return 1;
    }

    int exitCode = 0;
    {
        InstallerAppState state;
        state.hInst = hInst;
        state.appVersion = ToWideLiteral(KRYPTON_APP_VERSION);
        state.installDir = opts.installDir;
        state.createShortcutsAndAssoc = opts.createShortcutsAndAssoc;
        state.logoBitmap = LoadEmbeddedPngBitmap(hInst, IDR_LOGO_PNG);

        WNDCLASSEXW wc = {};
        wc.cbSize = sizeof(wc);
        wc.style = CS_HREDRAW | CS_VREDRAW | CS_DROPSHADOW;
        wc.lpfnWndProc = SetupWndProc;
        wc.hInstance = hInst;
        wc.hIcon = LoadIconW(hInst, MAKEINTRESOURCEW(IDI_APP_ICON));
        wc.hIconSm = wc.hIcon;
        wc.hCursor = LoadCursorW(nullptr, IDC_ARROW);
        wc.lpszClassName = kWindowClassName;

        if (!RegisterClassExW(&wc)) {
            exitCode = 1;
        } else {
            UINT sysDpi = QueryWindowDpi(nullptr);
            int winW = ScaleDip(kCardWidthDip, sysDpi);
            int winH = ScaleDip(kCardHeightDip, sysDpi);

            RECT workArea = {};
            SystemParametersInfoW(SPI_GETWORKAREA, 0, &workArea, 0);
            int x = workArea.left + ((workArea.right - workArea.left) - winW) / 2;
            int y = workArea.top + ((workArea.bottom - workArea.top) - winH) / 2;

            HWND hwnd = CreateWindowExW(
                WS_EX_APPWINDOW,
                kWindowClassName,
                L"Krypton Player Setup",
                WS_POPUP | WS_CLIPCHILDREN | WS_MINIMIZEBOX,
                x,
                y,
                winW,
                winH,
                nullptr,
                nullptr,
                hInst,
                &state);

            if (!hwnd) {
                exitCode = 1;
            } else {
                // Re-center in case target monitor DPI differs from system DPI
                UINT winDpi = QueryWindowDpi(hwnd);
                if (winDpi != sysDpi) {
                    winW = ScaleDip(kCardWidthDip, winDpi);
                    winH = ScaleDip(kCardHeightDip, winDpi);
                    x = workArea.left + ((workArea.right - workArea.left) - winW) / 2;
                    y = workArea.top + ((workArea.bottom - workArea.top) - winH) / 2;
                    SetWindowPos(hwnd, nullptr, x, y, winW, winH, SWP_NOZORDER | SWP_NOACTIVATE);
                    state.dpi = winDpi;
                    ApplyDwmStyle(hwnd, state);
                }

                ShowWindow(hwnd, SW_SHOWNORMAL);
                UpdateWindow(hwnd);

                MSG msg = {};
                while (GetMessageW(&msg, nullptr, 0, 0) > 0) {
                    TranslateMessage(&msg);
                    DispatchMessageW(&msg);
                }
                exitCode = static_cast<int>(msg.wParam);
            }
        }
        // Destroy GDI+ Bitmap before GdiplusShutdown runs
        state.logoBitmap.reset();
    }

    Gdiplus::GdiplusShutdown(gdipToken);
    return exitCode;
}

}  // namespace

int WINAPI wWinMain(HINSTANCE hInstance, HINSTANCE, PWSTR, int) {
    HRESULT comHr = CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED | COINIT_DISABLE_OLE1DDE);
    CliOptions opts = ParseCommandLineOptions();

    int result = 0;
    if (opts.uninstall) {
        result = RunUninstallMode(opts);
    } else if (opts.silent) {
        result = RunSilentInstallMode(hInstance, opts);
    } else {
        result = RunGuiSetup(hInstance, opts);
    }

    if (SUCCEEDED(comHr)) {
        CoUninitialize();
    }
    return result;
}
