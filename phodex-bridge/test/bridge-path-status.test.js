// FILE: bridge-path-status.test.js
// Purpose: Verifies bridge path-status responses for existing and missing project directories.
// Layer: Unit test
// Exports: node:test suite
// Depends on: node:test, node:assert/strict, node:fs, node:os, node:path, ../src/bridge-path-status

const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");

const {
  handleBridgePathStatusRequest,
  handleBridgeProjectDirectoriesRequest,
} = require("../src/bridge-path-status");

test("bridge/pathStatus reports existing and missing directories once per trimmed path", async () => {
  const existingDirectory = fs.mkdtempSync(path.join(os.tmpdir(), "relaydex-path-status-"));
  const missingDirectory = path.join(existingDirectory, "missing");
  const responses = [];

  try {
    const handled = await handleBridgePathStatusRequest(
      JSON.stringify({
        id: "request-1",
        method: "bridge/pathStatus",
        params: {
          paths: [
            existingDirectory,
            ` ${existingDirectory} `,
            missingDirectory,
            "",
            null,
          ],
        },
      }),
      (response) => responses.push(JSON.parse(response)),
    );

    assert.equal(handled, true);
    assert.equal(responses.length, 1);
    assert.deepEqual(responses[0], {
      id: "request-1",
      result: {
        entries: [
          { path: existingDirectory, exists: true },
          { path: missingDirectory, exists: false },
        ],
      },
    });
  } finally {
    fs.rmSync(existingDirectory, { recursive: true, force: true });
  }
});

test("bridge/projectDirectories reports visible child directories under the requested root", async () => {
  const rootDirectory = fs.mkdtempSync(path.join(os.tmpdir(), "relaydex-project-dirs-"));
  const visibleDirectory = path.join(rootDirectory, "visible-project");
  const secondVisibleDirectory = path.join(rootDirectory, "zeta-project");
  const hiddenDirectory = path.join(rootDirectory, ".hidden-project");
  const plainFile = path.join(rootDirectory, "README.txt");
  const responses = [];

  try {
    fs.mkdirSync(visibleDirectory);
    fs.mkdirSync(secondVisibleDirectory);
    fs.mkdirSync(hiddenDirectory);
    fs.writeFileSync(plainFile, "not a directory", "utf8");

    const handled = await handleBridgeProjectDirectoriesRequest(
      JSON.stringify({
        id: "request-project-directories",
        method: "bridge/projectDirectories",
        params: {
          rootPath: rootDirectory,
        },
      }),
      (response) => responses.push(JSON.parse(response)),
    );

    assert.equal(handled, true);
    assert.equal(responses.length, 1);
    assert.deepEqual(responses[0], {
      id: "request-project-directories",
      result: {
        rootPath: rootDirectory,
        entries: [
          { path: visibleDirectory, name: "visible-project" },
          { path: secondVisibleDirectory, name: "zeta-project" },
        ],
      },
    });
  } finally {
    fs.rmSync(rootDirectory, { recursive: true, force: true });
  }
});
