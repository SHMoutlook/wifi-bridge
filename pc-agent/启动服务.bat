@echo off
setlocal enabledelayedexpansion
chcp 65001 >nul 2>nul
title WiFiBridge - PC Agent
cd /d "%~dp0"

echo.
echo   ============================================
echo     WiFiBridge  -  PC Agent  ( LAN file bridge )
echo   ============================================
echo.

if not exist "src\server.js" (
  echo   [ERROR] src\server.js not found.
  echo   Please run this file inside the pc-agent folder.
  echo.
  goto HOLD
)

set "NODE_EXE="
where node >nul 2>nul
if not errorlevel 1 set "NODE_EXE=node"

if not defined NODE_EXE if exist "%ProgramFiles%\nodejs\node.exe" set "NODE_EXE=%ProgramFiles%\nodejs\node.exe"
if not defined NODE_EXE if exist "%ProgramFiles(x86)%\nodejs\node.exe" set "NODE_EXE=%ProgramFiles(x86)%\nodejs\node.exe"
if not defined NODE_EXE if exist "%LOCALAPPDATA%\node-portable" (
  for /d %%d in ("%LOCALAPPDATA%\node-portable\node-*") do (
    if exist "%%d\node.exe" set "NODE_EXE=%%d\node.exe"
  )
)

if not defined NODE_EXE (
  echo   [ERROR] Node.js not found.
  echo.
  echo   Please install from https://nodejs.org  then run again.
  echo.
  goto HOLD
)

set "NODEVER=unknown"
for /f "usebackq delims=" %%v in (`"%NODE_EXE%" -v`) do set "NODEVER=%%v"
echo   Node.js  : !NODEVER!
echo   Node.exe : %NODE_EXE%
echo   Folder   : %CD%
echo   --------------------------------------------
echo.

"%NODE_EXE%" "src\server.js"
set "EXITCODE=%ERRORLEVEL%"

echo.
if "%EXITCODE%"=="0" (
  echo   [Service stopped normally]
) else (
  echo   [Service exited with code %EXITCODE%]
  echo   Read the messages above for the reason.
)
echo.

:HOLD
echo   This window will stay open. Press any key to close.
chcp 936 >nul 2>nul
pause >nul
endlocal
exit /b 0