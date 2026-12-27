package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.AiViewModel
import com.example.data.TaskRepository
import com.example.ui.viewmodel.TaskViewModel
import com.example.ui.viewmodel.TaskViewModelFactory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(repository: TaskRepository) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val taskViewModel: TaskViewModel = viewModel(factory = TaskViewModelFactory(repository))
    val aiViewModel: AiViewModel = viewModel()

    val items = listOf("Tasks", "AI Breakdown", "AI Coach")
    val icons = listOf(Icons.Default.CheckCircle, Icons.Default.AutoAwesome, Icons.Default.Psychology)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("TaskFlow AI") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        },
        bottomBar = {
            NavigationBar {
                items.forEachIndexed { index, item ->
                    NavigationBarItem(
                        icon = { Icon(icons[index], contentDescription = item) },
                        label = { Text(item) },
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        modifier = Modifier.testTag("nav_item_$index")
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> TasksScreen(taskViewModel = taskViewModel, onNavigateToAi = { selectedTab = 1 })
                1 -> AiBreakdownScreen(aiViewModel = aiViewModel, taskViewModel = taskViewModel)
                2 -> AiCoachScreen(aiViewModel = aiViewModel)
            }
        }
    }
}
