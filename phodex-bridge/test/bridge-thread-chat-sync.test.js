// FILE: bridge-thread-chat-sync.test.js
// Purpose: Verifies rollout-backed thread chat sync supports rebase and append modes.
// Layer: Unit test
// Exports: node:test suite
// Depends on: node:test, node:assert/strict, node:fs, node:os, node:path, ../src/bridge-thread-chat-sync

const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");

const {
  handleBridgeThreadChatSyncRequest,
} = require("../src/bridge-thread-chat-sync");

test("bridge/threadChatSync rebases from rollout history when no checkpoint is provided", async () => {
  const sessionsRoot = fs.mkdtempSync(path.join(os.tmpdir(), "relaydex-thread-chat-sync-"));
  const threadId = "thread-sync-1";
  const rolloutPath = createRolloutFile(sessionsRoot, threadId, [
    sessionMetaLine("D:/work/project-alpha"),
    eventLine("2026-04-23T04:10:00.000Z", "task_started", { turn_id: "turn-1" }),
    eventLine("2026-04-23T04:10:01.000Z", "user_message", { message: "Hello bridge" }),
    eventLine("2026-04-23T04:10:02.000Z", "agent_message", { message: "Hello phone" }),
  ]);
  const responses = [];

  try {
    const handled = await handleBridgeThreadChatSyncRequest(
      JSON.stringify({
        id: "thread-chat-sync-1",
        method: "bridge/threadChatSync",
        params: {
          threadId,
        },
      }),
      (response) => responses.push(JSON.parse(response)),
      { sessionsRoot },
    );

    assert.equal(handled, true);
    assert.equal(responses.length, 1);
    assert.equal(responses[0].result.mode, "rebase");
    assert.deepEqual(
      responses[0].result.messages.map((message) => [message.role, message.text]),
      [
        ["user", "Hello bridge"],
        ["assistant", "Hello phone"],
      ],
    );
    assert.equal(responses[0].result.thread.id, threadId);
    assert.equal(responses[0].result.thread.cwd, "D:/work/project-alpha");
    assert.equal(responses[0].result.checkpoint.rolloutPath, rolloutPath);
    assert.equal(
      responses[0].result.checkpoint.offsetBytes,
      fs.statSync(rolloutPath).size,
    );
  } finally {
    fs.rmSync(sessionsRoot, { recursive: true, force: true });
  }
});

test("bridge/threadChatSync appends only newly added chat messages after a valid checkpoint", async () => {
  const sessionsRoot = fs.mkdtempSync(path.join(os.tmpdir(), "relaydex-thread-chat-sync-"));
  const threadId = "thread-sync-2";
  const rolloutPath = createRolloutFile(sessionsRoot, threadId, [
    sessionMetaLine("D:/work/project-beta"),
    eventLine("2026-04-23T04:11:00.000Z", "user_message", { message: "First question" }),
    eventLine("2026-04-23T04:11:05.000Z", "agent_message", { message: "First answer" }),
  ]);
  const initialOffset = fs.statSync(rolloutPath).size;
  const responses = [];

  try {
    appendRolloutLines(rolloutPath, [
      eventLine("2026-04-23T04:12:00.000Z", "user_message", { message: "Second question" }),
      eventLine("2026-04-23T04:12:05.000Z", "agent_message", { message: "Second answer" }),
    ]);

    const handled = await handleBridgeThreadChatSyncRequest(
      JSON.stringify({
        id: "thread-chat-sync-2",
        method: "bridge/threadChatSync",
        params: {
          threadId,
          checkpoint: {
            rolloutPath,
            offsetBytes: initialOffset,
          },
        },
      }),
      (response) => responses.push(JSON.parse(response)),
      { sessionsRoot },
    );

    assert.equal(handled, true);
    assert.equal(responses.length, 1);
    assert.equal(responses[0].result.mode, "append");
    assert.deepEqual(
      responses[0].result.messages.map((message) => [message.role, message.text]),
      [
        ["user", "Second question"],
        ["assistant", "Second answer"],
      ],
    );
    assert.equal(
      responses[0].result.checkpoint.offsetBytes,
      fs.statSync(rolloutPath).size,
    );
  } finally {
    fs.rmSync(sessionsRoot, { recursive: true, force: true });
  }
});

