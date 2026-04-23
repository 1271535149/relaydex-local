package io.relaydex.android

import io.relaydex.android.model.ThreadFilterMode
import io.relaydex.android.model.groupThreadsByProject
import io.relaydex.android.model.ThreadSummary
import io.relaydex.android.model.filterThreadsForDisplay
import io.relaydex.android.model.sortThreadsByRecentActivity
import io.relaydex.android.model.toggleProjectGroupCollapsed
import io.relaydex.android.model.upsertThreadSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadListBehaviorTest {
    @Test
    fun `thread summary marks active status as in progress`() {
        val thread = buildThread(
            id = "thread-1",
            status = " active ",
        )

        assertEquals("active", thread.normalizedStatus)
        assertTrue(thread.isInProgress)
    }

    @Test
    fun `sorts threads by most recent activity descending`() {
        val threads = listOf(
            buildThread(id = "thread-old", updatedAtEpochMs = 50L),
            buildThread(id = "thread-new", updatedAtEpochMs = 300L),
            buildThread(id = "thread-mid", createdAtEpochMs = 120L, updatedAtEpochMs = null),
        )

        val sorted = sortThreadsByRecentActivity(threads)

        assertEquals(listOf("thread-new", "thread-mid", "thread-old"), sorted.map { it.id })
    }

    @Test
    fun `list display title prefers full normalized path`() {
        val thread = buildThread(
            id = "thread-path",
            cwd = "D:\\aiproject\\小光头\\relaydex",
        )

        assertEquals("D:/aiproject/小光头/relaydex", thread.listDisplayTitle)
    }

    @Test
    fun `list display title falls back to thread title when path is missing`() {
        val thread = buildThread(
            id = "thread-title",
            cwd = "",
        )

        assertEquals("thread-title", thread.listDisplayTitle)
    }

    @Test
    fun `groups all threads by normalized project path and no project`() {
        val groups = groupThreadsByProject(
            listOf(
                buildThread(id = "a1", title = "A1", cwd = "D:\\work\\proj-a", updatedAtEpochMs = 100L),
                buildThread(id = "a2", title = "A2", cwd = "D:/work/proj-a", updatedAtEpochMs = 90L),
                buildThread(id = "b1", title = "B1", cwd = "D:/work/proj-b", updatedAtEpochMs = 80L),
                buildThread(id = "n1", title = "N1", cwd = "", updatedAtEpochMs = 70L),
            )
        )

        assertEquals(listOf("D:/work/proj-a", "D:/work/proj-b", "no-project"), groups.map { it.groupKey })
        assertEquals(listOf("A1", "A2"), groups[0].threads.map { it.title })
        assertEquals("No Project", groups[2].displayTitle)
        assertEquals("D:/work/proj-a", groups[0].preferredProjectPath)
        assertEquals(null, groups[2].preferredProjectPath)
    }

    @Test
    fun `groups unavailable project paths into a removed projects section`() {
        val groups = groupThreadsByProject(
            listOf(
                buildThread(
                    id = "live-1",
                    title = "Live",
                    cwd = "D:/work/live",
                    updatedAtEpochMs = 100L,
                    isProjectPathAvailable = true,
                ),
                buildThread(
                    id = "removed-1",
                    title = "Removed A",
                    cwd = "D:/work/removed-a",
                    updatedAtEpochMs = 90L,
                    isProjectPathAvailable = false,
                ),
                buildThread(
                    id = "removed-2",
                    title = "Removed B",
                    cwd = "D:/work/removed-b",
                    updatedAtEpochMs = 80L,
                    isProjectPathAvailable = false,
                ),
            )
        )

        assertEquals(listOf("D:/work/live", "removed-projects"), groups.map { it.groupKey })
        assertEquals("Removed Projects", groups[1].displayTitle)
        assertNull(groups[1].preferredProjectPath)
        assertEquals(listOf("Removed A", "Removed B"), groups[1].threads.map { it.title })
    }

    @Test
    fun `groups known project paths even when they do not have threads yet`() {
        val groups = groupThreadsByProject(
            threads = listOf(
                buildThread(
                    id = "thread-live",
                    title = "Live",
                    cwd = "D:/work/live",
                    updatedAtEpochMs = 100L,
                    isProjectPathAvailable = true,
                )
            ),
            knownProjectPaths = setOf(
                "D:/work/empty-project",
                "D:/work/live",
            ),
        )

        assertEquals(listOf("D:/work/live", "D:/work/empty-project"), groups.map { it.groupKey })
        assertEquals(listOf("thread-live"), groups[0].threads.map { it.id })
        assertTrue(groups[1].threads.isEmpty())
        assertEquals("D:/work/empty-project", groups[1].preferredProjectPath)
    }

    @Test
    fun `toggle collapsed project groups only affects target group`() {
        val collapsed = toggleProjectGroupCollapsed(setOf("D:/work/proj-a"), "D:/work/proj-b")

        assertEquals(setOf("D:/work/proj-a", "D:/work/proj-b"), collapsed)
        assertEquals(setOf("D:/work/proj-b"), toggleProjectGroupCollapsed(collapsed, "D:/work/proj-a"))
    }

    @Test
    fun `current project filter hides unrelated threads while all threads keeps them`() {
        val threads = listOf(
            buildThread(id = "thread-current", cwd = "D:/aiproject/xiaoguangtou"),
            buildThread(id = "thread-nested", cwd = "D:/aiproject/xiaoguangtou/relaydex"),
            buildThread(id = "thread-other", cwd = "D:/other/project"),
        )

        val scoped = filterThreadsForDisplay(
            threads = threads,
            filterMode = ThreadFilterMode.CURRENT_PROJECT,
            hostWorkingDirectory = "D:/aiproject/xiaoguangtou",
        )
        val allThreads = filterThreadsForDisplay(
            threads = threads,
            filterMode = ThreadFilterMode.ALL_THREADS,
            hostWorkingDirectory = "D:/aiproject/xiaoguangtou",
        )

        assertEquals(listOf("thread-current", "thread-nested"), scoped.map { it.id })
        assertEquals(listOf("thread-current", "thread-nested", "thread-other"), allThreads.map { it.id })
    }

    @Test
    fun `composer is blocked while selected thread is in progress`() {
        val runningThread = buildThread(
            id = "thread-running",
            status = "running",
        )
        val state = RemodexUiState(
            threads = listOf(runningThread),
            selectedThreadId = "thread-running",
            composerText = "continue",
        )

        assertTrue(state.selectedThreadIsInProgress)
        assertEquals(
            "This thread is still running. Wait for the current turn to finish before sending another message.",
            state.composerBlockedReason,
        )
        assertFalse(state.canSendMessage)
    }

    @Test
    fun `upsert thread summary keeps created thread visible even when refresh omitted it`() {
        val refreshedThreads = listOf(
            buildThread(
                id = "thread-existing",
                updatedAtEpochMs = 50L,
                isProjectPathAvailable = true,
            )
        )
        val createdThread = buildThread(
            id = "thread-created",
            cwd = "D:/aiproject/new-project",
            updatedAtEpochMs = 120L,
            isProjectPathAvailable = true,
        )

        val merged = upsertThreadSummary(refreshedThreads, createdThread)

        assertEquals(listOf("thread-created", "thread-existing"), merged.map { it.id })
        assertEquals("D:/aiproject/new-project", merged.first().normalizedProjectPath)
    }

    private fun buildThread(
        id: String,
        title: String = id,
        cwd: String = "D:/aiproject/xiaoguangtou",
        createdAtEpochMs: Long? = 10L,
        updatedAtEpochMs: Long? = 20L,
        status: String? = null,
        isProjectPathAvailable: Boolean? = null,
    ): ThreadSummary {
        return ThreadSummary(
            id = id,
            title = title,
            preview = null,
            cwd = cwd,
            createdAtEpochMs = createdAtEpochMs,
            updatedAtEpochMs = updatedAtEpochMs,
            status = status,
            isProjectPathAvailable = isProjectPathAvailable,
        )
    }
}
