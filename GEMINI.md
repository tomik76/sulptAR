# sulptAR Project Context

- **App Name:** sulptAR (Augmented Reality 3D clay sculpting using hands)
- **Package Name:** `com.tomik76.sulptar`
- **Architecture & Rules:**
  - Language: Kotlin, Jetpack Compose (Material 3), Coroutines + StateFlow (manual ViewModel / factory or Compose ViewModel).
  - Gradle Version Catalog (`gradle/libs.versions.toml`) + Kotlin DSL (`build.gradle.kts`).
  - Toolchain: AGP `9.4.0`, Gradle `9.6.0`, Kotlin `2.3.0`, `compileSdk = 37`, `targetSdk = 37`, `minSdk = 26`, JVM target `21`. (Note: if local Android Studio is on AGP `8.9+` / `compileSdk = 36`, `arsceneview` can be adapted to `4.34.0`).
  - AR & 3D Rendering: `io.github.sceneview:arsceneview:4.79.0` (bundles Filament & ARCore transitively). Do not add separate mismatched filament or arcore dependencies.
  - Hand Tracking: `com.google.mediapipe:tasks-vision:1.2.3` loading `hand_landmarker.task` from assets.
  - Camera Ownership: ARCore owns the camera (`Frame.acquireCameraImage()`). Do NOT use CameraX.
  - SceneView 4.x Compose APIs: Use `ARSceneView(...)` with `AnchorNode`, `MeshNode`, `SphereNode`, `LightNode` inside trailing lambdas. Avoid deprecated Sceneform or SceneView 2.x/3.x APIs.
  - Stub Safety: NEVER call Kotlin's `TODO()` runtime function. Use `// TODO(sulptAR): ...` with safe default return values so the app compiles and launches successfully.
