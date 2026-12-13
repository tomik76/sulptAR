package com.tomik76.sulptar.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.filament.LightManager
import com.google.android.filament.RenderableManager
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

@Composable
fun SculptRoute(
    viewModel: SculptViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)

    val clayMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(
            color = Color(0xFFC87D55),
            metallic = 0f,
            roughness = 0.65f
        )
    }

    var gpuMeshReady by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var latestFrame by remember { mutableStateOf<Frame?>(null) }
    var isTracking by remember { mutableStateOf(false) }

    DisposableEffect(engine) {
        viewModel.initializeGpuMesh(engine)
        gpuMeshReady = viewModel.meshHolder.vertexBuffer != null &&
            viewModel.meshHolder.indexBuffer != null
        onDispose {
            gpuMeshReady = false
            anchor?.let { runCatching { it.detach() } }
            anchor = null
            viewModel.disposeGpuMesh(engine)
        }
    }

    LaunchedEffect(engine, uiState.meshRevision, gpuMeshReady) {
        if (gpuMeshReady) {
            viewModel.syncGpuMesh(engine)
        }
    }

    CameraPermissionGate {
        Box(modifier = Modifier.fillMaxSize()) {
            ARSceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                planeRenderer = true,
                sessionConfiguration = { session, config ->
                    config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                    config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
                    config.depthMode = if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) {
                        Config.DepthMode.AUTOMATIC
                    } else {
                        Config.DepthMode.DISABLED
                    }
                },
                onSessionUpdated = { _, frame ->
                    latestFrame = frame
                    val tracking = frame.camera.trackingState == TrackingState.TRACKING
                    isTracking = tracking
                    viewModel.updateTrackingState(tracking)
                    // TODO(sulptAR): Acquire camera image from frame, feed to MediaPipe hand landmarker, update UI / hand pose.
                },
                onGestureListener = rememberOnGestureListener(
                    onSingleTapConfirmed = { e, _ ->
                        if (!isTracking) return@rememberOnGestureListener
                        val hit = latestFrame
                            ?.hitTest(e)
                            ?.firstOrNull { result ->
                                val trackable = result.trackable
                                trackable.trackingState == TrackingState.TRACKING &&
                                    (trackable is Point ||
                                        (trackable is Plane && trackable.isPoseInPolygon(result.hitPose)))
                            }
                        val newAnchor = hit?.let { runCatching { it.createAnchor() }.getOrNull() }
                        if (newAnchor != null) {
                            anchor?.let { old -> runCatching { old.detach() } }
                            anchor = newAnchor
                            viewModel.placeClay()
                        }
                    }
                )
            ) {
                LightNode(type = LightManager.Type.DIRECTIONAL, intensity = 100_000f)

                val currentAnchor = anchor
                val vb = viewModel.meshHolder.vertexBuffer
                val ib = viewModel.meshHolder.indexBuffer
                if (currentAnchor != null && gpuMeshReady && vb != null && ib != null) {
                    AnchorNode(anchor = currentAnchor) {
                        MeshNode(
                            primitiveType = RenderableManager.PrimitiveType.TRIANGLES,
                            vertexBuffer = vb,
                            indexBuffer = ib,
                            materialInstance = clayMaterial,
                            apply = {
                                position = Position(y = SculptViewModel.CLAY_RADIUS_METERS)
                                destroyBuffersOnDispose = false
                                isShadowCaster = true
                                isShadowReceiver = true
                                engine.renderableManager.let { rm ->
                                    if (rm.hasComponent(entity)) {
                                        rm.setAxisAlignedBoundingBox(
                                            rm.getInstance(entity),
                                            viewModel.meshHolder.boundingBox
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }

            SculptOverlayHud(
                uiState = uiState,
                onBrushSelected = { viewModel.setBrushMode(it) },
                onRadiusChanged = { viewModel.setBrushRadius(it) },
                onStrengthChanged = { viewModel.setBrushStrength(it) },
                onUndo = { viewModel.undo() },
                onRedo = { viewModel.redo() },
                onReset = {
                    anchor?.let { runCatching { it.detach() } }
                    anchor = null
                    viewModel.resetClay()
                },
                onExport = {
                    val obj = viewModel.exportObj()
                    // TODO(sulptAR): Handle OBJ file export saving/sharing.
                }
            )
        }
    }
}
