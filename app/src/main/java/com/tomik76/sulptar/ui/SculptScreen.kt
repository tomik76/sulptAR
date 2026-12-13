package com.tomik76.sulptar.ui

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.view.Surface
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.filament.LightManager
import com.google.android.filament.RenderableManager
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.TrackingState
import com.tomik76.sulptar.render.DynamicClayMeshHolder
import com.tomik76.sulptar.sculpt.IcosphereGenerator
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
    val context = LocalContext.current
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
    val cursorIdleMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(
            color = Color(0xFF38BDF8),
            metallic = 0f,
            roughness = 0.25f
        )
    }
    val cursorPinchMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(
            color = Color(0xFF22C55E),
            metallic = 0f,
            roughness = 0.2f
        )
    }

    val cursorMeshHolder = remember { DynamicClayMeshHolder() }
    val sensorOrientationCache = remember { HashMap<String, Int>() }
    val cameraManager = remember(context) {
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    }

    var gpuMeshReady by remember { mutableStateOf(false) }
    var cursorMeshReady by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var latestFrame by remember { mutableStateOf<Frame?>(null) }
    var isTracking by remember { mutableStateOf(false) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var pendingObjContent by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val content = pendingObjContent
        pendingObjContent = null
        if (uri != null && content != null) {
            val saved = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(content.toByteArray(Charsets.UTF_8))
                }
            }.isSuccess
            viewModel.setStatusMessage(
                if (saved) "Saved sculpture (.obj)!" else "Failed to save .obj file"
            )
        }
    }

    DisposableEffect(context) {
        viewModel.initHandTracking(context)
        onDispose { }
    }

    DisposableEffect(engine) {
        viewModel.initializeGpuMesh(engine)
        gpuMeshReady = viewModel.meshHolder.vertexBuffer != null &&
            viewModel.meshHolder.indexBuffer != null

        val cursorSphere = IcosphereGenerator.generate(radiusMeters = 0.012f, subdivisions = 2)
        cursorMeshHolder.initialize(engine, cursorSphere)
        cursorMeshReady = cursorMeshHolder.vertexBuffer != null &&
            cursorMeshHolder.indexBuffer != null

        onDispose {
            gpuMeshReady = false
            cursorMeshReady = false
            anchor?.let { runCatching { it.detach() } }
            anchor = null
            viewModel.disposeGpuMesh(engine)
            cursorMeshHolder.dispose(engine)
        }
    }

    LaunchedEffect(engine, uiState.meshRevision, gpuMeshReady) {
        if (gpuMeshReady) {
            viewModel.syncGpuMesh(engine)
        }
    }

    CameraPermissionGate {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewportSize = it }
        ) {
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
                onSessionUpdated = { session, frame ->
                    latestFrame = frame
                    isTracking = frame.camera.trackingState == TrackingState.TRACKING
                    val rotationDegrees = computeCameraRotationDegrees(
                        context = context,
                        cameraManager = cameraManager,
                        cameraId = session.cameraConfig.cameraId,
                        sensorOrientationCache = sensorOrientationCache
                    )
                    viewModel.onArFrame(frame, rotationDegrees, anchor?.pose)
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

                val cursor = uiState.handCursorWorld
                val cursorVb = cursorMeshHolder.vertexBuffer
                val cursorIb = cursorMeshHolder.indexBuffer
                if (cursor != null && cursorMeshReady && cursorVb != null && cursorIb != null) {
                    key(uiState.isPinchActive) {
                        MeshNode(
                            primitiveType = RenderableManager.PrimitiveType.TRIANGLES,
                            vertexBuffer = cursorVb,
                            indexBuffer = cursorIb,
                            materialInstance = if (uiState.isPinchActive) {
                                cursorPinchMaterial
                            } else {
                                cursorIdleMaterial
                            },
                            apply = {
                                position = Position(cursor.x, cursor.y, cursor.z)
                                isShadowCaster = false
                                isShadowReceiver = false
                            }
                        )
                    }
                }
            }

            // Touch-ray sculpting overlay when Touch mode is enabled and clay is placed
            if (uiState.isTouchSculptMode && uiState.isClayPlaced) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(viewportSize) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    viewModel.beginTouchStroke()
                                    val frame = latestFrame
                                    val pose = anchor?.pose
                                    if (frame != null && pose != null &&
                                        viewportSize.width > 0 && viewportSize.height > 0
                                    ) {
                                        viewModel.sculptFromScreenDrag(
                                            frame = frame,
                                            anchorPose = pose,
                                            normX = offset.x / viewportSize.width,
                                            normY = offset.y / viewportSize.height
                                        )
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val frame = latestFrame
                                    val pose = anchor?.pose
                                    if (frame != null && pose != null &&
                                        viewportSize.width > 0 && viewportSize.height > 0
                                    ) {
                                        viewModel.sculptFromScreenDrag(
                                            frame = frame,
                                            anchorPose = pose,
                                            normX = change.position.x / viewportSize.width,
                                            normY = change.position.y / viewportSize.height
                                        )
                                    }
                                },
                                onDragEnd = { viewModel.endTouchStroke() },
                                onDragCancel = { viewModel.endTouchStroke() }
                            )
                        }
                )
            }

            SculptOverlayHud(
                uiState = uiState,
                onBrushSelected = { viewModel.setBrushMode(it) },
                onRadiusChanged = { viewModel.setBrushRadius(it) },
                onStrengthChanged = { viewModel.setBrushStrength(it) },
                onToggleMirrorX = { viewModel.toggleMirrorX() },
                onToggleTouchSculpt = { viewModel.toggleTouchSculptMode() },
                onUndo = { viewModel.undo() },
                onRedo = { viewModel.redo() },
                onReset = {
                    anchor?.let { runCatching { it.detach() } }
                    anchor = null
                    viewModel.resetClay()
                },
                onExport = {
                    val obj = viewModel.exportObj()
                    pendingObjContent = obj
                    exportLauncher.launch("sulptar_clay.obj")
                }
            )
        }
    }
}

private fun computeCameraRotationDegrees(
    context: Context,
    cameraManager: CameraManager,
    cameraId: String,
    sensorOrientationCache: MutableMap<String, Int>
): Int {
    val sensorOrientation = sensorOrientationCache.getOrPut(cameraId) {
        runCatching {
            cameraManager.getCameraCharacteristics(cameraId)
                .get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        }.getOrDefault(90)
    }

    val displayRotation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        context.display.rotation
    } else {
        @Suppress("DEPRECATION")
        (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
    }

    val displayDegrees = when (displayRotation) {
        Surface.ROTATION_0 -> 0
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }

    return (sensorOrientation - displayDegrees + 360) % 360
}
