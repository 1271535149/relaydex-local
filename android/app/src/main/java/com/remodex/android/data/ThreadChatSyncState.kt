package io.relaydex.android.data

import io.relaydex.android.model.ConversationKind
import io.relaydex.android.model.ConversationMessage
import io.relaydex.android.model.ConversationRole
import io.relaydex.android.model.ThreadChatCheckpoint
import io.relaydex.android.model.ThreadChatSnapshot
import io.relaydex.android.model.ThreadChatSyncMode
import io.relaydex.android.model.ThreadChatSyncResult
import java.util.UUID

internal const val threadChatCacheVersion = 1

private const val optimisticUserMessagePrefix = "local-user-"
private const val optimisticAssistantMessagePrefix = "local-assistant-"

fun buildOptimisticUserChatMessage(
    threadId: String,
    text: String,
    createdAtEpochMs: Long = System.currentTimeMillis(),
): ConversationMessage {
    return ConversationMessage(
        id = "$optimisticUserMessagePrefix${UUID.randomUUID()}",
        threadId = threadId,
        role = ConversationRole.USER,
        kind = ConversationKind.CHAT,
        text = text,
        createdAtEpochMs = createdAtEpochMs,
    )
}

fun filterCacheableChatMessages(messages: List<ConversationMessage>): List<ConversationMessage> {
    return messages
        .filter { message ->
            message.kind == ConversationKind.CHAT
                && (message.role == ConversationRole.USER || message.role == ConversationRole.ASSISTANT)
        }
        .sortedWith(compareBy<ConversationMessage> { it.createdAtEpochMs }.thenBy { it.id })
}

fun buildThreadChatSnapshot(
    threadId: String,
    threadTitle: String?,
    checkpoint: ThreadChatCheckpoint?,
    messages: List<ConversationMessage>,
    lastSyncedAtEpochMs: Long,
): ThreadChatSnapshot {
    return ThreadChatSnapshot(
        cacheVersion = threadChatCacheVersion,
        threadId = threadId,
        threadTitle = threadTitle?.trim()?.takeIf { it.isNotEmpty() },
        lastSyncedAtEpochMs = lastSyncedAtEpochMs,
        checkpoint = checkpoint,
        messages = filterCacheableChatMessages(messages),
    )
}

fun applyThreadChatSyncSnapshot(
    existingSnapshot: ThreadChatSnapshot?,
    syncResult: ThreadChatSyncResult,
    fallbackThreadTitle: String?,
    syncedAtEpochMs: Long = System.currentTimeMillis(),
): ThreadChatSnapshot? {
    val normalizedExisting = existingSnapshot?.copy(
        threadTitle = resolveThreadTitle(
            preferredTitle = fallbackThreadTitle,
            syncTitle = null,
            existingTitle = existingSnapshot.threadTitle,
        ),
        messages = filterCacheableChatMessages(existingSnapshot.messages),
    )
    if (!syncResult.rolloutAvailable) {
        return normalizedExisting
    }

    val resolvedThreadId = syncResult.thread?.id
        ?: normalizedExisting?.threadId
        ?: syncResult.messages.firstOrNull()?.threadId
        ?: return normalizedExisting
    val resolvedThreadTitle = resolveThreadTitle(
        preferredTitle = fallbackThreadTitle,
        syncTitle = syncResult.thread?.title,
        existingTitle = normalizedExisting?.threadTitle,
    )
    val incomingMessages = filterCacheableChatMessages(syncResult.messages)
    val mergedMessages = when (syncResult.mode) {
        ThreadChatSyncMode.REBASE -> incomingMessages
        ThreadChatSyncMode.APPEND -> mergeSyncedChatMessages(normalizedExisting?.messages.orEmpty(), incomingMessages)
    }
    return buildThreadChatSnapshot(
        threadId = resolvedThreadId,
        threadTitle = resolvedThreadTitle,
        checkpoint = syncResult.checkpoint,
        messages = mergedMessages,
        lastSyncedAtEpochMs = syncedAtEpochMs,
    )
}

private fun mergeSyncedChatMessages(
    existingMessages: List<ConversationMessage>,
    incomingMessages: List<ConversationMessage>,
): List<ConversationMessage> {
    val merged = existingMessages.toMutableList()
    for (incoming in incomingMessages) {
        val exactIndex = merged.indexOfFirst { message -> message.id == incoming.id }
        if (exactIndex >= 0) {
            merged[exactIndex] = merged[exactIndex].mergeWithSynced(incoming)
            continue
        }

        val provisionalIndex = merged.indexOfLast { message -> canReplaceProvisionalMessage(message, incoming) }
        if (provisionalIndex >= 0) {
            merged[provisionalIndex] = merged[provisionalIndex].mergeWithSynced(incoming)
            continue
        }

        merged += incoming
    }

    return filterCacheableChatMessages(merged)
}

private fun canReplaceProvisionalMessage(
    existingMessage: ConversationMessage,
    incomingMessage: ConversationMessage,
): Boolean {
    if (existingMessage.threadId != incomingMessage.threadId) {
        return false
    }
    if (existingMessage.role != incomingMessage.role) {
        return false
    }
    if (existingMessage.kind != ConversationKind.CHAT || incomingMessage.kind != ConversationKind.CHAT) {
        return false
    }
    if (existingMessage.text != incomingMessage.text) {
        return false
    }

    return when (incomingMessage.role) {
        ConversationRole.USER -> existingMessage.id.startsWith(optimisticUserMessagePrefix)
        ConversationRole.ASSISTANT -> {
            existingMessage.isStreaming
                || existingMessage.turnId != null
                || existingMessage.itemId != null
                || existingMessage.id.startsWith(optimisticAssistantMessagePrefix)
        }

        ConversationRole.SYSTEM -> false
    }
}

private fun ConversationMessage.mergeWithSynced(incoming: ConversationMessage): ConversationMessage {
    return incoming.copy(
        turnId = incoming.turnId ?: turnId,
        itemId = incoming.itemId ?: itemId,
        isStreaming = false,
    )
}

private fun resolveThreadTitle(
    preferredTitle: String?,
    syncTitle: String?,
    existingTitle: String?,
): String? {
    val normalizedPreferred = preferredTitle?.trim()?.takeIf { it.isNotEmpty() }
    if (normalizedPreferred != null) {
        return normalizedPreferred
    }

    val normalizedSync = syncTitle?.trim()?.takeIf { it.isNotEmpty() && it != "Conversation" }
    if (normalizedSync != null) {
        return normalizedSync
    }

    val normalizedExisting = existingTitle?.trim()?.takeIf { it.isNotEmpty() }
    if (normalizedExisting != null) {
        return normalizedExisting
    }

    return syncTitle?.trim()?.takeIf { it.isNotEmpty() }
}
