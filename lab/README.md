# Lyne Detector Lab

This arm64 camera experiment runs alongside Lyne as `com.lyne.adas.lab`.
It shares Detector, CameraFrame and DetectionResult source with the app.
It has no warning engine. Test stationary on Pixel 10 running Android 17.
Use portable modes on Pixel 7a.

## Build

Use JDK 17 and the same Android SDK as the app. From the repository root run

```sh
bash lab/models.sh
bash gradlew :lab:assembleDebug
bash lab/verify.sh
```

The workflow **Detector Lab APK** uploads the debug-signed APK as
`lyne-detector-lab`. To verify a downloaded APK, pass its path to
`bash lab/verify.sh`. Keep the device unlocked and point it at a fixed scene.
The script grants camera permission, restarts only the lab package for each
model and records per-process logcat in a temporary directory. It exits
nonzero on fallback, crash or timeout. Use the same signing key when
installing updates.

## Interpreting results

The two [Google G5 exports](https://huggingface.co/litert-community/MediaPipe-ObjectDetector-RFDETR-Nano)
each have one DISPATCH_OP and no portable CPU graph. The app requests NPU
through MediaPipe Tasks Vision and loads Google Tensor dispatch from the
extracted native library directory. A successful G5-only invocation is
evidence of dispatch. Check the saved LiteRT and vendor logs alongside
the model-specific 30-frame result. Selecting NPU alone proves nothing.
On a recoverable G5 failure, the lab loads the matching portable FP16 file
on CPU and marks the fallback. A native process abort requires relaunch.

Latency averages Detector.detect after three warm-ups, including image
preparation inside the detector and MediaPipe decoding. FPS measures
completed camera inferences over wall time, including camera pacing and
dropped-frame effects. Reselect after pausing to reset the window.

Optional [YOLO26n W8A8](https://huggingface.co/anan19990108/yolo26-int8-tflite)
is AGPL-3.0 and has reported accuracy degradation. Use only for timing.
Set `WITH_INT8=1` for both shell scripts and pass `-PwithInt8` to Gradle,
or select the workflow input. It requests four-thread XNNPACK and includes
input conversion and split output transfer, excluding decoding and NMS.
The XNNPACK setting does not establish full operator coverage.
