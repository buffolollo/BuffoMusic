#!/usr/bin/env sh
# Launch the Android Auto Desktop Head Unit at 720p.
# Requires adb on PATH and ANDROID_HOME (or ANDROID_SDK_ROOT) pointing at the SDK.
set -e

adb forward tcp:5277 tcp:5277

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${LOCALAPPDATA:-$HOME}/Android/Sdk}}"
DHU="$SDK/extras/google/auto/desktop-head-unit"
[ -x "$DHU" ] || DHU="$DHU.exe"
"$DHU" -c "$SDK/extras/google/auto/config/default_720p.ini"
