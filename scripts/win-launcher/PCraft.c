/* PCraft.exe — нативный Windows-лаунчер: находит Java 21+, запускает PrivacyCraft.jar.
   Без Java показывает подсказку и открывает adoptium.net. Сборка: scripts/make-win-package.sh */
#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <shellapi.h>
#include <shlwapi.h>

static BOOL javawExists(wchar_t *path, DWORD cch) {
    return SearchPathW(NULL, L"javaw.exe", NULL, cch, path, NULL) != 0;
}

/* Новейший JDK из реестра: HKLM\SOFTWARE\<key>\<subkey> → Path */
static BOOL javaFromRegistry(const wchar_t *key, wchar_t *out, DWORD cch) {
    HKEY hKey;
    if (RegOpenKeyExW(HKEY_LOCAL_MACHINE, key, 0, KEY_READ | KEY_WOW64_64KEY, &hKey) != ERROR_SUCCESS)
        return FALSE;
    wchar_t best[128] = L""; wchar_t bestPath[MAX_PATH] = L"";
    DWORD n = 0, maxLen = 0;
    if (RegQueryInfoKeyW(hKey, NULL, NULL, NULL, &n, &maxLen, NULL, NULL, NULL, NULL, NULL, NULL) == ERROR_SUCCESS && n > 0) {
        for (DWORD i = 0; i < n; i++) {
            wchar_t sub[128]; DWORD subLen = 128;
            if (RegEnumKeyExW(hKey, i, sub, &subLen, NULL, NULL, NULL, NULL) != ERROR_SUCCESS) continue;
            HKEY hSub;
            if (RegOpenKeyExW(hKey, sub, 0, KEY_READ, &hSub) != ERROR_SUCCESS) continue;
            wchar_t p[MAX_PATH]; DWORD sz = sizeof(p); DWORD type = 0;
            if (RegGetValueW(hSub, NULL, L"Path", RRF_RT_REG_SZ, &type, p, &sz) == ERROR_SUCCESS && sz > 1) {
                lstrcpyW(best, sub); lstrcpyW(bestPath, p);
            }
            RegCloseKey(hSub);
        }
    }
    RegCloseKey(hKey);
    if (!bestPath[0]) return FALSE;
    int len = lstrlenW(bestPath);
    if (len > 0 && bestPath[len - 1] != L'\\') lstrcatW(bestPath, L"\\");
    lstrcatW(bestPath, L"bin\\javaw.exe");
    if (lstrlenW(bestPath) >= (int)cch || !PathFileExistsW(bestPath)) return FALSE;
    lstrcpyW(out, bestPath);
    return TRUE;
}

/* Glob-поиск: <root>\<vendor>\jdk-*\bin\javaw.exe, берём последнюю версию */
static BOOL javaFromGlob(const wchar_t *root, const wchar_t *vendor, wchar_t *out, DWORD cch) {
    wchar_t pattern[MAX_PATH];
    lstrcpyW(pattern, root); lstrcatW(pattern, L"\\"); lstrcatW(pattern, vendor); lstrcatW(pattern, L"\\jdk-*");
    WIN32_FIND_DATAW fd; HANDLE h = FindFirstFileW(pattern, &fd);
    wchar_t best[MAX_PATH] = L"";
    if (h != INVALID_HANDLE_VALUE) {
        do {
            if (!(fd.dwFileAttributes & FILE_ATTRIBUTE_DIRECTORY)) continue;
            wchar_t cand[MAX_PATH];
            lstrcpyW(cand, root); lstrcatW(cand, L"\\"); lstrcatW(cand, vendor);
            lstrcatW(cand, L"\\"); lstrcatW(cand, fd.cFileName); lstrcatW(cand, L"\\bin\\javaw.exe");
            if (PathFileExistsW(cand)) lstrcpyW(best, cand); /* FindFirstFile идёт по алфавиту — берём последнюю */
        } while (FindNextFileW(h, &fd));
        FindClose(h);
    }
    if (!best[0]) return FALSE;
    if (lstrlenW(best) >= (int)cch) return FALSE;
    lstrcpyW(out, best);
    return TRUE;
}

int WINAPI wWinMain(HINSTANCE hInst, HINSTANCE prev, PWSTR cmdLine, int show) {
    (void)hInst; (void)prev; (void)cmdLine; (void)show;
    wchar_t exe[MAX_PATH], dir[MAX_PATH], hor[MAX_PATH], javaw[MAX_PATH * 2];
    GetModuleFileNameW(NULL, exe, MAX_PATH);
    wchar_t *slash = wcsrchr(exe, L'\\');
    if (slash) *slash = 0;
    lstrcpyW(dir, exe);
    SetCurrentDirectoryW(dir);
    lstrcpyW(hor, dir); lstrcatW(hor, L"\\horizon");
    SetEnvironmentVariableW(L"PCRAFT_HORIZON_BUNDLE", hor);

    BOOL found = javawExists(javaw, MAX_PATH * 2)
        || javaFromRegistry(L"SOFTWARE\\Eclipse Adoptium\\JDK", javaw, MAX_PATH * 2)
        || javaFromRegistry(L"SOFTWARE\\JavaSoft\\JDK", javaw, MAX_PATH * 2)
        || javaFromGlob(L"C:\\Program Files", L"Eclipse Adoptium", javaw, MAX_PATH * 2)
        || javaFromGlob(L"C:\\Program Files", L"Microsoft", javaw, MAX_PATH * 2)
        || javaFromGlob(L"C:\\Program Files", L"Zulu", javaw, MAX_PATH * 2)
        || javaFromGlob(L"C:\\Program Files", L"BellSoft", javaw, MAX_PATH * 2)
        || javaFromGlob(L"C:\\Program Files\\Java", L"*", javaw, MAX_PATH * 2);

    if (!found) {
        MessageBoxW(NULL,
            L"PCraft требует Java 21 или новее.\n\n"
            L"Установите Temurin 21 с сайта adoptium.net (кнопка «Latest LTS Release»),\n"
            L"затем запустите PCraft снова.",
            L"PCraft", MB_OK | MB_ICONERROR);
        ShellExecuteW(NULL, L"open", L"https://adoptium.net/temurin/releases/?version=21", NULL, NULL, SW_SHOWNORMAL);
        return 1;
    }

    wchar_t args[1100];
    lstrcpyW(args, L"\"");
    lstrcatW(args, javaw);
    lstrcatW(args, L"\" -Dfile.encoding=UTF-8 -cp \"PrivacyCraft.jar;gson-2.11.0.jar\" privacraft.Main");
    STARTUPINFOW si; PROCESS_INFORMATION pi;
    ZeroMemory(&si, sizeof(si)); si.cb = sizeof(si);
    ZeroMemory(&pi, sizeof(pi));
    if (!CreateProcessW(NULL, args, NULL, NULL, FALSE, CREATE_NO_WINDOW, NULL, dir, &si, &pi)) {
        MessageBoxW(NULL, L"Не удалось запустить Java (javaw.exe).\nПереустановите Java 21+ с adoptium.net.", L"PCraft", MB_OK | MB_ICONERROR);
        return 1;
    }
    CloseHandle(pi.hThread); CloseHandle(pi.hProcess);
    return 0;
}
