package com.tomik76.sulptar.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.filament.LightManager
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.node.LightNode

@Composable
fun SculptRoute(
    viewModel: SculptViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var activeAnchor by remember { mutableStateOf<com.google.ar.core.Anchor?>(null) }

    CameraPermissionGate {
        Box(modifier = Modifier.fillMaxSize()) {
            ARSceneView(
                modifier = Modifier.fillMaxSize(),
                sessionConfiguration = { session, config ->
                    // TODO(sulptAR): Configure ARCore session plane finding, depth mode, light estimation.
                },
                onSessionUpdated = { session, frame ->
                    // TODO(sulptAR): Acquire camera image from frame, feed to MediaPipe hand landmarker, update UI / hand pose.
                },
                onTap = { hitResult, _ ->
                    activeAnchor = hitResult.createAnchor()
                    viewModel.placeClay()
                }
            ) {
                // SceneView 4.x node hierarchy inside ARSceneView lambda
                LightNode(type = LightManager.Type.DIRECTIONAL, intensity = 100_000f)

                activeAnchor?.let { activeAnchor ->
                    AnchorNode(anchor = activeAnchor) {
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
                    activeAnchor = null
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
