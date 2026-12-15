#!/usr/bin/env bash
set -euo pipefail
export PATH="$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
image='system-images;android-30;default;x86_64'
sdkmanager "emulator" "$image"
avdmanager create avd --force -n trycheck --device pixel_2 -k "$image" -p "$ANDROID_AVD_HOME/trycheck.avd" <<<no
test -f "$ANDROID_AVD_HOME/trycheck.avd/config.ini"
printf 'avd.ini.encoding=UTF-8\npath=%s/trycheck.avd\ntarget=android-30\n' "$ANDROID_AVD_HOME" > "$ANDROID_AVD_HOME/trycheck.ini"
emulator -list-avds
cmd=("$ANDROID_HOME/emulator/emulator")
accel=off
if [[ -w /dev/kvm ]]; then
  accel=on
elif [[ -c /dev/kvm && "$(stat -c %G /dev/kvm)" == kvm ]] && sudo -n -u "$(id -un)" -g kvm test -w /dev/kvm; then
  cmd=(sudo -n -u "$(id -un)" -g kvm env "ANDROID_HOME=$ANDROID_HOME" "ANDROID_AVD_HOME=$ANDROID_AVD_HOME" "HOME=$HOME" "$ANDROID_HOME/emulator/emulator")
  accel=on
fi
echo "Virtualization: $accel"
adb start-server
"${cmd[@]}" -avd trycheck -no-window -no-snapshot -no-audio -no-boot-anim -gpu swiftshader -accel "$accel" -memory 3072 -cores 2 >/tmp/emulator.log 2>&1 &
pid=$!
trap 'tail -35 /tmp/emulator.log; timeout 6 adb logcat -d -s TryCheck AndroidRuntime | tail -70 || true; kill "$pid" || true' EXIT
gradle :app:assembleDebugAndroidTest
for i in {1..90}; do
  kill -0 "$pid" || exit 1
  if [[ "$(timeout 3 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
  sleep 2
done
timeout 10 adb shell input keyevent 82
gradle :app:connectedDebugAndroidTest
