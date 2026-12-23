#!/bin/bash
# Boots an emulator with a virtual camera, runs the instrumented tests, and takes a screenshot.
set -euo pipefail

SDK="${ANDROID_HOME:?ANDROID_HOME is not set}"
IMAGE="system-images;android-34;google_apis;x86_64"
SDKMANAGER="$SDK/cmdline-tools/latest/bin/sdkmanager"
ADB="$SDK/platform-tools/adb"

yes | "$SDKMANAGER" --licenses > /dev/null || true
"$SDKMANAGER" --install emulator platform-tools "$IMAGE" > /dev/null
echo no | "$SDK/cmdline-tools/latest/bin/avdmanager" create avd --force -n filmsim -k "$IMAGE" -d pixel_6 > /dev/null

export ANDROID_AVD_HOME="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
[ -d "$ANDROID_AVD_HOME/filmsim.avd" ] || export ANDROID_AVD_HOME="$HOME/.config/.android/avd"
"$SDK/emulator/emulator" -avd filmsim -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader_indirect -camera-back virtualscene -memory 4096 > emulator-boot.log 2>&1 &

timeout 600 "$ADB" wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
"$ADB" shell settings put global window_animation_scale 0

"$ADB" install -r app/build/outputs/apk/debug/app-debug.apk
"$ADB" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
"$ADB" logcat -c
"$ADB" shell am instrument -w com.filmsim.app.test/androidx.test.runner.AndroidJUnitRunner | tee instrumentation.log
"$ADB" logcat -d -s AppTest:I AndroidRuntime:E FilmRenderer:E CameraController:E

"$ADB" shell pm grant com.filmsim.app android.permission.CAMERA
"$ADB" shell am start -n com.filmsim.app/.MainActivity
sleep 15
"$ADB" exec-out screencap -p > screen.png

grep -q "^OK (" instrumentation.log
