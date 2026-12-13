package com.tomik76.sulptar.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.filament.LightManager
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.node.LightNode
import io.github.sceneview.rememberOnGestureListener

@Composable
fun SculptRoute(
    viewModel: SculptViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var anchor by remember { mutableStateOf<com.google.ar.core.Anchor?>(null) }
    var latestFrame by remember { mutableStateOf<Frame?>(null) }
    var isTracking by remember { mutableStateOf(false) }

    CameraPermissionGate {
        Box(modifier = Modifier.fillMaxSize()) {
            ARSceneView(
                modifier = Modifier.fillMaxSize(),
                sessionConfiguration = { session, config ->
                    // TODO(sulptAR): Configure ARCore session plane finding, depth mode, light estimation.
                },
                onSessionUpdated = { session, frame ->
                    latestFrame = frame
                    isTracking = frame.camera.trackingState == TrackingState.TRACKING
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
                            // Detach previous anchor if replacing, then update anchor state
                            anchor?.let { old -> runCatching { old.detach() } }
                            anchor = newAnchor
                            viewModel.placeClay()
                        }
                    }
                )
            ) {
                // SceneView 4.x node hierarchy inside ARSceneView lambda
                LightNode(type = LightManager.Type.DIRECTIONAL, intensity = 100_000f)

                anchor?.let { currentAnchor ->
                    AnchorNode(anchor = currentAnchor) {
                        // TODO(sulptAR): Mount MeshNode using viewModel.meshHolder buffers.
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
