package com.d4rkwell.workouttracker.ui.screens.historydetail

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.d4rkwell.workouttracker.data.local.entity.LoggedSetEntity
import com.d4rkwell.workouttracker.data.local.entity.allParts
import com.d4rkwell.workouttracker.data.local.entity.totalReps
import com.d4rkwell.workouttracker.util.formatDate
import com.d4rkwell.workouttracker.util.formatDurationBetween
import com.d4rkwell.workouttracker.util.formatWeight

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryDetailScreen(
    viewModel: HistoryDetailViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(uiState.dayTitle.ifBlank { "Workout" }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (!uiState.isLoaded) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            formatDate(uiState.startedAtMillis),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Duration: ${formatDurationBetween(uiState.startedAtMillis, uiState.endedAtMillis)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(uiState.groups) { group ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(group.exerciseName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

                        if (group.warmupSets.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "WARM-UP",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.height(4.dp))
                            group.warmupSets.forEach { set -> SetHistoryRow(set) }
                        }

                        if (group.workingSets.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "WORKING SETS",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                            group.workingSets.forEach { set -> SetHistoryRow(set) }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun SetHistoryRow(set: LoggedSetEntity) {
    val parts = set.allParts()
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (parts.size <= 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Set ${set.setNumber}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "${formatWeight(set.weight)} × ${set.reps}",
                    fontWeight = FontWeight.Medium
                )
            }
        } else {
            Text(
                "Set ${set.setNumber} (drop set)",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            parts.forEach { part ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "${formatWeight(part.weight)} × ${part.reps}",
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Text(
                "Total: ${set.totalReps()} reps",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (set.note.isNotBlank()) {
            Text(
                set.note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
