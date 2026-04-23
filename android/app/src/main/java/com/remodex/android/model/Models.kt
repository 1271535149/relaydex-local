package io.relaydex.android.model

import org.json.JSONArray
import org.json.JSONObject

data class PairingPayload(
    val version: Int,
    val relay: String,
    val sessionId: String,
    val macDeviceId: String,
    val macIdentityPublicKey: String,
    val expiresAt: Long,
    val hostWorkingDirectory: String? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("v", version)
        .put("relay", relay)
        .put("sessionId", sessionId)
        .put("macDeviceId", macDeviceId)
        .put("macIdentityPublicKey", macIdentityPublicKey)
        .put("expiresAt", expiresAt)
        .put("cwd", hostWorkingDirectory)

    companion object {
        fun fromJson(json: JSONObject): PairingPayload? {
            val relay = json.optString("relay").trim()
            val sessionId = json.optString("sessionId").trim()
            val macDeviceId = json.optString("macDeviceId").trim()
            val macIdentityPublicKey = json.optString("macIdentityPublicKey").trim()
            val hostWorkingDirectory = listOf("cwd", "currentWorkingDirectory", "working_directory")
                .asSequence()
                .map { key -> json.optString(key).trim() }
                .firstOrNull { it.isNotEmpty() }
            if (relay.isEmpty() || sessionId.isEmpty() || macDeviceId.isEmpty() || macIdentityPublicKey.isEmpty()) {
                return null
            }

            return PairingPayload(
                version = json.optInt("v", 0),
                relay = relay,
                sessionId = sessionId,
                macDeviceId = macDeviceId,
                macIdentityPublicKey = macIdentityPublicKey,
                expiresAt = json.optLong("expiresAt", 0L),
                hostWorkingDirectory = hostWorkingDirectory,
            )
        }
    }
}

data class PhoneIdentityState(
    val phoneDeviceId: String,
    val phoneIdentityPrivateKey: String,
    val phoneIdentityPublicKey: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("phoneDeviceId", phoneDeviceId)
        .put("phoneIdentityPrivateKey", phoneIdentityPrivateKey)
        .put("phoneIdentityPublicKey", phoneIdentityPublicKey)

    companion object {
        fun fromJson(json: JSONObject): PhoneIdentityState? {
            val deviceId = json.optString("phoneDeviceId").trim()
            val privateKey = json.optString("phoneIdentityPrivateKey").trim()
            val publicKey = json.optString("phoneIdentityPublicKey").trim()
            if (deviceId.isEmpty() || privateKey.isEmpty() || publicKey.isEmpty()) {
                return null
            }
            return PhoneIdentityState(deviceId, privateKey, publicKey)
        }
    }
}

data class TrustedMacRecord(
    val macDeviceId: String,
    val macIdentityPublicKey: String,
    val lastPairedAtEpochMs: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("macDeviceId", macDeviceId)
        .put("macIdentityPublicKey", macIdentityPublicKey)
        .put("lastPairedAtEpochMs", lastPairedAtEpochMs)

    companion object {
        fun fromJson(json: JSONObject): TrustedMacRecord? {
            val deviceId = json.optString("macDeviceId").trim()
            val publicKey = json.optString("macIdentityPublicKey").trim()
            if (deviceId.isEmpty() || publicKey.isEmpty()) {
                return null
            }
            return TrustedMacRecord(
                macDeviceId = deviceId,
                macIdentityPublicKey = publicKey,
                lastPairedAtEpochMs = json.optLong("lastPairedAtEpochMs", 0L),
            )
        }
    }
}

data class TrustedMacRegistry(
    val records: Map<String, TrustedMacRecord>,
) {
    fun toJson(): JSONObject {
        val recordObject = JSONObject()
        records.forEach { (key, value) ->
            recordObject.put(key, value.toJson())
        }
        return JSONObject().put("records", recordObject)
    }

    companion object {
        val empty = TrustedMacRegistry(emptyMap())

        fun fromJson(json: JSONObject): TrustedMacRegistry {
            val recordsJson = json.optJSONObject("records") ?: return empty
            val records = buildMap<String, TrustedMacRecord> {
                val keys = recordsJson.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val record = recordsJson.optJSONObject(key)?.let(TrustedMacRecord::fromJson) ?: continue
                    put(key, record)
                }
            }
            return TrustedMacRegistry(records)
        }
    }
}

