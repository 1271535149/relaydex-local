package io.relaydex.android.data

import android.content.Context
import io.relaydex.android.model.ApprovalRequest
import io.relaydex.android.model.ClientUpdate
import io.relaydex.android.model.ConversationMessage
import io.relaydex.android.model.ModelOption
import io.relaydex.android.model.ThreadChatSnapshot
import io.relaydex.android.model.ThreadFilterMode
import io.relaydex.android.model.ThreadSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.SharedFlow

class RemodexRepository(context: Context) {
    private val persistence = RemodexPersistence(context.applicationContext)
    private val threadChatCacheStore = ThreadChatCacheStore(
        baseDirectory = context.applicationContext.filesDir.resolve("thread-chat-cache"),
    )
    private val client = RemodexClient(persistence)

    val updates: SharedFlow<ClientUpdate> = client.updates

    fun hasSavedPairing(): Boolean = client.hasSavedPairing()

    fun currentFingerprint(): String? = client.currentFingerprint()

    suspend fun connectWithPairingPayload(rawPayload: String, forceBootstrap: Boolean = false) {
        client.connectWithPairingPayload(rawPayload, forceBootstrap)
    }

    suspend fun reconnectSaved() {
        client.reconnectSaved()
    }

    suspend fun disconnect(clearSavedPairing: Boolean = false) {
        client.disconnect(clearSavedPairing)
    }

    suspend fun refreshThreads(filterMode: ThreadFilterMode = ThreadFilterMode.CURRENT_PROJECT): List<ThreadSummary> {
        return client.listThreads(filterMode = filterMode)
    }

    suspend fun startThread(preferredProjectPath: String? = null): ThreadSummary =
        client.startThread(preferredProjectPath)

    suspend fun loadThread(threadId: String): Pair<ThreadSummary?, List<ConversationMessage>> {
        return client.loadThread(threadId)
    }

    suspend fun loadCachedThread(threadId: String): ThreadChatSnapshot? {
        return withContext(Dispatchers.IO) {
            threadChatCacheStore.load(threadId)
        }
    }

    suspend fun syncThreadChat(threadId: String, fallbackThreadTitle: String?): ThreadChatSnapshot? {
        val existingSnapshot = withContext(Dispatchers.IO) {
            threadChatCacheStore.load(threadId)
        }
        val syncResult = client.syncThreadChat(
            threadId = threadId,
            checkpoint = existingSnapshot?.checkpoint,
            fallbackThreadTitle = fallbackThreadTitle ?: existingSnapshot?.threadTitle,
        )
        val updatedSnapshot = applyThreadChatSyncSnapshot(
            existingSnapshot = existingSnapshot,
            syncResult = syncResult,
            fallbackThreadTitle = fallbackThreadTitle,
        ) ?: return null
        withContext(Dispatchers.IO) {
            threadChatCacheStore.save(updatedSnapshot)
        }
        return updatedSnapshot
    }

    suspend fun persistThreadMessages(
        threadId: String,
        threadTitle: String?,
        messages: List<ConversationMessage>,
    ) {
        withContext(Dispatchers.IO) {
            val existingSnapshot = threadChatCacheStore.load(threadId)
            threadChatCacheStore.save(
                buildThreadChatSnapshot(
                    threadId = threadId,
                    threadTitle = threadTitle ?: existingSnapshot?.threadTitle,
                    checkpoint = existingSnapshot?.checkpoint,
                    messages = messages,
                    lastSyncedAtEpochMs = existingSnapshot?.lastSyncedAtEpochMs ?: 0L,
                )
            )
        }
    }

    suspend fun startTurn(threadId: String, userInput: String) {
        client.startTurn(threadId, userInput)
    }

    suspend fun loadRuntimeConfig() {
        client.loadRuntimeConfig()
    }

    suspend fun setSelectedModelId(modelId: String?) {
        client.setSelectedModelId(modelId)
    }

    suspend fun setSelectedReasoningEffort(effort: String?) {
        client.setSelectedReasoningEffort(effort)
    }

    suspend fun respondToApproval(request: ApprovalRequest, accept: Boolean) {
        client.respondToApproval(request, accept)
    }
}
