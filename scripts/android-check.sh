#!/usr/bin/env bash
set -euo pipefail
export PATH="$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
image='system-images;android-30;default;x86_64'
sdkmanager "emulator" "$image"
echo no | avdmanager create avd --force -n trycheck -k "$image"
accel=off
if [[ -w /dev/kvm ]]; then accel=on; fi
emulator -avd trycheck -no-window -no-snapshot -no-audio -no-boot-anim -gpu swiftshader_indirect -accel "$accel" -memory 3072 -cores 2 >/tmp/emulator.log 2>&1 &
pid=$!
trap 'tail -30 /tmp/emulator.log; adb logcat -d -s TryCheck AndroidRuntime | tail -70; kill "$pid" || true' EXIT
for i in {1..120}; do
  kill -0 "$pid" || exit 1
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
  sleep 3
done
adb shell input keyevent 82
gradle :app:connectedDebugAndroidTest