data class ThreadSummary(
    val id: String,
    val title: String,
    val preview: String?,
    val cwd: String?,
    val createdAtEpochMs: Long?,
    val updatedAtEpochMs: Long?,
    val status: String?,
    val isProjectPathAvailable: Boolean? = null,
) {
    val normalizedProjectPath: String?
        get() = normalizeProjectPath(cwd)

    val projectGroupKey: String
        get() = when {
            normalizedProjectPath == null -> noProjectGroupKey
            isProjectPathAvailable == false -> removedProjectGroupKey
            else -> normalizedProjectPath!!
        }

    val listDisplayTitle: String
        get() = normalizedProjectPath ?: title

    val normalizedStatus: String?
        get() = normalizeThreadStatusType(status)

    val isInProgress: Boolean
        get() = normalizedStatus in inProgressThreadStatuses

    val projectName: String
        get() {
            val baseProjectName = normalizedProjectPath
                ?.substringAfterLast('/')
                ?.takeIf { it.isNotBlank() }
                ?: "No Project"
            return if (isProjectPathAvailable == false && normalizedProjectPath != null) {
                "$baseProjectName (removed)"
            } else {
                baseProjectName
            }
        }

    fun belongsToProjectScope(hostWorkingDirectory: String?): Boolean {
        val threadPath = normalizedProjectPath ?: return false
        val hostPath = normalizeProjectPath(hostWorkingDirectory) ?: return false

        return threadPath == hostPath
            || threadPath.startsWith("$hostPath/")
            || hostPath.startsWith("$threadPath/")
    }
}

data class ThreadProjectGroup(
    val groupKey: String,
    val displayTitle: String,
    val threads: List<ThreadSummary>,
) {
    val preferredProjectPath: String?
        get() = groupKey.takeUnless { it == noProjectGroupKey || it == removedProjectGroupKey }
}

enum class ThreadFilterMode {
    CURRENT_PROJECT,
    ALL_THREADS,
}

data class ReasoningEffortOption(
    val reasoningEffort: String,
    val description: String,
)

data class ModelOption(
    val id: String,
    val model: String,
    val displayName: String,
    val description: String,
    val isDefault: Boolean,
    val supportedReasoningEfforts: List<ReasoningEffortOption>,
    val defaultReasoningEffort: String?,
) {
    val stableIdentifier: String
        get() = id.ifBlank { model }
}

enum class ConversationRole {
    USER,
    ASSISTANT,
    SYSTEM,
}

enum class ConversationKind {
    CHAT,
    THINKING,
    FILE_CHANGE,
    COMMAND,
    PLAN,
}

data class ConversationMessage(
    val id: String,
    val threadId: String,
    val role: ConversationRole,
    val kind: ConversationKind,
    val text: String,
    val createdAtEpochMs: Long,
    val turnId: String? = null,
    val itemId: String? = null,
    val isStreaming: Boolean = false,
)

data class ThreadChatCheckpoint(
    val rolloutPath: String,
    val offsetBytes: Long,
)

data class ThreadChatSnapshot(
    val cacheVersion: Int,
    val threadId: String,
    val threadTitle: String?,
    val lastSyncedAtEpochMs: Long,
    val checkpoint: ThreadChatCheckpoint?,
    val messages: List<ConversationMessage>,
)

enum class ThreadChatSyncMode {
    APPEND,
    REBASE,
}

data class ThreadChatSyncResult(
    val thread: ThreadSummary?,
    val messages: List<ConversationMessage>,
    val checkpoint: ThreadChatCheckpoint?,
    val mode: ThreadChatSyncMode,
    val rolloutAvailable: Boolean,
)

data class ApprovalRequest(
    val idValue: Any,
    val method: String,
    val command: String?,
    val reason: String?,
    val threadId: String?,
    val turnId: String?,
)

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    HANDSHAKING,
    CONNECTED,
    RECONNECT_REQUIRED,
    UPDATE_REQUIRED,
}

sealed interface ClientUpdate {
    data class Connection(
        val status: ConnectionStatus,
        val detail: String? = null,
        val fingerprint: String? = null,
    ) : ClientUpdate

    data class PairingAvailability(
        val hasSavedPairing: Boolean,
        val fingerprint: String? = null,
    ) : ClientUpdate

    data class ThreadsLoaded(
        val threads: List<ThreadSummary>,
        val knownProjectPaths: List<String> = emptyList(),
    ) : ClientUpdate

    data class ThreadLoaded(
        val thread: ThreadSummary?,
        val messages: List<ConversationMessage>,
    ) : ClientUpdate

    data class RuntimeConfigLoaded(
        val models: List<ModelOption>,
        val selectedModelId: String?,
        val selectedReasoningEffort: String?,
    ) : ClientUpdate

    data class SessionContextLoaded(
        val hostWorkingDirectory: String?,
    ) : ClientUpdate

    data class ThreadStatusChanged(
        val threadId: String,
        val status: String?,
    ) : ClientUpdate

    data class AssistantDelta(
        val threadId: String?,
        val turnId: String?,
        val itemId: String?,
        val delta: String,
    ) : ClientUpdate

    data class AssistantCompleted(
        val threadId: String?,
        val turnId: String?,
        val itemId: String?,
        val text: String,
    ) : ClientUpdate

    data class ApprovalRequested(val request: ApprovalRequest) : ClientUpdate

