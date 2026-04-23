package io.relaydex.android

import io.relaydex.android.data.ThreadChatCacheStore
import io.relaydex.android.data.applyThreadChatSyncSnapshot
import io.relaydex.android.data.buildOptimisticUserChatMessage
import io.relaydex.android.data.filterCacheableChatMessages
import io.relaydex.android.model.ConversationKind
import io.relaydex.android.model.ConversationMessage
import io.relaydex.android.model.ConversationRole
import io.relaydex.android.model.ThreadChatCheckpoint
import io.relaydex.android.model.ThreadChatSnapshot
import io.relaydex.android.model.ThreadChatSyncMode
import io.relaydex.android.model.ThreadChatSyncResult
import io.relaydex.android.model.ThreadSummary
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadChatSyncBehaviorTest {
    @Test
    fun `append sync replaces optimistic user message and appends assistant reply`() {
        val existingSnapshot = ThreadChatSnapshot(
            cacheVersion = 1,
            threadId = "thread-1",
            threadTitle = "Conversation",
            lastSyncedAtEpochMs = 10L,
            checkpoint = ThreadChatCheckpoint(
                rolloutPath = "D:/sessions/rollout-1.jsonl",
                offsetBytes = 100L,
            ),
            messages = listOf(
                buildOptimisticUserChatMessage(
                    threadId = "thread-1",
                    text = "Need help",
                    createdAtEpochMs = 11L,
                )
            ),
        )

        val updated = applyThreadChatSyncSnapshot(
            existingSnapshot = existingSnapshot,
            syncResult = ThreadChatSyncResult(
                thread = ThreadSummary(
                    id = "thread-1",
                    title = "Conversation",
                    preview = null,
                    cwd = "D:/work/project",
                    createdAtEpochMs = null,
                    updatedAtEpochMs = null,
                    status = null,
                ),
                messages = listOf(
                    message(
                        id = "rollout-user-1",
                        role = ConversationRole.USER,
                        text = "Need help",
                        createdAtEpochMs = 12L,
                    ),
                    message(
                        id = "rollout-assistant-1",
                        role = ConversationRole.ASSISTANT,
                        text = "Here you go",
                        createdAtEpochMs = 13L,
                    ),
                ),
                checkpoint = ThreadChatCheckpoint(
                    rolloutPath = "D:/sessions/rollout-1.jsonl",
                    offsetBytes = 200L,
                ),
                mode = ThreadChatSyncMode.APPEND,
                rolloutAvailable = true,
            ),
            fallbackThreadTitle = "Conversation",
            syncedAtEpochMs = 99L,
        )

        assertNotNull(updated)
        assertEquals(listOf("rollout-user-1", "rollout-assistant-1"), updated!!.messages.map { it.id })
        assertEquals(listOf("Need help", "Here you go"), updated.messages.map { it.text })
        assertEquals(200L, updated.checkpoint?.offsetBytes)
        assertEquals(99L, updated.lastSyncedAtEpochMs)
    }

    @Test
    fun `rollout unavailable keeps cached snapshot untouched`() {
        val existingSnapshot = ThreadChatSnapshot(
            cacheVersion = 1,
            threadId = "thread-2",
            threadTitle = "Cached thread",
            lastSyncedAtEpochMs = 20L,
            checkpoint = ThreadChatCheckpoint(
                rolloutPath = "D:/sessions/rollout-2.jsonl",
                offsetBytes = 42L,
            ),
            messages = listOf(
                message(
                    id = "cached-user-1",
                    role = ConversationRole.USER,
                    text = "Cached question",
                    createdAtEpochMs = 21L,
                )
            ),
        )

        val updated = applyThreadChatSyncSnapshot(
            existingSnapshot = existingSnapshot,
            syncResult = ThreadChatSyncResult(
                thread = null,
                messages = emptyList(),
                checkpoint = existingSnapshot.checkpoint,
                mode = ThreadChatSyncMode.APPEND,
                rolloutAvailable = false,
            ),
            fallbackThreadTitle = "Cached thread",
            syncedAtEpochMs = 99L,
        )

        assertEquals(existingSnapshot, updated)
    }

    @Test
    fun `cacheable message filter keeps only user and assistant chat messages`() {
        val filtered = filterCacheableChatMessages(
            listOf(
                message(
                    id = "user-chat",
                    role = ConversationRole.USER,
                    text = "hello",
                    kind = ConversationKind.CHAT,
                    createdAtEpochMs = 1L,
                ),
                message(
                    id = "assistant-chat",
                    role = ConversationRole.ASSISTANT,
                    text = "hi",
                    kind = ConversationKind.CHAT,
                    createdAtEpochMs = 2L,
                ),
                message(
                    id = "system-plan",
                    role = ConversationRole.SYSTEM,
                    text = "plan",
                    kind = ConversationKind.PLAN,
                    createdAtEpochMs = 3L,
                ),
            )
        )

        assertEquals(listOf("user-chat", "assistant-chat"), filtered.map { it.id })
    }

    @Test
    fun `thread chat cache store ignores corrupted cache files`() {
        val tempDirectory = Files.createTempDirectory("thread-chat-cache-test").toFile()
        val store = ThreadChatCacheStore(tempDirectory)
        val snapshot = ThreadChatSnapshot(
            cacheVersion = 1,
            threadId = "thread-3",
            threadTitle = "Persisted",
            lastSyncedAtEpochMs = 30L,
            checkpoint = ThreadChatCheckpoint(
                rolloutPath = "D:/sessions/rollout-3.jsonl",
                offsetBytes = 300L,
            ),
            messages = listOf(
                message(
                    id = "persisted-user-1",
                    role = ConversationRole.USER,
                    text = "Persist me",
                    createdAtEpochMs = 31L,
                )
            ),
        )

        store.save(snapshot)
        assertEquals(snapshot, store.load("thread-3"))

        store.cacheFileForThread("thread-3").writeText("{broken", Charsets.UTF_8)

        assertNull(store.load("thread-3"))
        assertTrue(store.cacheFileForThread("thread-3").exists())
        assertFalse(store.cacheFileForThread("missing-thread").exists())
    }

    private fun message(
        id: String,
        role: ConversationRole,
        text: String,
        kind: ConversationKind = ConversationKind.CHAT,
        createdAtEpochMs: Long,
    ): ConversationMessage {
        return ConversationMessage(
            id = id,
            threadId = "thread-1",
            role = role,
            kind = kind,
            text = text,
            createdAtEpochMs = createdAtEpochMs,
        )
    }
}
