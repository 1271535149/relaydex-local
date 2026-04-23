package io.relaydex.android

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.relaydex.android.data.RemodexRepository
import io.relaydex.android.data.buildOptimisticUserChatMessage
import io.relaydex.android.model.ApprovalRequest
import io.relaydex.android.model.ClientUpdate
import io.relaydex.android.model.ConnectionStatus
import io.relaydex.android.model.ConversationKind
import io.relaydex.android.model.ConversationMessage
import io.relaydex.android.model.ConversationRole
import io.relaydex.android.model.ModelOption
import io.relaydex.android.model.ThreadFilterMode
import io.relaydex.android.model.groupThreadsByProject
import io.relaydex.android.model.ThreadSummary
import io.relaydex.android.model.sortThreadsByRecentActivity
import io.relaydex.android.model.toggleProjectGroupCollapsed
import io.relaydex.android.model.upsertThreadSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val runningThreadBlockedReason =
    "This thread is still running. Wait for the current turn to finish before sending another message."
private const val autoReconnectIntervalMs = 3000L
private const val loadingMessagesLabel = "Loading messages..."
private const val syncingMessagesLabel = "Syncing messages..."

data class RemodexUiState(
    val pairingInput: String = "",
    val hasSavedPairing: Boolean = false,
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val connectionDetail: String? = null,
    val secureFingerprint: String? = null,
    val threads: List<ThreadSummary> = emptyList(),
    val knownProjectPaths: List<String> = emptyList(),
    val collapsedProjectGroups: Set<String> = emptySet(),
    val threadFilterMode: ThreadFilterMode = ThreadFilterMode.ALL_THREADS,
    val selectedThreadId: String? = null,
    val selectedThreadTitle: String? = null,
    val messages: List<ConversationMessage> = emptyList(),
    val isSyncingThreadMessages: Boolean = false,
    val threadSyncLabel: String? = null,
    val composerText: String = "",
    val isBusy: Boolean = false,
    val busyLabel: String? = null,
    val isLoadingRuntimeConfig: Boolean = false,
    val availableModels: List<ModelOption> = emptyList(),
    val selectedModelId: String? = null,
    val selectedReasoningEffort: String? = null,
    val hostWorkingDirectory: String? = null,
    val errorMessage: String? = null,
    val pendingApproval: ApprovalRequest? = null,
)

val RemodexUiState.selectedThread: ThreadSummary?
    get() = threads.firstOrNull { it.id == selectedThreadId }

val RemodexUiState.selectedThreadIsInProgress: Boolean
    get() = selectedThread?.isInProgress == true || messages.any { it.isStreaming }

val RemodexUiState.composerBlockedReason: String?
    get() = if (selectedThreadIsInProgress) runningThreadBlockedReason else null

val RemodexUiState.canSendMessage: Boolean
    get() = !isBusy && composerText.trim().isNotEmpty() && composerBlockedReason == null

