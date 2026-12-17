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
if [[ -c /dev/kvm ]]; then
  ls -l /dev/kvm
  if [[ ! -w /dev/kvm ]]; then
    if ! command -v setfacl >/dev/null; then sudo apt-get install -y acl; fi
    getfacl -p /dev/kvm > /tmp/trycheck.acl
    sudo setfacl -m "u:$(id -un):rw" /dev/kvm
  fi
  accel=on
else
  export ANDROID_I_WANT_MY_TCG=yes
  accel=off
fi
cleanup() {
  tail -35 /tmp/emulator.log || true
  timeout 8 adb logcat -d -s TryCheck Viewer AndroidRuntime Filament filament libc | tail -100 || true
  timeout 8 adb logcat -d -b crash | tail -110 || true
  if [[ -n "${pid:-}" ]]; then kill "$pid" || true; fi
  if [[ -f /tmp/trycheck.acl ]]; then sudo setfacl --restore=/tmp/trycheck.acl; fi
}
trap cleanup EXIT
echo "Virtualization: $accel"
adb start-server
"${cmd[@]}" -avd trycheck -no-window -no-snapshot -no-audio -no-boot-anim -gpu swiftshader -accel "$accel" -memory 3072 -cores 2 >/tmp/emulator.log 2>&1 &
pid=$!
gradle -PtestEmulator :app:assembleDebugAndroidTest
for i in {1..90}; do
  kill -0 "$pid" || exit 1
  if [[ "$(timeout 3 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
  sleep 2
done
timeout 10 adb shell input keyevent 82
gradle -PtestEmulator :app:connectedDebugAndroidTest
