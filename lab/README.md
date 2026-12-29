# Lyne Detector Lab

[Roadmap from detection to validated safety warnings](PRD.md)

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

## Rustrak diagnostics

Lab 1.1 enables Sentry Android with native error reporting for Rustrak
project 11. The public DSN in `src/main/res/values/strings.xml` allows
event submission. It grants no administrative access. Treat incoming
events as untrusted. This configuration applies only to the lab APK.

Tap **Rustrak on** to inspect the endpoint, send a connection test with
**Enable & test**, or **Turn off** reporting. The preference persists.
Check project 11 for “Lyne Detector Lab connection test” in environment
`detector-lab`. A queued test ID does not confirm server acceptance.
The server must accept SDK POST requests to `/api/11/envelope/` without
a browser challenge. Retain project key validation and rate limits.

Diagnostics include crash and ANR details, device and OS context, handled
detector errors, the requested and active model, backend and fallback state.
Default PII, screenshots and view hierarchy attachments are disabled.
The lab sends no camera images, detections or session replays. The server
can see the request IP. Native crash detail depends on server support.

The `detector.detect` transaction samples a real call at measured frame 30,
then at most once per 30 seconds per continuous run. Measurements include
`detect_ms`, cumulative `mean_detect_ms`, `camera_fps` and `frames`.
Switching models or falling back resets sampling. FPS includes camera pacing
and any background time, just like the on-screen counter.
