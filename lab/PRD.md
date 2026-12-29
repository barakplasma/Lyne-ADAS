# Product requirements for RF-DETR safety warnings in Lyne ADAS

**Product goal** Give drivers timely, reliable warnings about hazards ahead using validated RF-DETR models on Pixel 10. Success means fewer missed or late warnings without an unacceptable increase in false alarms. Lyne remains advisory and never controls steering or braking.

**Current milestone** Detector Lab [1.1.0](https://github.com/barakplasma/Lyne-ADAS/releases/tag/detector-lab-v1.1.0) demonstrates live inference. [Build and verification guide](README.md). RF-DETR has not yet been validated for driver-facing warnings.

## Safety outcomes

Start with forward collision warnings for a closing lead vehicle. Evaluate unsafe following distance and conflicts with pedestrians and cyclists as separate warning types. This is a proposed order of delivery. Passing one warning type does not qualify the others.

Choose between RF-DETR Nano 320 and 384 by comparing warning outcomes against the unchanged YOLOv8n baseline on the same scenarios. Use 320 as the initial candidate. A slower model may be preferable if it reliably identifies hazards earlier. Faster inference alone cannot qualify a model for alerts.

## Scope and safety

- Support Pixel 10 running Android 17. Pixel 7a is a backup for portable CPU smoke tests only.
- Keep the standalone arm64 lab APK (`com.lyne.adas.lab`) installable alongside Lyne. Show “No safety warnings” in the lab and isolate its outputs from the production alert system.
- Deliver validated warnings in Lyne through staged integration. Preserve YOLOv8n as the comparison and rollback path. Keep existing warnings unchanged during evaluation.
- Exclude fine-tuning, training datasets and unrelated refactoring. Use controlled replay and stationary tests first. Never stage dangerous situations on public roads or require driver interaction in motion.

## From detections to driver warnings

| Stage | Deliverable | Evidence required to advance |
| --- | --- | --- |
| 1. Detector Lab | Verify hardware and model behavior. | Confirm dispatch, timestamp accuracy, box alignment and sustained performance for each candidate. |
| 2. Replay in Lyne | Feed each detector's timestamped observations through separate instances of Lyne's tracking, range estimation, risk assessment and alert gating logic. Record proposed warnings without driver output. | Compare each pipeline with the same independent reference. Investigate missed hazards, late warnings, false alarms and unstable tracks. |
| 3. Silent road evaluation | Calculate candidate warnings in isolation. Only the existing baseline can trigger visual, audio or haptic warnings. | Verify that evaluation cannot delay or change baseline alerts. If running both pipelines causes contention, use paired replay instead. Complete the warning audit below. |
| 4. Controlled pilot | After validation and review, enable one approved model and warning type for opt-in testers. Route it through Lyne's normal alert controls. | Verify timely alerts, suppression, recovery and rollback on the target device. Stop the pilot for unexplained critical misses or degraded baseline behavior. |
| 5. Release | Promote only the validated combinations of model, runtime, backend and warning type. | Document supported conditions, known limitations, signed-off results and a tested switch back to YOLOv8n. Revalidate affected combinations after changes. |

A single box must never trigger an alert. Preserve track maturity, in-path checks, calibration, speed plausibility, confidence, alert persistence and cooldowns. Test that the system distinguishes a braking lead vehicle from an adjacent vehicle and a crossing pedestrian from someone standing off the road.

Discard stale observations and clear candidate tracks and alert state after camera interruptions, model switches or backend failures. Never silently substitute an unvalidated CPU path for a validated TPU path. Resume baseline warnings only when fresh inputs and normal readiness checks pass. Show when a warning function is unavailable. Prevent duplicate alerts during transitions.

## Warning audit and release decision

Before evaluating a candidate, agree on minimum warning lead time, acceptable miss and false-alarm rates, evaluation exposure and maximum regressions by scenario. These limits remain open. Record the model version, backend and operating conditions with the results.

- Compare matched hazard episodes and uneventful driving time. Report missed and late hazards, false alerts per driving hour, repeated alerts per incident and time from scene capture to driver notification. Include counts and uncertainty, especially for rare hazards.
- Follow [Lyne's reference warning audit](../VALIDATION.md#3-warning-audit-false-alarms-and-misses) for forward collisions. Check range and time-to-collision error against synchronized reference data. The audit's labeling thresholds are separate from release criteria.
- Cover braking, cut-ins, stop-and-go traffic, curves, adjacent lanes, occlusions, glare and low light. Define independent reference criteria for following distance and vulnerable road users before enabling those warnings.
- Require a demonstrated warning benefit over the baseline, compliance with the agreed limits and no unresolved safety-critical regressions. If evidence is insufficient, keep the candidate silent and identify the next validation work.

## Detector Lab requirements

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

The 384 sample is preliminary. Investigate the low-FPS 320 run with rolling measurements and foreground-only timing before attributing it to throttling. The 1.1 cumulative counter can include time spent in the background.

### Rustrak baseline and lab 1.2 validation

Project 11 returned two Pixel 10 `detector.detect` transactions for 1.1+2 in `detector-lab`. Both reached frame 30 on G5 without fallback. The only open issue was the informational connection test (ADAS-2).

| Model | Sampled call | Mean call | Completed FPS | Mean interval less mean call |
| --- | ---: | ---: | ---: | ---: |
| G5_320 | 26.01 ms | 25.50 ms | 14.29 | 44.48 ms |
| G5_384 | 53.99 ms | 64.69 ms | 12.19 | 17.32 ms |

The last column uses unrounded measurements (1000 / FPS minus mean call). It includes camera pacing, scheduling and other work. Two short runs cannot isolate a bottleneck.

Lab 1.2 restarts warm-up and timing after activity stop, model change or fallback. Every 30 measured frames the display refreshes the latest window. Each sampled transaction reports the most recent 30 frames as `rolling_fps`, `median_detect_ms`, `p95_detect_ms` (nearest rank) and `mean_conversion_ms` (CameraX bitmap conversion and rotation). Detector time includes model preprocessing and postprocessing. Overlay and display time remain uninstrumented.

Verify 1.2+3 receipt separately. Check box alignment at all four rotations, background the app for 60 seconds and confirm three new warm-ups followed by a fresh frame-30 sample. Compare conversion times and rolling FPS across repeated fixed-scene runs before claiming a speedup.

## Next engineering work

1. **Confirm hardware.** Run `bash lab/verify.sh` on Pixel 10 and retain per-process dispatch and fallback logs for each model. Require at least 30 measured frames per selected mode. Repeat after changes to models, dispatch or runtime versions.
2. **Measure sustained performance.** For the proposed protocol, repeat a ten-minute fixed-scene run per model under comparable lighting, orientation, camera settings and starting temperature. Record rolling FPS, median and p95 latency, dropped frames, thermal state and any fallback. Separate conversion, inference and rendering costs. Treat 25–30 FPS as a proposed optimization target pending agreement.
3. **Compare road quality.** Use the same controlled road scenes for 320, 384 and the unchanged YOLOv8n baseline. Review missed and false detections by class, distance and lighting, especially pedestrians, bicycles and vehicles. Verify that irrelevant classes and crowded labels do not obscure relevant boxes.
4. **Build the first safety milestone.** Add a deterministic replay test that compares RF-DETR and YOLOv8n forward collision warning times for a braking lead vehicle and a safe adjacent-lane pass. Assert that candidate warnings are recorded only and cannot reach driver output. Expand this suite before silent road evaluation.
