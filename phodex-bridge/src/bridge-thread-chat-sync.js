// FILE: bridge-thread-chat-sync.js
// Purpose: Serves rollout-backed chat-only sync requests so Android can restore thread messages incrementally.
// Layer: Bridge helper
// Exports: handleBridgeThreadChatSyncRequest, resolveThreadChatSyncResult
// Depends on: fs, path, ./rollout-watch

const fs = require("fs");
const path = require("path");
const { findRolloutFileForThread, resolveSessionsRoot } = require("./rollout-watch");

function handleBridgeThreadChatSyncRequest(
  rawMessage,
  sendResponse,
  {
    fsModule = fs,
    sessionsRoot = resolveSessionsRoot(),
  } = {},
) {
  let parsed = null;
  try {
    parsed = JSON.parse(rawMessage);
  } catch {
    return false;
  }

  const method = typeof parsed?.method === "string" ? parsed.method.trim() : "";
  if (method !== "bridge/threadChatSync" || parsed?.id == null) {
    return false;
  }

  try {
    sendResponse(JSON.stringify({
      id: parsed.id,
      result: resolveThreadChatSyncResult(parsed?.params, { fsModule, sessionsRoot }),
    }));
  } catch (error) {
    sendResponse(JSON.stringify({
      id: parsed.id,
      error: {
        code: -32000,
        message: error?.message || "Unknown bridge thread chat sync error.",
      },
    }));
  }

  return true;
}

function resolveThreadChatSyncResult(
  params,
  {
    fsModule = fs,
    sessionsRoot = resolveSessionsRoot(),
  } = {},
) {
  const threadId = readNonEmptyString(params?.threadId);
  if (!threadId) {
    throw new Error("bridge/threadChatSync requires a threadId.");
  }

  const checkpoint = normalizeCheckpoint(params?.checkpoint);
  const rolloutPath = findRolloutFileForThread(sessionsRoot, threadId, { fsModule });
  if (!rolloutPath) {
    return {
      mode: "append",
      rolloutAvailable: false,
      thread: {
        id: threadId,
        cwd: null,
      },
      messages: [],
      checkpoint,
    };
  }

  const rolloutSize = fsModule.statSync(rolloutPath).size;
  const effectiveCheckpoint = isUsableCheckpoint(checkpoint, rolloutPath, rolloutSize)
    ? checkpoint
    : null;
  if (!effectiveCheckpoint) {
    const baseline = readChatMessagesFromRollout(rolloutPath, {
      fsModule,
      includeSessionMeta: true,
    });
    return {
      mode: "rebase",
      rolloutAvailable: true,
      thread: {
        id: threadId,
        cwd: baseline.cwd,
      },
      messages: baseline.messages,
      checkpoint: {
        rolloutPath,
        offsetBytes: rolloutSize,
      },
    };
  }

  const appended = readChatMessagesFromRollout(rolloutPath, {
    fsModule,
    startOffsetBytes: effectiveCheckpoint.offsetBytes,
  });
  return {
    mode: "append",
    rolloutAvailable: true,
    thread: {
      id: threadId,
      cwd: null,
    },
    messages: appended.messages,
    checkpoint: {
      rolloutPath,
      offsetBytes: rolloutSize,
    },
  };
}

function readChatMessagesFromRollout(
  rolloutPath,
  {
    fsModule = fs,
    startOffsetBytes = 0,
    includeSessionMeta = false,
  } = {},
) {
  const fileSize = fsModule.statSync(rolloutPath).size;
  const normalizedStartOffset = Math.max(0, Math.min(startOffsetBytes, fileSize));
  const buffer = readFileRange(rolloutPath, normalizedStartOffset, fileSize, fsModule);

  let cwd = null;
  const messages = [];
  let lineStartOffset = normalizedStartOffset;
  let lineBufferStart = 0;

  for (let index = 0; index < buffer.length; index += 1) {
    if (buffer[index] !== NEWLINE_BYTE) {
      continue;
    }

    const lineBuffer = buffer.subarray(lineBufferStart, index);
    const line = bufferToLineString(lineBuffer);
    const parsedLine = parseChatRolloutLine(line, {
      rolloutPath,
      includeSessionMeta,
      lineStartOffset,
    });
    if (parsedLine.cwd && cwd == null) {
      cwd = parsedLine.cwd;
    }
    if (parsedLine.message) {
      messages.push(parsedLine.message);
    }

    lineBufferStart = index + 1;
    lineStartOffset = normalizedStartOffset + lineBufferStart;
  }

  if (lineBufferStart < buffer.length) {
    const line = bufferToLineString(buffer.subarray(lineBufferStart));
    const parsedLine = parseChatRolloutLine(line, {
      rolloutPath,
      includeSessionMeta,
      lineStartOffset,
    });
    if (parsedLine.cwd && cwd == null) {
      cwd = parsedLine.cwd;
    }
    if (parsedLine.message) {
      messages.push(parsedLine.message);
    }
  }

  return { cwd, messages };
}

