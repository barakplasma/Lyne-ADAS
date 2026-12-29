# Product requirements for Lyne Detector Lab

**Status** Experimental prerelease · [1.1.0](https://github.com/barakplasma/Lyne-ADAS/releases/tag/detector-lab-v1.1.0) · [Build and verification guide](README.md)

## Goal and decision

Determine whether RF-DETR Nano on the Pixel 10's Tensor G5 TPU can improve road-object detection over Lyne's YOLOv8n baseline while keeping the camera feed responsive during sustained use. Give a tester enough evidence to identify the active accelerator, reproduce failures and compare speed against detection quality.

Keep 320 as the initial choice. Recommend 384 only if it improves detection of relevant road users enough to justify the measured latency and thermal cost. If neither meets the agreed criteria, retain YOLOv8n. A successful lab run does not authorize a change to safety warnings.

## Scope and safety

- Support Pixel 10 running Android 17. Pixel 7a is a backup for portable CPU smoke tests only.
- Ship a standalone arm64 APK with package ID `com.lyne.adas.lab`. Install alongside Lyne and preserve the production YOLOv8n model, settings and warning behavior.
- Keep experimental detections inside the lab preview. Never forward them to collision, pedestrian or other warning logic. Always display “No safety warnings”.
- Exclude fine-tuning, training datasets, unrelated refactoring and production rollout. Use stationary tests or controlled replay. No interaction by a driver in motion.

## Tester experience and requirements

| Area | Required behavior | Verification |
| --- | --- | --- |
| Inference | Use Google's MediaPipe Tasks Vision Object Detector with the latest compatible LiteRT. Lab 1.1 pins Tasks Vision 1.5.0 and LiteRT 2.5.0. Adapt results to Lyne's Detector interface with normalized boxes. | Check box alignment in both orientations and after switching models. |
| Model selection | Offer the [official RF-DETR Nano exports](https://huggingface.co/litert-community/MediaPipe-ObjectDetector-RFDETR-Nano) in G5 and portable FP16 variants at 320 and 384. Verify model hashes during acquisition. | All four choices run offline after installation. Changing models resets measurements. |
| Hardware | Package Google Tensor dispatch, request `Delegate.NPU` and use the extracted native library directory. Report G5 only after a successful compiled-model invocation. | Capture model-specific logs for both sizes. Each compiled graph has one DISPATCH_OP. An NPU request alone is insufficient evidence. |
| Failure | On recoverable G5 failure, run the matching portable CPU model and display fallback. On unrecoverable failure, surface the error and preserve diagnostics. | A CPU fallback must fail the G5 verification check. A native abort may require relaunch. |
| Comparison | If TPU access fails, benchmark portable RF-DETR and optionally YOLO26n INT8 with XNNPACK. Keep INT8 opt-in and timing-only. | Record preprocessing and output handling differences. The INT8 path excludes decoding and NMS. |
| Performance | Show model, accelerator, mean detector latency in ms, completed FPS and sample count. Exclude three warm-up calls. | Distinguish detector call time from wall-clock throughput. Camera pacing, conversion and pauses can affect FPS. |
| Delivery | Build and test in GitHub Actions. Publish an installable APK as a lab prerelease for ObtainX. | Verify APK signature, application ID and model assets. Require a consistent signing key and increasing version code for future in-place updates. |

## Diagnostics and privacy

Use Sentry Android with Rustrak project 11, environment `detector-lab`. Report crashes, ANRs, handled errors and sampled `detector.detect` transactions. Include selected and active models, backend and fallback status. Sample at measured frame 30 and then at most once per 30 seconds per continuous run. Track `detect_ms`, `mean_detect_ms`, `camera_fps` and `frames`.

Lab 1.1 enables diagnostics by default. Provide a visible control to test or disable reporting and persist that choice. Exclude camera frames, detection payloads, screenshots, view hierarchies and session replay. Keep privileged credentials out of the APK and repository. Verify receipt at the server separately from local queueing. The 1.1 connection test and performance transactions were confirmed through ContextForge. The connection test is informational.

## Pixel 10 evidence so far

User-provided screenshots show successful G5 invocations at both sizes. These are cumulative readings from different scenes and runs. They do not establish accuracy or sustained thermal performance.

| G5 input | Orientation | Measured frames | Mean detector time | FPS |
| --- | --- | ---: | ---: | ---: |
| 320 | Landscape | 1,242 | 34.8 ms | 22.6 |
| 320 | Portrait | 471 | 32.5 ms | 21.6 |
| 320 | Portrait | 1,230 | 33.6 ms | 9.4 |
| 384 | Landscape | 36 | 63.2 ms | 13.3 |

The 384 sample is preliminary. Investigate the low-FPS 320 run with rolling measurements and foreground-only timing before attributing it to throttling. The current cumulative counter can include time spent in the background.

## Remaining validation and release gates

1. **Confirm hardware.** Run `bash lab/verify.sh` on Pixel 10 and retain per-process dispatch and fallback logs for each model. Require at least 30 measured frames per selected mode. Repeat after changes to models, dispatch or runtime versions.
2. **Measure sustained performance.** For the proposed protocol, repeat a ten-minute fixed-scene run per model under comparable lighting, orientation, camera settings and starting temperature. Record rolling FPS, median and p95 latency, dropped frames, thermal state and any fallback. Separate conversion, inference and rendering costs. Treat 25–30 FPS as a proposed optimization target pending agreement.
3. **Compare road quality.** Use the same controlled road scenes for 320, 384 and the unchanged YOLOv8n baseline. Review missed and false detections by class, distance and lighting, especially pedestrians, bicycles and vehicles. Verify that irrelevant classes and crowded labels do not obscure relevant boxes.
4. **Make the decision.** Document results, limitations and a recommended model. Agree on minimum recall, acceptable false alarms, latency and thermal limits before any production proposal. Require separate review and [Lyne validation](../VALIDATION.md) before connecting any new detector to warnings.
