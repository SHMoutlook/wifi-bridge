@echo off
chcp 65001 >nul 2>nul
title WiFiBridge - Open Firewall Ports

net session >nul 2>nul
if errorlevel 1 (
  echo.
  echo   Administrator rights are required.
  echo   A UAC prompt will appear, please click "Yes".
  echo.
  powershell -NoProfile -ExecutionPolicy Bypass -Command "Start-Process -FilePath '%~f0' -Verb RunAs"
  exit /b
)

echo.
echo   Adding inbound rules for WiFiBridge (TCP 8787, UDP 8788) ...
echo.

netsh advfirewall firewall delete rule name="WiFiBridge TCP 8787" >nul 2>nul
netsh advfirewall firewall delete rule name="WiFiBridge UDP 8788" >nul 2>nul

netsh advfirewall firewall add rule name="WiFiBridge TCP 8787" dir=in action=allow protocol=TCP localport=8787
netsh advfirewall firewall add rule name="WiFiBridge UDP 8788" dir=in action=allow protocol=UDP localport=8788

echo.
echo   Done. Current rules:
netsh advfirewall firewall show rule name="WiFiBridge TCP 8787" | findstr /i "Rule Name LocalPort Action"
netsh advfirewall firewall show rule name="WiFiBridge UDP 8788" | findstr /i "Rule Name LocalPort Action"
echo.
echo   Press any key to close.
pause >nul