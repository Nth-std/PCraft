@echo off
setlocal EnableExtensions
cd /d "%~dp0"

rem Bundled Horizon binaries (Rust edition works offline, no Java in game)
set "PCRAFT_HORIZON_BUNDLE=%~dp0horizon"

rem --- find javaw.exe ---
set "JAVAW="
for %%J in (javaw.exe) do if exist "%%~$PATH:J" set "JAVAW=%%~$PATH:J"
if not defined JAVAW call :findjava

if defined JAVAW (
  start "" "%JAVAW%" -Dfile.encoding=UTF-8 -cp "PrivacyCraft.jar;gson-2.11.0.jar" privacraft.Main
  exit /b 0
)

rem --- Java not found: message + hint ---
powershell -NoProfile -WindowStyle Hidden -Command "Add-Type -AssemblyName PresentationFramework; [System.Windows.MessageBox]::Show('Java 21+ not found. Install Adoptium Temurin 21 from adoptium.net and run again.', 'PCraft', 'OK', 'Error') | Out-Null"
exit /b 1

:findjava
for /d %%D in ("%ProgramFiles%\Eclipse Adoptium\*") do if exist "%%D\bin\javaw.exe" set "JAVAW=%%D\bin\javaw.exe"
if defined JAVAW exit /b 0
for /d %%D in ("%ProgramFiles%\Java\*") do if exist "%%D\bin\javaw.exe" set "JAVAW=%%D\bin\javaw.exe"
if defined JAVAW exit /b 0
for /d %%D in ("%ProgramFiles%\Zulu\*") do if exist "%%D\bin\javaw.exe" set "JAVAW=%%D\bin\javaw.exe"
if defined JAVAW exit /b 0
for /d %%D in ("%ProgramFiles%\BellSoft\*") do if exist "%%D\bin\javaw.exe" set "JAVAW=%%D\bin\javaw.exe"
if defined JAVAW exit /b 0
for /d %%D in ("%ProgramFiles%\Microsoft\*") do if exist "%%D\bin\javaw.exe" set "JAVAW=%%D\bin\javaw.exe"
if defined JAVAW exit /b 0
if defined LocalAppData for /d %%D in ("%LocalAppData%\Programs\Eclipse Adoptium\*") do if exist "%%D\bin\javaw.exe" set "JAVAW=%%D\bin\javaw.exe"
exit /b 0