function parseChatRolloutLine(
  rawLine,
  {
    rolloutPath,
    includeSessionMeta,
    lineStartOffset,
  },
) {
  if (!rawLine) {
    return {};
  }

  let parsed = null;
  try {
    parsed = JSON.parse(rawLine);
  } catch {
    return {};
  }

  if (includeSessionMeta && parsed?.type === "session_meta") {
    return {
      cwd: readNonEmptyString(parsed?.payload?.cwd) || null,
    };
  }

  if (parsed?.type !== "event_msg") {
    return {};
  }

  const eventType = readNonEmptyString(parsed?.payload?.type);
  if (eventType !== "user_message" && eventType !== "agent_message") {
    return {};
  }

  const text = typeof parsed?.payload?.message === "string" ? parsed.payload.message : "";
  return {
    message: {
      id: buildChatMessageId(rolloutPath, lineStartOffset),
      role: eventType === "user_message" ? "user" : "assistant",
      text,
      createdAt: readNonEmptyString(parsed?.timestamp) || null,
    },
  };
}

function buildChatMessageId(rolloutPath, lineStartOffset) {
  return `${path.basename(rolloutPath)}:${lineStartOffset}`;
}

function readFileRange(filePath, startOffsetBytes, endOffsetBytes, fsModule) {
  if (endOffsetBytes <= startOffsetBytes) {
    return Buffer.alloc(0);
  }

  const length = endOffsetBytes - startOffsetBytes;
  const buffer = Buffer.alloc(length);
  const fileDescriptor = fsModule.openSync(filePath, "r");
  try {
    const bytesRead = fsModule.readSync(fileDescriptor, buffer, 0, length, startOffsetBytes);
    return bytesRead === length ? buffer : buffer.subarray(0, bytesRead);
  } finally {
    fsModule.closeSync(fileDescriptor);
  }
}

function bufferToLineString(buffer) {
  if (!buffer.length) {
    return "";
  }

  let normalizedBuffer = buffer;
  if (buffer[buffer.length - 1] === CARRIAGE_RETURN_BYTE) {
    normalizedBuffer = buffer.subarray(0, buffer.length - 1);
  }
  return normalizedBuffer.toString("utf8").trim();
}

function isUsableCheckpoint(checkpoint, rolloutPath, rolloutSize) {
  if (!checkpoint) {
    return false;
  }

  if (checkpoint.rolloutPath !== rolloutPath) {
    return false;
  }

  return Number.isInteger(checkpoint.offsetBytes)
    && checkpoint.offsetBytes >= 0
    && checkpoint.offsetBytes <= rolloutSize;
}

function normalizeCheckpoint(value) {
  const rolloutPath = readNonEmptyString(value?.rolloutPath);
  const offsetBytes = value?.offsetBytes;

  if (!rolloutPath || !Number.isInteger(offsetBytes) || offsetBytes < 0) {
    return null;
  }

  return {
    rolloutPath,
    offsetBytes,
  };
}

function readNonEmptyString(value) {
  return typeof value === "string" && value.trim() ? value.trim() : "";
}

const NEWLINE_BYTE = 0x0a;
const CARRIAGE_RETURN_BYTE = 0x0d;

module.exports = {
  handleBridgeThreadChatSyncRequest,
  resolveThreadChatSyncResult,
};
