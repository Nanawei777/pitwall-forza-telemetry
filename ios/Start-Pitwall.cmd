@echo off
cd /d "%~dp0"
if exist "runtime\bin\java.exe" (
  "runtime\bin\java.exe" -cp classes Relay %*
) else (
  java --add-modules jdk.httpserver Relay.java %*
)
pause
