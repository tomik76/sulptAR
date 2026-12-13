package com.tomik76.sulptar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tomik76.sulptar.model.BrushMode
import com.tomik76.sulptar.model.SculptUiState

@Composable
fun SculptOverlayHud(
    uiState: SculptUiState,
    onBrushSelected: (BrushMode) -> Unit,
    onRadiusChanged: (Float) -> Unit,
    onStrengthChanged: (Float) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onReset: () -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Top Status Pill
        Surface(
            modifier = Modifier.align(Alignment.TopCenter),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            tonalElevation = 4.dp
        ) {
            Text(
                text = uiState.trackingStatus,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.colorScheme.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        // Bottom Controls Bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Brush modes row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                BrushMode.entries.forEach { mode ->
                    Button(
                        onClick = { onBrushSelected(mode) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (uiState.activeBrush.mode == mode)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Text(text = mode.name)
                    }
                }
            }

            // Sliders & Actions
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "Radius: %.2f".format(uiState.activeBrush.radiusMeters))
                        Slider(
                            value = uiState.activeBrush.radiusMeters,
                            onValueChange = onRadiusChanged,
                            valueRange = 0.01f..0.1f,
                            modifier = Modifier.width(200.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "Strength: %.2f".format(uiState.activeBrush.strength))
                        Slider(
                            value = uiState.activeBrush.strength,
                            onValueChange = onStrengthChanged,
                            valueRange = 0.1f..1.0f,
                            modifier = Modifier.width(200.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Button(onClick = onUndo, enabled = uiState.canUndo) {
                            Text("Undo")
                        }
                        Button(onClick = onRedo, enabled = uiState.canRedo) {
                            Text("Redo")
                        }
                        Button(onClick = onReset) {
                            Text("Reset")
                        }
                        Button(onClick = onExport) {
                            Text("Export OBJ")
                        }
                    }
                }
            }
        }
    }
}
