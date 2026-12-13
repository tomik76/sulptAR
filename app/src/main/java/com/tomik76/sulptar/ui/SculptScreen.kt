package com.tomik76.sulptar.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.node.LightNode

@Composable
fun SculptRoute(
    viewModel: SculptViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    CameraPermissionGate {
        Box(modifier = Modifier.fillMaxSize()) {
            ARSceneView(
                modifier = Modifier.fillMaxSize(),
                sessionConfiguration = { session, config ->
                    // TODO(sulptAR): Configure ARCore session plane finding, depth mode, light estimation.
                },
                onSessionUpdated = { session, frame ->
                    // TODO(sulptAR): Acquire camera image from frame, feed to MediaPipe hand landmarker, update UI / hand pose.
                }
            ) {
                // SceneView 4.x node hierarchy inside ARSceneView lambda
                LightNode()

                if (uiState.isClayPlaced) {
                    AnchorNode(engine = engine) {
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
                onReset = { viewModel.resetClay() },
                onExport = {
                    val obj = viewModel.exportObj()
                    // TODO(sulptAR): Handle OBJ file export saving/sharing.
                }
            )
        }
    }
}
