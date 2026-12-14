#!/bin/sh
# Creates the "Headstart_1600x600" AVD (Android 10 / API 29, 1600x600 @ 240 dpi, landscape)
# without avdmanager. No navigation bar (hw.mainKeys=yes), like the head unit. Needs the system image installed via Android Studio's SDK Manager.
# Usage: tools/create_avd.sh [image-dir-relative-to-sdk]
set -e
SDK="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
IMG="${1:-}"
if [ -z "$IMG" ]; then
  for c in system-images/android-29/google_apis/x86_64 system-images/android-29/default/x86_64 \
           system-images/android-29/google_apis_playstore/x86_64; do
    [ -d "$SDK/$c" ] && IMG="$c" && break
  done
fi
[ -n "$IMG" ] && [ -d "$SDK/$IMG" ] || { echo "No API 29 x86_64 system image found in $SDK/system-images" >&2; exit 1; }
TAG=$(basename "$(dirname "$IMG")")
NAME=Headstart_1600x600
AVD="$HOME/.android/avd/$NAME.avd"
mkdir -p "$AVD"
cat > "$HOME/.android/avd/$NAME.ini" <<INI
avd.ini.encoding=UTF-8
path=$AVD
path.rel=avd/$NAME.avd
target=android-29
INI
cat > "$AVD/config.ini" <<CFG
AvdId=$NAME
avd.ini.displayname=Headstart 1600x600 (API 29)
abi.type=x86_64
hw.cpu.arch=x86_64
hw.cpu.ncore=4
hw.ramSize=3072
disk.dataPartition.size=6G
image.sysdir.1=$IMG/
tag.id=$TAG
hw.lcd.width=1600
hw.lcd.height=600
hw.lcd.density=240
hw.lcd.vsync=120
hw.initialOrientation=landscape
hw.keyboard=yes
hw.gpu.enabled=yes
hw.gpu.mode=host
hw.mainKeys=yes
showDeviceFrame=no
skin.dynamic=yes
skin.name=1600x600
fastboot.forceColdBoot=no
CFG
echo "Created $NAME using $IMG"
echo "Start: $SDK/emulator/emulator -avd $NAME"
