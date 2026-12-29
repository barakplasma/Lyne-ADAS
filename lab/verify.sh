#!/usr/bin/env bash
# Run with the phone unlocked and a fixed scene in view.
set -euo pipefail
pkg=com.lyne.adas.lab
adb install -r "${1:-lab/build/outputs/apk/debug/lab-debug.apk}"
adb shell pm grant "$pkg" android.permission.CAMERA
out=$(mktemp -d)
echo "Device logs in $out"
adb shell getprop ro.product.model
adb shell getprop ro.build.version.release
failed=0
models=(G5_320 G5_384 CPU_320 CPU_384)
if [[ ${WITH_INT8:-0} == 1 ]]; then models+=(INT8); fi
for model in "${models[@]}"; do
    adb shell am start -W -S -n "$pkg/.LabActivity" --es model "$model" >/dev/null
    pid=$(adb shell pidof "$pkg" | tr -d '\r') || { failed=1; continue; }
    log="$out/$model.log"
    for _ in {1..60}; do
        adb logcat -d --pid="$pid" >"$log"
        if grep -q 'LyneLab.*n=30$' "$log"; then break; fi
        if ! adb shell pidof "$pkg" >/dev/null; then break; fi
        sleep 1
    done
    grep LyneLab "$log" | tail -6 || true
    case "$model" in
        G5_*) backend=G5_TPU ;;
        CPU_*) backend=CPU ;;
        INT8) backend=XNNPACK_CPU ;;
    esac
    if ! grep -q "LyneLab.*model=$model $backend .*n=30$" "$log"; then
        echo "$model failed, fell back or timed out"
        failed=1
    fi
done
adb shell am force-stop "$pkg"
exit "$failed"
