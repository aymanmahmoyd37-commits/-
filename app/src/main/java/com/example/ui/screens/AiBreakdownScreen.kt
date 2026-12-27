package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ai.AiUiState
import com.example.ai.AiViewModel
import com.example.ui.viewmodel.TaskViewModel

@Composable
fun AiBreakdownScreen(
    aiViewModel: AiViewModel,
    taskViewModel: TaskViewModel
) {
    var goalInput by remember { mutableStateOf("") }
    val uiState by aiViewModel.uiState.collectAsState()
    var addedSuccessMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "AI Smart Goal Breakdown",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Enter any complex project, goal, or habit (e.g., 'Plan a 3-day marketing campaign' or 'Learn Kotlin Jetpack Compose'). Gemini will structure it into actionable subtasks.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        OutlinedTextField(
            value = goalInput,
            onValueChange = { goalInput = it },
            label = { Text("What is your goal or project?") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ai_goal_input"),
            trailingIcon = {
                IconButton(
                    onClick = {
                        if (goalInput.isNotBlank()) {
                            aiViewModel.breakdownGoal(goalInput)
                        }
                    },
                    enabled = goalInput.isNotBlank(),
                    modifier = Modifier.testTag("generate_subtasks_btn")
                ) {
                    Icon(Icons.Default.Send, contentDescription = "Generate")
                }
            }
        )

        addedSuccessMessage?.let { msg ->
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = msg, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        when (val state = uiState) {
            is AiUiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Gemini is thinking and structuring your tasks...")
                    }
                }
            }
            is AiUiState.SubtasksSuccess -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Generated Subtasks (~${state.totalMinutes} mins total)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Button(
                            onClick = {
                                state.subtasks.forEach { sub ->
                                    taskViewModel.addTask(
                                        title = sub.title,
                                        description = sub.description,
                                        category = "AI Goal",
                                        priority = sub.priority
                                    )
                                }
                                addedSuccessMessage = "Successfully added ${state.subtasks.size} subtasks to your Tasks!"
                            },
                            modifier = Modifier.testTag("add_all_subtasks_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add All to Tasks")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.subtasks) { sub ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = sub.title,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        AssistChip(
                                            onClick = {},
                                            label = { Text(sub.priority, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                    if (sub.description.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = sub.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            is AiUiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Error: ${state.message}",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Enter a goal above and tap generate.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }
    }
}
