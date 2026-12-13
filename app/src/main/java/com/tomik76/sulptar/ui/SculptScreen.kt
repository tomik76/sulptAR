package com.tomik76.sulptar.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tomik76.sulptar.model.BrushMode
import com.tomik76.sulptar.model.SculptUiState
import java.util.Locale

@Composable
fun SculptOverlayHud(
    uiState: SculptUiState,
    onBrushSelected: (BrushMode) -> Unit,
    onRadiusChanged: (Float) -> Unit,
    onStrengthChanged: (Float) -> Unit,
    onToggleMirrorX: () -> Unit,
    onToggleTouchSculpt: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onReset: () -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(12.dp)
    ) {
        // Top Status Pill
        Surface(
            modifier = Modifier.align(Alignment.TopCenter),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            tonalElevation = 4.dp
        ) {
            Text(
                text = uiState.trackingStatus,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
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
            // Scrollable brush modes & toggles row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrushMode.entries.forEach { mode ->
                    FilterChip(
                        selected = uiState.activeBrush.mode == mode,
                        onClick = { onBrushSelected(mode) },
                        label = { Text(text = mode.name, maxLines = 1) }
                    )
                }

                FilterChip(
                    selected = uiState.activeBrush.mirrorX,
                    onClick = onToggleMirrorX,
                    label = { Text(text = "Mirror X", maxLines = 1) }
                )

                FilterChip(
                    selected = uiState.isTouchSculptMode,
                    onClick = onToggleTouchSculpt,
                    label = { Text(text = "Touch", maxLines = 1) }
                )
            }

            // Sliders & Actions
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = String.format(
                                Locale.US,
                                "Size %.1fcm",
                                uiState.activeBrush.radiusMeters * 100f
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Slider(
                            value = uiState.activeBrush.radiusMeters,
                            onValueChange = onRadiusChanged,
                            valueRange = 0.015f..0.10f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = String.format(
                                Locale.US,
                                "Power %d%%",
                                (uiState.activeBrush.strength * 100f).toInt()
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Slider(
                            value = uiState.activeBrush.strength,
                            onValueChange = onStrengthChanged,
                            valueRange = 0.1f..1.0f,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = onUndo,
                            enabled = uiState.canUndo,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Undo", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onRedo,
                            enabled = uiState.canRedo,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Redo", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onReset,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reset", maxLines = 1)
                        }
                        Button(
                            onClick = onExport,
                            enabled = uiState.isClayPlaced,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("OBJ", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