class MainViewModel(
    private val repository: RemodexRepository,
) : ViewModel() {
    private val uiStateFlow = MutableStateFlow(
        RemodexUiState(
            hasSavedPairing = repository.hasSavedPairing(),
            secureFingerprint = repository.currentFingerprint(),
        )
    )
    private var launchAutoConnectAttempted = false
    private var autoReconnectJob: Job? = null
    private var threadSyncJob: Job? = null
    private var manualDisconnectRequested = false
    private var isAppInForeground = true

    val uiState: StateFlow<RemodexUiState> = uiStateFlow.asStateFlow()

    init {
        viewModelScope.launch {
            repository.updates.collect(::handleClientUpdate)
        }
    }

    fun consumeIntent(intent: Intent?) {
        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT)?.trim()
        val deepLinkText = intent?.data?.extractPairingPayload()
        val payload = sharedText?.takeIf { it.isNotEmpty() }
            ?: deepLinkText?.takeIf { it.isNotEmpty() }
            ?: return
        uiStateFlow.update { it.copy(pairingInput = payload) }
    }

    fun setAppInForeground(inForeground: Boolean) {
        isAppInForeground = inForeground
        if (inForeground) {
            if (shouldAutoReconnect(
                    connectionStatus = uiStateFlow.value.connectionStatus,
                    hasSavedPairing = uiStateFlow.value.hasSavedPairing,
                    manualDisconnectRequested = manualDisconnectRequested,
                    isAppInForeground = true,
                )
            ) {
                scheduleAutoReconnect()
            }
        } else {
            cancelAutoReconnect()
        }
    }

    fun updatePairingInput(value: String) {
        uiStateFlow.update { it.copy(pairingInput = value) }
    }

    fun updateComposerText(value: String) {
        uiStateFlow.update { it.copy(composerText = value) }
    }

    fun tryAutoConnectOnLaunch(config: DedicatedAutoConnectConfig = dedicatedAutoConnectConfigFromBuildConfig()) {
        if (launchAutoConnectAttempted) {
            return
        }
        launchAutoConnectAttempted = true

        when (
            decideDedicatedAutoConnect(
                hasSavedPairing = uiStateFlow.value.hasSavedPairing,
                dedicatedEnabled = config.enabled,
                dedicatedPairingPayload = config.pairingPayload,
            )
        ) {
            AutoConnectAction.RECONNECT_SAVED -> reconnectSaved()
            AutoConnectAction.CONNECT_DEDICATED -> {
                updatePairingInput(config.pairingPayload)
                connectWithCurrentPairingInput(forceBootstrap = true)
            }
            AutoConnectAction.NONE -> Unit
        }
    }

    fun clearError() {
        uiStateFlow.update { it.copy(errorMessage = null) }
    }

    fun connectWithCurrentPairingInput(forceBootstrap: Boolean = false) {
        manualDisconnectRequested = false
        val payload = uiStateFlow.value.pairingInput.trim()
        if (payload.isEmpty()) {
            uiStateFlow.update { it.copy(errorMessage = "Paste or scan the pairing payload first.") }
            return
        }

        runBusyAction {
            repository.connectWithPairingPayload(payload, forceBootstrap)
            repository.refreshThreads(uiStateFlow.value.threadFilterMode)
        }
    }

    fun reconnectSaved() {
        manualDisconnectRequested = false
        runBusyAction {
            repository.reconnectSaved()
            repository.refreshThreads(uiStateFlow.value.threadFilterMode)
        }
    }

    fun disconnect(clearSavedPairing: Boolean = false) {
        manualDisconnectRequested = true
        cancelAutoReconnect()
        runBusyAction {
            repository.disconnect(clearSavedPairing)
        }
    }

    fun refreshThreads() {
        runBusyAction("Loading threads...") {
            repository.refreshThreads(uiStateFlow.value.threadFilterMode)
        }
    }

    fun setThreadFilterMode(filterMode: ThreadFilterMode) {
        if (uiStateFlow.value.threadFilterMode == filterMode) {
            return
        }
        uiStateFlow.update { it.copy(threadFilterMode = filterMode) }
        runBusyAction("Loading threads...") {
            repository.refreshThreads(filterMode)
        }
    }

    fun toggleProjectGroup(groupKey: String) {
        uiStateFlow.update { current ->
            current.copy(
                collapsedProjectGroups = toggleProjectGroupCollapsed(current.collapsedProjectGroups, groupKey)
            )
        }
    }

    fun openThread(threadId: String) {
        threadSyncJob?.cancel()
        val immediateTitle = uiStateFlow.value.threads.firstOrNull { it.id == threadId }?.title
        uiStateFlow.update { current ->
            current.copy(
                selectedThreadId = threadId,
                selectedThreadTitle = immediateTitle,
                messages = emptyList(),
            )
        }
        viewModelScope.launch {
            val cachedSnapshot = repository.loadCachedThread(threadId)
            if (uiStateFlow.value.selectedThreadId != threadId) {
                return@launch
            }
            val threadTitle = uiStateFlow.value.threads.firstOrNull { it.id == threadId }?.title
                ?: cachedSnapshot?.threadTitle
            uiStateFlow.update { current ->
                current.copy(
                    selectedThreadTitle = threadTitle,
                    messages = cachedSnapshot?.messages ?: emptyList(),
                )
            }
            syncThreadMessages(
                threadId = threadId,
                fallbackThreadTitle = threadTitle,
                label = if (cachedSnapshot?.messages.isNullOrEmpty()) loadingMessagesLabel else syncingMessagesLabel,
            )
        }
    }

    fun closeThread() {
        threadSyncJob?.cancel()
        threadSyncJob = null
        uiStateFlow.update {
            it.copy(
                selectedThreadId = null,
                selectedThreadTitle = null,
                messages = emptyList(),
                isSyncingThreadMessages = false,
                threadSyncLabel = null,
            )
        }
    }

    fun createThread(preferredProjectPath: String? = null) {
        runBusyAction("Creating thread...") {
            val thread = repository.startThread(preferredProjectPath).markProjectPathAvailableForLocalList()
            repository.refreshThreads(uiStateFlow.value.threadFilterMode)
            uiStateFlow.update { current ->
                val mergedThreads = upsertThreadSummary(current.threads, thread)
                current.copy(
                    threads = mergedThreads,
                    selectedThreadId = thread.id,
                    selectedThreadTitle = mergedThreads.firstOrNull { it.id == thread.id }?.title
                        ?: thread.title.ifBlank { "Conversation" },
                    messages = emptyList(),
                )
            }
        }
    }

    fun sendMessage() {
        val currentState = uiStateFlow.value
        currentState.composerBlockedReason?.let { reason ->
            uiStateFlow.update { it.copy(errorMessage = reason) }
            return
        }

        val input = currentState.composerText.trim()
        if (input.isEmpty()) {
            return
        }

        runBusyAction("Sending message...") {
            val threadId = uiStateFlow.value.selectedThreadId ?: repository.startThread().id.also { newThreadId ->
                repository.refreshThreads(uiStateFlow.value.threadFilterMode)
                uiStateFlow.update { current ->
                    current.copy(
                        selectedThreadId = newThreadId,
                        selectedThreadTitle = current.threads.firstOrNull { it.id == newThreadId }?.title ?: "Conversation",
                    )
                }
            }

            repository.startTurn(threadId, input)
            val optimisticMessage = buildOptimisticUserChatMessage(
                threadId = threadId,
                text = input,
            )
            uiStateFlow.update { current ->
                val updatedMessages = current.messages + optimisticMessage
                current.copy(
                    composerText = "",
                    messages = updatedMessages,
                )
            }
            repository.persistThreadMessages(
                threadId = threadId,
                threadTitle = uiStateFlow.value.selectedThreadTitle,
                messages = uiStateFlow.value.messages,
            )
            markThreadStatus(threadId = threadId, status = "active", touchTimestamp = true)
        }
    }

    fun respondToApproval(accept: Boolean) {
        val request = uiStateFlow.value.pendingApproval ?: return
        runBusyAction("Sending approval...") {
            repository.respondToApproval(request, accept)
        }
    }

    fun loadRuntimeConfig() {
        viewModelScope.launch {
            uiStateFlow.update { it.copy(isLoadingRuntimeConfig = true) }
            try {
                repository.loadRuntimeConfig()
            } catch (_: Throwable) {
            } finally {
                uiStateFlow.update { it.copy(isLoadingRuntimeConfig = false) }
            }
        }
    }

    fun selectModel(modelId: String?) {
        viewModelScope.launch {
            repository.setSelectedModelId(modelId)
        }
    }

    fun selectReasoningEffort(effort: String?) {
        viewModelScope.launch {
            repository.setSelectedReasoningEffort(effort)
        }
    }

    private fun runBusyAction(label: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            uiStateFlow.update { it.copy(isBusy = true, busyLabel = label) }
            try {
                block()
            } catch (_: CancellationException) {
            } catch (error: Throwable) {
                handleRecoverableError(error.message ?: "Request failed.")
            } finally {
                uiStateFlow.update { it.copy(isBusy = false, busyLabel = null) }
            }
        }
    }

    private fun handleClientUpdate(update: ClientUpdate) {
        when (update) {
            is ClientUpdate.Connection -> {
                uiStateFlow.update {
                    it.copy(
                        connectionStatus = update.status,
                        connectionDetail = update.detail,
                        secureFingerprint = update.fingerprint ?: it.secureFingerprint,
                    )
                }
                if (update.status == ConnectionStatus.CONNECTED) {
                    cancelAutoReconnect()
                    manualDisconnectRequested = false
                    loadRuntimeConfig()
                } else if (
                    shouldAutoReconnect(
                        connectionStatus = update.status,
                        hasSavedPairing = uiStateFlow.value.hasSavedPairing,
                        manualDisconnectRequested = manualDisconnectRequested,
                        isAppInForeground = isAppInForeground,
                    )
                ) {
                    scheduleAutoReconnect()
                } else {
                    cancelAutoReconnect()
                }
            }

            is ClientUpdate.PairingAvailability -> {
                uiStateFlow.update {
                    it.copy(
                        hasSavedPairing = update.hasSavedPairing,
                        secureFingerprint = update.fingerprint,
                    )
                }
                if (!update.hasSavedPairing) {
                    cancelAutoReconnect()
                } else if (
                    shouldAutoReconnect(
                        connectionStatus = uiStateFlow.value.connectionStatus,
                        hasSavedPairing = true,
                        manualDisconnectRequested = manualDisconnectRequested,
                        isAppInForeground = isAppInForeground,
                    )
                ) {
                    scheduleAutoReconnect()
                }
            }

            is ClientUpdate.ThreadsLoaded -> {
                val knownGroupKeys = groupThreadsByProject(
                    threads = update.threads,
                    knownProjectPaths = update.knownProjectPaths.toSet(),
                ).map { it.groupKey }.toSet()
                uiStateFlow.update { current ->
                    current.copy(
                        threads = update.threads,
                        knownProjectPaths = update.knownProjectPaths,
                        collapsedProjectGroups = current.collapsedProjectGroups.intersect(knownGroupKeys),
                        selectedThreadTitle = update.threads.firstOrNull { it.id == current.selectedThreadId }?.title
                            ?: current.selectedThreadTitle,
                    )
                }
            }

            is ClientUpdate.ThreadLoaded -> {
                uiStateFlow.update { current ->
                    val mergedThreads = update.thread?.let { upsertThreadSummary(current.threads, it) } ?: current.threads
                    current.copy(
                        threads = mergedThreads,
                        selectedThreadTitle = update.thread?.title
                            ?: mergedThreads.firstOrNull { it.id == current.selectedThreadId }?.title
                            ?: current.selectedThreadTitle,
                        messages = update.messages,
                    )
                }
            }

            is ClientUpdate.RuntimeConfigLoaded -> {
                uiStateFlow.update {
                    it.copy(
                        availableModels = update.models,
                        selectedModelId = update.selectedModelId,
                        selectedReasoningEffort = update.selectedReasoningEffort,
                    )
                }
            }

            is ClientUpdate.SessionContextLoaded -> {
                uiStateFlow.update {
                    it.copy(hostWorkingDirectory = update.hostWorkingDirectory)
                }
            }

            is ClientUpdate.ThreadStatusChanged -> {
                markThreadStatus(
                    threadId = update.threadId,
                    status = update.status,
                    touchTimestamp = update.status == "active",
                )
            }

            is ClientUpdate.AssistantDelta -> {
                val selectedThreadId = uiStateFlow.value.selectedThreadId
                if (update.threadId != null && selectedThreadId != null && update.threadId != selectedThreadId) {
                    return
                }
                uiStateFlow.update { current ->
                    current.copy(
                        messages = applyAssistantDeltaUpdate(
                            current.messages,
                            current.selectedThreadId,
                            update,
                        )
                    )
                }
            }

            is ClientUpdate.AssistantCompleted -> {
                uiStateFlow.update { current ->
                    current.copy(
                        messages = applyAssistantCompletionUpdate(
                            current.messages,
                            current.selectedThreadId,
                            update,
                        )
                    )
                }
                persistSelectedThreadMessagesIfVisible(update.threadId)
            }

            is ClientUpdate.ApprovalRequested -> {
                uiStateFlow.update { it.copy(pendingApproval = update.request) }
            }

            ClientUpdate.ApprovalCleared -> {
                uiStateFlow.update { it.copy(pendingApproval = null) }
            }

            is ClientUpdate.TurnCompleted -> {
                update.threadId?.let { threadId ->
                    markThreadStatus(threadId = threadId, status = "idle", touchTimestamp = false)
                }
                val selectedThreadId = uiStateFlow.value.selectedThreadId
                if (
                    selectedThreadId != null
                    && (
                        update.threadId == null
                            || update.threadId == selectedThreadId
                            || uiStateFlow.value.messages.any { it.isStreaming }
                        )
                ) {
                    syncThreadMessages(
                        threadId = selectedThreadId,
                        fallbackThreadTitle = uiStateFlow.value.selectedThreadTitle,
                        label = syncingMessagesLabel,
                    )
                }
                refreshThreadsInBackground()
            }

            is ClientUpdate.Error -> {
                handleRecoverableError(update.message)
            }
        }
    }

    private fun handleRecoverableError(message: String) {
        if (shouldIgnoreRecoverableErrorMessage(message)) {
            return
        }
        if (shouldPresentBlockingErrorDialog(message)) {
            uiStateFlow.update { it.copy(errorMessage = message) }
        } else {
            uiStateFlow.update { it.copy(connectionDetail = message) }
        }
    }

    private fun scheduleAutoReconnect() {
        if (autoReconnectJob?.isActive == true) {
            return
        }
        autoReconnectJob = viewModelScope.launch {
            while (
                shouldAutoReconnect(
                    connectionStatus = uiStateFlow.value.connectionStatus,
                    hasSavedPairing = uiStateFlow.value.hasSavedPairing,
                    manualDisconnectRequested = manualDisconnectRequested,
                    isAppInForeground = isAppInForeground,
                )
            ) {
                uiStateFlow.update {
                    it.copy(connectionDetail = "Connection lost. Reconnecting...")
                }
                try {
                    repository.reconnectSaved()
                    repository.refreshThreads(uiStateFlow.value.threadFilterMode)
                } catch (_: CancellationException) {
                    return@launch
                } catch (error: Throwable) {
                    handleRecoverableError(error.message ?: "Reconnect failed.")
                }
                if (
                    !shouldAutoReconnect(
                        connectionStatus = uiStateFlow.value.connectionStatus,
                        hasSavedPairing = uiStateFlow.value.hasSavedPairing,
                        manualDisconnectRequested = manualDisconnectRequested,
                        isAppInForeground = isAppInForeground,
                    )
                ) {
                    break
                }
                delay(autoReconnectIntervalMs)
            }
        }
    }

    private fun cancelAutoReconnect() {
        autoReconnectJob?.cancel()
        autoReconnectJob = null
    }

    private fun refreshThreadsInBackground() {
        viewModelScope.launch {
            runCatching {
                repository.refreshThreads(uiStateFlow.value.threadFilterMode)
            }
        }
    }

    private fun syncThreadMessages(
        threadId: String,
        fallbackThreadTitle: String?,
        label: String,
    ) {
        threadSyncJob?.cancel()
        threadSyncJob = viewModelScope.launch {
            uiStateFlow.update {
                it.copy(
                    isSyncingThreadMessages = true,
                    threadSyncLabel = label,
                )
            }
            try {
                val snapshot = repository.syncThreadChat(threadId, fallbackThreadTitle)
                if (uiStateFlow.value.selectedThreadId != threadId || snapshot == null) {
                    return@launch
                }
                uiStateFlow.update { current ->
                    current.copy(
                        selectedThreadTitle = snapshot.threadTitle ?: current.selectedThreadTitle,
                        messages = snapshot.messages,
                    )
                }
            } catch (_: CancellationException) {
            } catch (error: Throwable) {
                handleRecoverableError(error.message ?: "Failed to sync thread messages.")
            } finally {
                if (uiStateFlow.value.selectedThreadId == threadId) {
                    uiStateFlow.update {
                        it.copy(
                            isSyncingThreadMessages = false,
                            threadSyncLabel = null,
                        )
                    }
                }
            }
        }
    }

    private fun persistSelectedThreadMessagesIfVisible(threadId: String?) {
        val selectedThreadId = uiStateFlow.value.selectedThreadId ?: return
        if (threadId != null && threadId != selectedThreadId) {
            return
        }

        val state = uiStateFlow.value
        viewModelScope.launch {
            repository.persistThreadMessages(
                threadId = selectedThreadId,
                threadTitle = state.selectedThreadTitle,
                messages = state.messages,
            )
        }
    }

    private fun markThreadStatus(threadId: String, status: String?, touchTimestamp: Boolean) {
        uiStateFlow.update { current ->
            val updatedThreads = current.threads.map { thread ->
                if (thread.id != threadId) {
                    thread
                } else {
                    thread.copy(
                        status = status,
                        updatedAtEpochMs = if (touchTimestamp) System.currentTimeMillis() else thread.updatedAtEpochMs,
                    )
                }
            }
            current.copy(
                threads = sortThreadsByRecentActivity(updatedThreads),
                selectedThreadTitle = updatedThreads.firstOrNull { it.id == current.selectedThreadId }?.title
                    ?: current.selectedThreadTitle,
            )
        }
    }
}