    data object ApprovalCleared : ClientUpdate

    data class TurnCompleted(val threadId: String?) : ClientUpdate

    data class Error(val message: String) : ClientUpdate
}

fun JSONArray.toStringList(): List<String> {
    val values = mutableListOf<String>()
    for (index in 0 until length()) {
        values += optString(index)
    }
    return values
}

private fun normalizeProjectPath(value: String?): String? {
    val trimmed = value?.trim().orEmpty()
    if (trimmed.isEmpty()) {
        return null
    }

    val normalizedSeparators = trimmed.replace('\\', '/')
    if (normalizedSeparators == "/") {
        return normalizedSeparators
    }

    return normalizedSeparators.trimEnd('/').ifBlank { "/" }
}

private val inProgressThreadStatuses = setOf(
    "active",
    "running",
    "processing",
    "inprogress",
    "started",
    "pending",
)

fun normalizeThreadStatusType(rawStatusType: String?): String? {
    val trimmed = rawStatusType?.trim().orEmpty()
    if (trimmed.isEmpty()) {
        return null
    }

    return trimmed
        .lowercase()
        .replace("_", "")
        .replace("-", "")
        .replace(" ", "")
}

fun sortThreadsByRecentActivity(threads: List<ThreadSummary>): List<ThreadSummary> {
    return threads.sortedByDescending { it.updatedAtEpochMs ?: it.createdAtEpochMs ?: 0L }
}

fun upsertThreadSummary(
    existingThreads: List<ThreadSummary>,
    summary: ThreadSummary,
): List<ThreadSummary> {
    val mergedSummary = existingThreads.firstOrNull { it.id == summary.id }?.let { existing ->
        summary.copy(
            cwd = summary.cwd ?: existing.cwd,
            isProjectPathAvailable = summary.isProjectPathAvailable ?: existing.isProjectPathAvailable,
        )
    } ?: summary
    val merged = if (existingThreads.any { it.id == mergedSummary.id }) {
        existingThreads.map { thread ->
            if (thread.id == mergedSummary.id) mergedSummary else thread
        }
    } else {
        existingThreads + mergedSummary
    }
    return sortThreadsByRecentActivity(merged)
}

fun applyProjectPathAvailability(
    threads: List<ThreadSummary>,
    existingProjectPaths: Set<String>,
): List<ThreadSummary> {
    return threads.map { thread ->
        val normalizedProjectPath = thread.normalizedProjectPath
        if (normalizedProjectPath == null) {
            thread.copy(isProjectPathAvailable = null)
        } else {
            thread.copy(isProjectPathAvailable = normalizedProjectPath in existingProjectPaths)
        }
    }
}

fun filterThreadsForDisplay(
    threads: List<ThreadSummary>,
    filterMode: ThreadFilterMode,
    hostWorkingDirectory: String?,
): List<ThreadSummary> {
    if (filterMode == ThreadFilterMode.ALL_THREADS || hostWorkingDirectory.isNullOrBlank()) {
        return threads
    }

    return threads.filter { it.belongsToProjectScope(hostWorkingDirectory) }
}

fun groupThreadsByProject(
    threads: List<ThreadSummary>,
    knownProjectPaths: Set<String> = emptySet(),
): List<ThreadProjectGroup> {
    val grouped = threads.groupBy { thread ->
        thread.projectGroupKey
    }
    val normalizedKnownProjectPaths = knownProjectPaths
        .mapNotNull(::normalizeProjectPath)
        .filterNot { it == noProjectGroupKey || it == removedProjectGroupKey }
        .toSet()
    val allGroupKeys = (grouped.keys + normalizedKnownProjectPaths).toSet()

    return allGroupKeys
        .map { groupKey ->
            val groupThreads = grouped[groupKey].orEmpty()
            val sortedThreads = sortThreadsByRecentActivity(groupThreads)
            ThreadProjectGroup(
                groupKey = groupKey,
                displayTitle = when (groupKey) {
                    noProjectGroupKey -> "No Project"
                    removedProjectGroupKey -> "Removed Projects"
                    else -> groupKey
                },
                threads = sortedThreads,
            )
        }
        .sortedWith(
            compareByDescending<ThreadProjectGroup> { group ->
                group.threads.firstOrNull()?.updatedAtEpochMs
                    ?: group.threads.firstOrNull()?.createdAtEpochMs
                    ?: Long.MIN_VALUE
            }.thenBy { group ->
                group.displayTitle.lowercase()
            }
        )
}

fun toggleProjectGroupCollapsed(collapsed: Set<String>, groupKey: String): Set<String> {
    return if (groupKey in collapsed) {
        collapsed - groupKey
    } else {
        collapsed + groupKey
    }
}

internal const val noProjectGroupKey = "no-project"
internal const val removedProjectGroupKey = "removed-projects"
