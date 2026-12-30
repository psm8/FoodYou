#!/usr/bin/env bash
# Creates and starts the emulator of the walkthroughs and installs the app on it. Linux with KVM.
# Usage: walkthroughs/emulator.sh <apk>
set -euo pipefail
n=0
cd "$(dirname "$0")"
apk=$(realpath "../$1")
serial=emulator-5554
image='system-images;android-33;google_apis;x86_64'
export ANDROID_AVD_HOME=${ANDROID_AVD_HOME:-$HOME/.android/avd}
PATH=$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH
phone() { timeout -k 5 120 adb -s "$serial" "$@"; }

mkdir -p "$ANDROID_AVD_HOME" out
(yes || true) | sdkmanager --install emulator platform-tools "$image" >/dev/null
echo no | avdmanager create avd --force -n walkthrough -d pixel_6 -k "$image"
# Without it the on-screen keyboard covers the buttons a scene taps.
sed -i '/^hw.keyboard=/d' "$ANDROID_AVD_HOME/walkthrough.avd/config.ini"
echo 'hw.keyboard=yes' >>"$ANDROID_AVD_HOME/walkthrough.avd/config.ini"

# The camera shows a virtual room. The picture hangs around the camera, so that it is seen in every direction.
scene=$ANDROID_HOME/emulator/resources
cp scale.png "$scene/scale.png"
{
  for wall in '0 0 -1.2:0 0 0' '0 0 1.2:0 180 0' '1.2 0 0:0 -90 0' '-1.2 0 0:0 90 0'; do
    printf 'poster scale%s\nsize 1.2 1.2\nposition %s\nrotation %s\ndefault scale.png\n\n' "$((n += 1))" "${wall%%:*}" "${wall##*:}"
  done
} >"$scene/Toren1BD.posters"
nohup emulator -avd walkthrough -port "${serial#emulator-}" -no-window -no-audio -no-snapshot -no-boot-anim \
  -gpu swiftshader_indirect -camera-back virtualscene >out/emulator.log 2>&1 &
timeout 400 bash -c "until [ \"\$(adb -s $serial shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')\" = 1 ]; do sleep 2; done"

# The app only accepts a photo server with https and a certificate the phone trusts.
openssl req -x509 -newkey rsa:2048 -nodes -days 7300 -subj '/CN=Walkthrough photo server' \
  -addext 'subjectAltName=IP:10.0.2.2' -keyout out/key.pem -out out/cert.pem 2>/dev/null
hash=$(openssl x509 -subject_hash_old -noout -in out/cert.pem)
phone root
phone wait-for-device
phone push out/cert.pem "/data/local/tmp/$hash.0"
phone shell "set -e
  certs=/system/etc/security/cacerts
  cp -r \$certs /data/local/tmp/cacerts
  mount -t tmpfs tmpfs \$certs
  cp /data/local/tmp/cacerts/* /data/local/tmp/$hash.0 \$certs/
  chmod 644 \$certs/*
  chcon u:object_r:system_file:s0 \$certs/*"

# Chrome opens the links of the app, without its welcome screen.
phone shell "echo '_ --disable-fre --no-first-run --no-default-browser-check' >/data/local/tmp/chrome-command-line
  chmod 644 /data/local/tmp/chrome-command-line
  am set-debug-app --persistent com.android.chrome"

phone shell settings put global auto_time 0
phone shell settings put secure show_ime_with_hard_keyboard 0
phone install "$apk"