private fun ThreadSummary.markProjectPathAvailableForLocalList(): ThreadSummary {
    return if (normalizedProjectPath != null) {
        copy(isProjectPathAvailable = true)
    } else {
        this
    }
}

internal fun applyAssistantDeltaUpdate(
    messages: List<ConversationMessage>,
    selectedThreadId: String?,
    update: ClientUpdate.AssistantDelta,
): List<ConversationMessage> {
    val threadId = update.threadId ?: selectedThreadId ?: return messages
    val normalizedTurnId = normalizeAssistantIdentifier(update.turnId)
    val normalizedItemId = normalizeAssistantIdentifier(update.itemId)
    val exactItemIndex = normalizedItemId?.let { itemId ->
        messages.indexOfLast { message ->
            message.role == ConversationRole.ASSISTANT
                && normalizeAssistantIdentifier(message.itemId) == itemId
        }
    } ?: -1
    val rebindStreamingIndex = if (exactItemIndex < 0 && normalizedItemId != null && normalizedTurnId != null) {
        messages.indexOfLast { message ->
            message.role == ConversationRole.ASSISTANT
                && message.isStreaming
                && normalizeAssistantIdentifier(message.turnId) == normalizedTurnId
                && normalizeAssistantIdentifier(message.itemId) == null
        }
    } else {
        -1
    }
    val turnStreamingIndex = if (exactItemIndex < 0 && rebindStreamingIndex < 0 && normalizedTurnId != null) {
        messages.indexOfLast { message ->
            message.role == ConversationRole.ASSISTANT
                && message.isStreaming
                && normalizeAssistantIdentifier(message.turnId) == normalizedTurnId
                && (normalizedItemId == null || normalizeAssistantIdentifier(message.itemId) == normalizedItemId)
        }
    } else {
        -1
    }
    val targetIndex = listOf(exactItemIndex, rebindStreamingIndex, turnStreamingIndex).firstOrNull { it >= 0 } ?: -1
    if (targetIndex >= 0) {
        val updated = messages.toMutableList()
        val message = updated[targetIndex]
        updated[targetIndex] = message.copy(
            text = mergeAssistantDeltaText(message.text, update.delta),
            turnId = normalizedTurnId ?: message.turnId,
            itemId = normalizedItemId ?: message.itemId,
            isStreaming = true,
        )
        return updated
    }
    return messages + ConversationMessage(
        id = normalizedItemId ?: UUID.randomUUID().toString(),
        threadId = threadId,
        role = ConversationRole.ASSISTANT,
        kind = ConversationKind.CHAT,
        text = update.delta,
        createdAtEpochMs = System.currentTimeMillis(),
        turnId = normalizedTurnId,
        itemId = normalizedItemId,
        isStreaming = true,
    )
}

