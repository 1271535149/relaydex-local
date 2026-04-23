package io.relaydex.android.data

import io.relaydex.android.model.ConversationKind
import io.relaydex.android.model.ConversationMessage
import io.relaydex.android.model.ConversationRole
import io.relaydex.android.model.ThreadChatCheckpoint
import io.relaydex.android.model.ThreadChatSnapshot
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ThreadChatCacheStore(
    private val baseDirectory: File,
) {
    fun load(threadId: String): ThreadChatSnapshot? {
        val cacheFile = cacheFileForThread(threadId)
        if (!cacheFile.isFile) {
            return null
        }

        return runCatching {
            decodeSnapshot(JSONObject(cacheFile.readText(Charsets.UTF_8)))
        }.getOrNull()
    }

    fun save(snapshot: ThreadChatSnapshot) {
        baseDirectory.mkdirs()
        cacheFileForThread(snapshot.threadId).writeText(encodeSnapshot(snapshot).toString(), Charsets.UTF_8)
    }

    fun cacheFileForThread(threadId: String): File {
        return File(baseDirectory, "${sanitizeThreadId(threadId)}.json")
    }

    private fun encodeSnapshot(snapshot: ThreadChatSnapshot): JSONObject {
        return JSONObject()
            .put("cacheVersion", snapshot.cacheVersion)
            .put("threadId", snapshot.threadId)
            .put("threadTitle", snapshot.threadTitle)
            .put("lastSyncedAtEpochMs", snapshot.lastSyncedAtEpochMs)
            .put(
                "checkpoint",
                snapshot.checkpoint?.let { checkpoint ->
                    JSONObject()
                        .put("rolloutPath", checkpoint.rolloutPath)
                        .put("offsetBytes", checkpoint.offsetBytes)
                } ?: JSONObject.NULL
            )
            .put(
                "messages",
                JSONArray().apply {
                    snapshot.messages.forEach { message ->
                        put(
                            JSONObject()
                                .put("id", message.id)
                                .put("threadId", message.threadId)
                                .put("role", message.role.name)
                                .put("kind", message.kind.name)
                                .put("text", message.text)
                                .put("createdAtEpochMs", message.createdAtEpochMs)
                                .put("turnId", message.turnId)
                                .put("itemId", message.itemId)
                                .put("isStreaming", message.isStreaming)
                        )
                    }
                }
            )
    }

    private fun decodeSnapshot(json: JSONObject): ThreadChatSnapshot? {
        val threadId = json.optString("threadId").trim()
        if (threadId.isEmpty()) {
            return null
        }

        val messages = mutableListOf<ConversationMessage>()
        val rawMessages = json.optJSONArray("messages") ?: JSONArray()
        for (index in 0 until rawMessages.length()) {
            val messageObject = rawMessages.optJSONObject(index) ?: continue
            val role = decodeConversationRole(messageObject.optString("role")) ?: continue
            val kind = decodeConversationKind(messageObject.optString("kind")) ?: continue
            val messageThreadId = messageObject.optString("threadId").trim().ifEmpty { threadId }
            val messageId = messageObject.optString("id").trim()
            if (messageId.isEmpty()) {
                continue
            }

            messages += ConversationMessage(
                id = messageId,
                threadId = messageThreadId,
                role = role,
                kind = kind,
                text = messageObject.optString("text"),
                createdAtEpochMs = messageObject.optLong("createdAtEpochMs", 0L),
                turnId = messageObject.optString("turnId").trim().takeIf { it.isNotEmpty() },
                itemId = messageObject.optString("itemId").trim().takeIf { it.isNotEmpty() },
                isStreaming = messageObject.optBoolean("isStreaming", false),
            )
        }

        val checkpoint = json.optJSONObject("checkpoint")?.let { checkpointObject ->
            val rolloutPath = checkpointObject.optString("rolloutPath").trim()
            if (rolloutPath.isEmpty()) {
                null
            } else {
                ThreadChatCheckpoint(
                    rolloutPath = rolloutPath,
                    offsetBytes = checkpointObject.optLong("offsetBytes", 0L),
                )
            }
        }

        return ThreadChatSnapshot(
            cacheVersion = json.optInt("cacheVersion", threadChatCacheVersion),
            threadId = threadId,
            threadTitle = json.optString("threadTitle").trim().takeIf { it.isNotEmpty() },
            lastSyncedAtEpochMs = json.optLong("lastSyncedAtEpochMs", 0L),
            checkpoint = checkpoint,
            messages = filterCacheableChatMessages(messages),
        )
    }

    private fun decodeConversationRole(rawValue: String): ConversationRole? {
        return runCatching { ConversationRole.valueOf(rawValue.trim().uppercase()) }.getOrNull()
    }

    private fun decodeConversationKind(rawValue: String): ConversationKind? {
        return runCatching { ConversationKind.valueOf(rawValue.trim().uppercase()) }.getOrNull()
    }

    private fun sanitizeThreadId(threadId: String): String {
        return threadId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    }
}
