# sulptAR

Augmented Reality 3D clay sculpting using bare hands in Android.

## Toolchain & Requirements
- **Android Studio / AGP:** AGP `9.4.0` (or `8.9+`), Gradle `9.6.0`, Kotlin `2.3.0`.
- **SDK Targets:** `compileSdk = 37`, `targetSdk = 37`, `minSdk = 26`.
- **Architecture:** `arm64-v8a` device required (ARCore requires 64-bit native libraries and a physical AR-supported device).

## Assets Setup
Ensure `hand_landmarker.task` is placed under `app/src/main/assets/hand_landmarker.task`.
