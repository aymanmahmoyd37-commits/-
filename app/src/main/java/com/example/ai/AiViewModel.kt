package com.example.ai

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiViewModel"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String) : AiUiState
    data class Success(val text: String) : AiUiState
    data class SubtasksSuccess(val subtasks: List<SubTask>, val totalMinutes: Int) : AiUiState
    data class Error(val message: String) : AiUiState
}

data class SubTask(
    val title: String,
    val description: String,
    val priority: String
)

class AiViewModel : ViewModel() {

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private fun createJsonModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = Schema.obj(
                    properties = mapOf(
                        "subtasks" to Schema.array(
                            items = Schema.obj(
                                properties = mapOf(
                                    "title" to Schema.string(description = "Title of the actionable subtask"),
                                    "description" to Schema.string(description = "Brief description or details"),
                                    "priority" to Schema.string(description = "Priority: Low, Medium, or High")
                                )
                            ),
                            description = "List of actionable subtasks breaking down the goal"
                        ),
                        "estimatedMinutes" to Schema.integer(description = "Total estimated minutes")
                    )
                )
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy { createModel("gemini-4-hydrogen", ThinkingLevel.LOW) }
    private val fallbackModel by lazy { createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL) }

    private val primaryJsonModel by lazy { createJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW) }
    private val fallbackJsonModel by lazy { createJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL) }

    private val _uiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val uiState: StateFlow<AiUiState> = _uiState.asStateFlow()

    private val _chatHistory = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatHistory: StateFlow<List<ChatMessage>> = _chatHistory.asStateFlow()

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun generateStream(prompt: String) {
        viewModelScope.launch {
            try {
                _uiState.value = AiUiState.Loading
                val fullText = runWithFallback(primaryModel, fallbackModel) { model ->
                    val accumulated = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            _uiState.value = AiUiState.Streaming(accumulated.toString())
                        }
                    }
                    accumulated.toString()
                }
                if (fullText.isNotBlank()) {
                    _uiState.value = AiUiState.Success(fullText)
                } else {
                    _uiState.value = AiUiState.Error("Model returned empty response.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Streaming timed out", e)
                _uiState.value = AiUiState.Error("Generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Streaming failed", e)
                _uiState.value = AiUiState.Error(e.localizedMessage ?: "AI generation failed.")
            }
        }
    }

    fun breakdownGoal(goalTitle: String) {
        viewModelScope.launch {
            try {
                _uiState.value = AiUiState.Loading
                val jsonString = runWithFallback(primaryJsonModel, fallbackJsonModel) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream("Break down this goal/project into actionable subtasks: $goalTitle").collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString()
                }

                if (jsonString.isBlank()) {
                    _uiState.value = AiUiState.Error("Model returned empty JSON.")
                    return@launch
                }

                val json = JSONObject(jsonString)
                val totalMinutes = json.optInt("estimatedMinutes", 60)
                val array = json.getJSONArray("subtasks")
                val list = mutableListOf<SubTask>()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    list.add(
                        SubTask(
                            title = obj.optString("title", "Task"),
                            description = obj.optString("description", ""),
                            priority = obj.optString("priority", "Medium")
                        )
                    )
                }
                _uiState.value = AiUiState.SubtasksSuccess(list, totalMinutes)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to breakdown goal", e)
                _uiState.value = AiUiState.Error(e.localizedMessage ?: "Failed to breakdown goal.")
            }
        }
    }

    fun sendChatMessage(userMessage: String) {
        if (userMessage.isBlank()) return
        viewModelScope.launch {
            val currentList = _chatHistory.value.toMutableList()
            currentList.add(ChatMessage(userMessage, true))
            _chatHistory.value = currentList.toList()

            try {
                val prompt = "You are TaskFlow AI, an expert productivity coach and task management assistant. Answer helpfully and concisely: $userMessage"
                val reply = runWithFallback(primaryModel, fallbackModel) { model ->
                    val response = model.generateContent(prompt)
                    response.text ?: "I'm here to help you stay productive!"
                }
                currentList.add(ChatMessage(reply, false))
                _chatHistory.value = currentList.toList()
            } catch (e: Exception) {
                Log.e(TAG, "Chat failed", e)
                currentList.add(ChatMessage("Sorry, I encountered an error answering that.", false))
                _chatHistory.value = currentList.toList()
            }
        }
    }

    fun resetState() {
        _uiState.value = AiUiState.Idle
    }
}

data class ChatMessage(
    val text: String,
    val isUser: Boolean
)
