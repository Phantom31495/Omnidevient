#!/bin/bash
# Start the omni_emu emulated Android body (TCG software emulation — this VM has no /dev/kvm).
# Headless, 1536MB guest RAM cap, 2 cores, no GPU/audio. ADB on emulator-5554.
export ANDROID_HOME=~/android ANDROID_SDK_ROOT=~/android ANDROID_I_WANT_MY_TCG=yes
LOG=~/workspace/works/projects/omnidevient/hidden_files/emu-body/emulator.log
nohup ~/android/emulator/emulator -avd omni_emu -no-window -no-audio -no-boot-anim \
  -gpu off -accel off -memory 1536 -cores 2 -port 5554 \
  -no-snapshot-load > "$LOG" 2>&1 &
echo "emulator pid $!"
