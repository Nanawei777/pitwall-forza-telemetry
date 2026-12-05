@echo off
setlocal
title Pitwall for iPhone
"%~dp0runtime\bin\java.exe" -Dfile.encoding=UTF-8 --add-modules jdk.httpserver -jar "%~dp0pitwall-iphone.jar" %*
if errorlevel 1 pause