internal fun applyAssistantCompletionUpdate(
    messages: List<ConversationMessage>,
    selectedThreadId: String?,
    update: ClientUpdate.AssistantCompleted,
): List<ConversationMessage> {
    val threadId = update.threadId ?: selectedThreadId ?: return messages
    val normalizedTurnId = normalizeAssistantIdentifier(update.turnId)
    val normalizedItemId = normalizeAssistantIdentifier(update.itemId)
    val exactItemIndex = normalizedItemId?.let { itemId ->
        messages.indexOfLast { message ->
            message.role == ConversationRole.ASSISTANT
                && normalizeAssistantIdentifier(message.itemId) == itemId
        }
    } ?: -1
    val rebindStreamingIndex = if (exactItemIndex < 0 && normalizedTurnId != null) {
        messages.indexOfLast { message ->
            message.role == ConversationRole.ASSISTANT
                && message.isStreaming
                && normalizeAssistantIdentifier(message.turnId) == normalizedTurnId
                && (normalizedItemId == null || normalizeAssistantIdentifier(message.itemId) == null)
        }
    } else {
        -1
    }
    val turnIndex = if (exactItemIndex < 0 && rebindStreamingIndex < 0 && normalizedTurnId != null) {
        messages.indexOfLast { message ->
            message.role == ConversationRole.ASSISTANT
                && normalizeAssistantIdentifier(message.turnId) == normalizedTurnId
        }
    } else {
        -1
    }
    val fallbackStreamingIndex = if (exactItemIndex < 0 && rebindStreamingIndex < 0 && turnIndex < 0) {
        messages.indexOfLast { message ->
            message.role == ConversationRole.ASSISTANT && message.isStreaming
        }
    } else {
        -1
    }
    val targetIndex = listOf(exactItemIndex, rebindStreamingIndex, turnIndex, fallbackStreamingIndex)
        .firstOrNull { it >= 0 } ?: -1
    if (targetIndex >= 0) {
        val updated = messages.toMutableList()
        val message = updated[targetIndex]
        updated[targetIndex] = message.copy(
            text = update.text,
            turnId = normalizedTurnId ?: message.turnId,
            itemId = normalizedItemId ?: message.itemId,
            isStreaming = false,
        )
        return updated
    }
    return messages + ConversationMessage(
        id = normalizedItemId ?: UUID.randomUUID().toString(),
        threadId = threadId,
        role = ConversationRole.ASSISTANT,
        kind = ConversationKind.CHAT,
        text = update.text,
        createdAtEpochMs = System.currentTimeMillis(),
        turnId = normalizedTurnId,
        itemId = normalizedItemId,
        isStreaming = false,
    )
}

