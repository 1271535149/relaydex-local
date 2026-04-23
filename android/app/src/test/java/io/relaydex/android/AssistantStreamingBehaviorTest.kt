package io.relaydex.android

import io.relaydex.android.model.ClientUpdate
import io.relaydex.android.model.ConversationKind
import io.relaydex.android.model.ConversationMessage
import io.relaydex.android.model.ConversationRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantStreamingBehaviorTest {
    @Test
    fun `assistant delta treats cumulative snapshots as replacement instead of duplication`() {
        val updated = applyAssistantDeltaUpdate(
            messages = listOf(
                assistantMessage(
                    id = "assistant-1",
                    text = "Hello",
                    turnId = "turn-1",
                    itemId = null,
                    isStreaming = true,
                )
            ),
            selectedThreadId = "thread-1",
            update = ClientUpdate.AssistantDelta(
                threadId = "thread-1",
                turnId = "turn-1",
                itemId = "item-1",
                delta = "Hello world",
            ),
        )

        assertEquals(1, updated.size)
        assertEquals("Hello world", updated.single().text)
        assertEquals("item-1", updated.single().itemId)
        assertTrue(updated.single().isStreaming)
    }

    @Test
    fun `assistant delta creates a new row when a different item starts in the same turn`() {
        val updated = applyAssistantDeltaUpdate(
            messages = listOf(
                assistantMessage(
                    id = "assistant-1",
                    text = "First item",
                    turnId = "turn-1",
                    itemId = "item-1",
                    isStreaming = true,
                )
            ),
            selectedThreadId = "thread-1",
            update = ClientUpdate.AssistantDelta(
                threadId = "thread-1",
                turnId = "turn-1",
                itemId = "item-2",
                delta = "Second item",
            ),
        )

        assertEquals(2, updated.size)
        assertEquals(listOf("item-1", "item-2"), updated.map { it.itemId })
        assertEquals(listOf("First item", "Second item"), updated.map { it.text })
    }

    @Test
    fun `assistant completion closes the matching item without touching sibling rows`() {
        val updated = applyAssistantCompletionUpdate(
            messages = listOf(
                assistantMessage(
                    id = "assistant-1",
                    text = "First item",
                    turnId = "turn-1",
                    itemId = "item-1",
                    isStreaming = true,
                ),
                assistantMessage(
                    id = "assistant-2",
                    text = "Second item",
                    turnId = "turn-1",
                    itemId = "item-2",
                    isStreaming = true,
                )
            ),
            selectedThreadId = "thread-1",
            update = ClientUpdate.AssistantCompleted(
                threadId = "thread-1",
                turnId = "turn-1",
                itemId = "item-2",
                text = "Second item complete",
            ),
        )

        assertEquals(2, updated.size)
        assertEquals("First item", updated[0].text)
        assertTrue(updated[0].isStreaming)
        assertEquals("Second item complete", updated[1].text)
        assertFalse(updated[1].isStreaming)
    }

    private fun assistantMessage(
        id: String,
        text: String,
        turnId: String?,
        itemId: String?,
        isStreaming: Boolean,
    ): ConversationMessage {
        return ConversationMessage(
            id = id,
            threadId = "thread-1",
            role = ConversationRole.ASSISTANT,
            kind = ConversationKind.CHAT,
            text = text,
            createdAtEpochMs = 1L,
            turnId = turnId,
            itemId = itemId,
            isStreaming = isStreaming,
        )
    }
}