test("bridge/threadChatSync falls back to rebase when the checkpoint no longer matches the current rollout", async () => {
  const sessionsRoot = fs.mkdtempSync(path.join(os.tmpdir(), "relaydex-thread-chat-sync-"));
  const threadId = "thread-sync-3";
  const rolloutPath = createRolloutFile(sessionsRoot, threadId, [
    sessionMetaLine("D:/work/project-gamma"),
    eventLine("2026-04-23T04:13:00.000Z", "user_message", { message: "Question after restart" }),
    eventLine("2026-04-23T04:13:02.000Z", "agent_message", { message: "Fresh baseline" }),
  ]);
  const responses = [];

  try {
    const handled = await handleBridgeThreadChatSyncRequest(
      JSON.stringify({
        id: "thread-chat-sync-3",
        method: "bridge/threadChatSync",
        params: {
          threadId,
          checkpoint: {
            rolloutPath: path.join(sessionsRoot, "stale-rollout.jsonl"),
            offsetBytes: 120,
          },
        },
      }),
      (response) => responses.push(JSON.parse(response)),
      { sessionsRoot },
    );

    assert.equal(handled, true);
    assert.equal(responses.length, 1);
    assert.equal(responses[0].result.mode, "rebase");
    assert.deepEqual(
      responses[0].result.messages.map((message) => message.text),
      ["Question after restart", "Fresh baseline"],
    );
    assert.equal(responses[0].result.checkpoint.rolloutPath, rolloutPath);
  } finally {
    fs.rmSync(sessionsRoot, { recursive: true, force: true });
  }
});

test("bridge/threadChatSync prefers the newest rollout when multiple files match one thread", async () => {
  const sessionsRoot = fs.mkdtempSync(path.join(os.tmpdir(), "relaydex-thread-chat-sync-"));
  const threadId = "thread-sync-4";
  createRolloutFile(sessionsRoot, threadId, [
    sessionMetaLine("D:/work/project-old"),
    eventLine("2026-04-22T04:13:00.000Z", "user_message", { message: "Old question" }),
  ], { fileName: `rollout-2026-04-22T12-00-00-${threadId}.jsonl` });
  const latestRolloutPath = createRolloutFile(sessionsRoot, threadId, [
    sessionMetaLine("D:/work/project-latest"),
    eventLine("2026-04-23T04:14:00.000Z", "user_message", { message: "Newest question" }),
    eventLine("2026-04-23T04:14:05.000Z", "agent_message", { message: "Newest answer" }),
  ], { fileName: `rollout-2026-04-23T12-00-00-${threadId}.jsonl` });
  const responses = [];

  try {
    const handled = await handleBridgeThreadChatSyncRequest(
      JSON.stringify({
        id: "thread-chat-sync-4",
        method: "bridge/threadChatSync",
        params: {
          threadId,
        },
      }),
      (response) => responses.push(JSON.parse(response)),
      { sessionsRoot },
    );

    assert.equal(handled, true);
    assert.equal(responses.length, 1);
    assert.equal(responses[0].result.mode, "rebase");
    assert.equal(responses[0].result.thread.cwd, "D:/work/project-latest");
    assert.equal(responses[0].result.checkpoint.rolloutPath, latestRolloutPath);
    assert.deepEqual(
      responses[0].result.messages.map((message) => message.text),
      ["Newest question", "Newest answer"],
    );
  } finally {
    fs.rmSync(sessionsRoot, { recursive: true, force: true });
  }
});

test("bridge/threadChatSync keeps cached clients stable when no rollout exists yet", async () => {
  const sessionsRoot = fs.mkdtempSync(path.join(os.tmpdir(), "relaydex-thread-chat-sync-"));
  const responses = [];

  try {
    const handled = await handleBridgeThreadChatSyncRequest(
      JSON.stringify({
        id: "thread-chat-sync-5",
        method: "bridge/threadChatSync",
        params: {
          threadId: "missing-thread",
          checkpoint: {
            rolloutPath: "D:/sessions/old-rollout.jsonl",
            offsetBytes: 55,
          },
        },
      }),
      (response) => responses.push(JSON.parse(response)),
      { sessionsRoot },
    );

    assert.equal(handled, true);
    assert.equal(responses.length, 1);
    assert.equal(responses[0].result.mode, "append");
    assert.equal(responses[0].result.rolloutAvailable, false);
    assert.deepEqual(responses[0].result.messages, []);
    assert.deepEqual(responses[0].result.checkpoint, {
      rolloutPath: "D:/sessions/old-rollout.jsonl",
      offsetBytes: 55,
    });
  } finally {
    fs.rmSync(sessionsRoot, { recursive: true, force: true });
  }
});

function createRolloutFile(sessionsRoot, threadId, lines, { fileName } = {}) {
  const nestedDirectory = path.join(sessionsRoot, "2026", "04", "23");
  fs.mkdirSync(nestedDirectory, { recursive: true });
  const rolloutPath = path.join(
    nestedDirectory,
    fileName || `rollout-2026-04-23T12-00-00-${threadId}.jsonl`,
  );
  fs.writeFileSync(rolloutPath, `${lines.join("\n")}\n`, "utf8");
  return rolloutPath;
}

function appendRolloutLines(rolloutPath, lines) {
  fs.appendFileSync(rolloutPath, `${lines.join("\n")}\n`, "utf8");
}

function sessionMetaLine(cwd) {
  return JSON.stringify({
    timestamp: "2026-04-23T04:09:59.000Z",
    type: "session_meta",
    payload: {
      cwd,
    },
  });
}

function eventLine(timestamp, type, payload) {
  return JSON.stringify({
    timestamp,
    type: "event_msg",
    payload: {
      type,
      ...payload,
    },
  });
}
