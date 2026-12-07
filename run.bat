@echo off
setlocal
adb forward tcp:5277 tcp:5277
if not defined ANDROID_HOME if defined ANDROID_SDK_ROOT set "ANDROID_HOME=%ANDROID_SDK_ROOT%"
if not defined ANDROID_HOME set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
"%ANDROID_HOME%\extras\google\auto\desktop-head-unit.exe" -c "%ANDROID_HOME%\extras\google\auto\config\default_720p.ini"
