#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p src/main/assets
cd src/main/assets
fetch() {
  if [[ ! -f "$1" ]] || ! echo "$2  $1" | sha256sum -c --status; then
    curl -fLsS --retry 3 "https://huggingface.co/${3:-litert-community/MediaPipe-ObjectDetector-RFDETR-Nano}/resolve/main/$1" -o "$1.part"
    echo "$2  $1.part" | sha256sum -c -
    mv "$1.part" "$1"
  fi
}
fetch rfdetr_nano_tpu_tensor_g5_320_q100.tflite 77567f473f86954b209acec5cb362298939d98db636265d64c862e676fadb018
fetch rfdetr_nano_tpu_tensor_g5_384_q100.tflite cd39d4c98d96157eb60acd5a91dcd2c7a96995305eb4050b41e33eae41f60905
fetch rfdetr_nano_gpu_320_q100_fp16.tflite 78d3056ff88cd641e116ad174dc75d60e683db3fb6ea405e18445db21f5de53f
fetch rfdetr_nano_gpu_384_q100_fp16.tflite ffe5ae3296c2e287ac6e9699ecd6857e5815980af33f4421c46b6e24d7cffccb
[[ ${WITH_INT8:-0} == 1 ]] || exit 0
fetch yolo26n_w8a8.tflite 8ebcc0d7c9fd21f13ac49426684a088afe38121bad1825ba7868ffb03b47b683 anan19990108/yolo26-int8-tflite
