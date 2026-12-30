#!/usr/bin/env bash
# Creates and starts the emulator of the walkthroughs and installs the app on it. Linux with KVM.
# Usage: walkthroughs/emulator.sh <apk>
set -euo pipefail
apk=$(realpath "$1")
cd "$(dirname "$0")"
# Not the usual 5554, which can be an emulator of somebody else.
serial=emulator-5580
image='system-images;android-33;google_apis;x86_64'
export ANDROID_AVD_HOME=${ANDROID_AVD_HOME:-$HOME/.android/avd}
PATH=$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH
phone() { timeout -k 5 120 adb -s "$serial" "$@"; }

mkdir -p "$ANDROID_AVD_HOME" out
if [[ $(adb devices) == *"$serial"* ]]; then echo "$serial is running already" >&2; exit 1; fi
(yes || true) | sdkmanager --install emulator platform-tools "$image" >/dev/null
echo no | avdmanager create avd --force -n walkthrough -d pixel_6 -k "$image"
# Without it the on-screen keyboard covers the buttons a scene taps.
sed -i '/^hw.keyboard=/d' "$ANDROID_AVD_HOME/walkthrough.avd/config.ini"
echo 'hw.keyboard=yes' >>"$ANDROID_AVD_HOME/walkthrough.avd/config.ini"

# The camera shows a virtual room. The picture hangs around the camera, so that it is seen in every direction.
scene=$ANDROID_HOME/emulator/resources
poster=0
cp scale.png "$scene/scale.png"
{
  for wall in '0 0 -1.2:0 0 0' '0 0 1.2:0 180 0' '1.2 0 0:0 -90 0' '-1.2 0 0:0 90 0'; do
    printf 'poster scale%s\nsize 1.2 1.2\nposition %s\nrotation %s\ndefault scale.png\n\n' "$((poster += 1))" "${wall%%:*}" "${wall##*:}"
  done
} >"$scene/Toren1BD.posters"
# The runner has no graphics card, so the processor draws.
nohup emulator -avd walkthrough -port "${serial#emulator-}" -no-window -no-audio -no-snapshot -no-boot-anim \
  -gpu swiftshader_indirect -camera-back virtualscene >out/emulator.log 2>&1 &
timeout 400 bash -c "until [ \"\$(adb -s $serial shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')\" = 1 ]; do sleep 2; done" ||
  { echo "the emulator did not start:" >&2; tail -20 out/emulator.log >&2; exit 1; }

# The app only accepts a photo server with https and a certificate the phone trusts. It starts in the past, because a
# scene sets the clock of the phone. Only "openssl ca" can do that.
: >out/ca.db
cat >out/ca.conf <<'EOF'
[ca]
default_ca = own
[own]
database = out/ca.db
new_certs_dir = out
rand_serial = yes
default_md = sha256
policy = names
x509_extensions = server
[names]
commonName = supplied
[server]
basicConstraints = CA:TRUE
subjectAltName = IP:10.0.2.2
EOF
openssl req -newkey rsa:2048 -nodes -subj '/CN=Walkthrough photo server' -keyout out/key.pem -out out/request.pem
openssl ca -batch -notext -selfsign -config out/ca.conf -keyfile out/key.pem -in out/request.pem \
  -startdate 20200101000000Z -enddate 20400101000000Z -out out/cert.pem
hash=$(openssl x509 -subject_hash_old -noout -in out/cert.pem)
# Right after the start the phone can refuse it.
for try in 1 2 3 4 5; do phone root && break; [ "$try" -lt 5 ]; sleep 3; done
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
phone shell "set -e
  echo '_ --disable-fre --no-first-run --no-default-browser-check' >/data/local/tmp/chrome-command-line
  chmod 644 /data/local/tmp/chrome-command-line
  am set-debug-app --persistent com.android.chrome"

# The scenes set the clock. The on-screen keyboard would cover what they tap.
phone shell settings put global auto_time 0
phone shell settings put secure show_ime_with_hard_keyboard 0
phone install "$apk"