internal fun mergeAssistantDeltaText(existingText: String, incomingDelta: String): String {
    if (existingText.isEmpty()) {
        return incomingDelta
    }
    if (incomingDelta == existingText) {
        return existingText
    }
    if (existingText.endsWith(incomingDelta)) {
        return existingText
    }
    if (incomingDelta.length > existingText.length && incomingDelta.startsWith(existingText)) {
        return incomingDelta
    }
    if (existingText.length > incomingDelta.length && existingText.startsWith(incomingDelta)) {
        return existingText
    }

    val maxOverlap = minOf(existingText.length, incomingDelta.length)
    for (overlap in maxOverlap downTo 1) {
        if (existingText.takeLast(overlap) == incomingDelta.take(overlap)) {
            return existingText + incomingDelta.drop(overlap)
        }
    }

    return existingText + incomingDelta
}

private fun normalizeAssistantIdentifier(value: String?): String? {
    val trimmed = value?.trim().orEmpty()
    return trimmed.ifEmpty { null }
}

private fun Uri.extractPairingPayload(): String? {
    return getQueryParameter("payload")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
}

fun shouldIgnoreRecoverableErrorMessage(message: String): Boolean {
    val normalized = message.trim().lowercase()
    if (normalized.isEmpty()) {
        return true
    }

    val ignoredMarkers = listOf(
        "standalonecoroutine was cancelled",
        "job was cancelled",
        "was cancelled",
        "was canceled",
        "cancelled",
        "canceled",
    )
    return ignoredMarkers.any { normalized.contains(it) }
}

fun shouldPresentBlockingErrorDialog(message: String): Boolean {
    val normalized = message.trim().lowercase()
    if (normalized.isEmpty()) {
        return false
    }

    val nonBlockingMarkers = listOf(
        "disconnected",
        "relay disconnected",
        "reconnect",
        "secure session is not ready yet",
        "failed to process relay message",
        "secure envelope",
        "socket closed",
        "not connected.",
        "cancelled",
        "canceled",
    )
    if (nonBlockingMarkers.any { normalized.contains(it) }) {
        return false
    }

    return true
}

fun shouldAutoReconnect(
    connectionStatus: ConnectionStatus,
    hasSavedPairing: Boolean,
    manualDisconnectRequested: Boolean,
    isAppInForeground: Boolean,
): Boolean {
    return connectionStatus == ConnectionStatus.DISCONNECTED
        && hasSavedPairing
        && !manualDisconnectRequested
        && isAppInForeground
}
