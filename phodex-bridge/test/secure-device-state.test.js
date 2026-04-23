// FILE: secure-device-state.test.js
// Purpose: Verifies bridge device-state persistence preserves existing host identity across reloads.
// Layer: Unit test
// Exports: node:test suite
// Depends on: node:test, node:assert/strict, node:fs, node:os, node:path, ../src/secure-device-state

const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");

test("loadOrCreateBridgeDeviceState reads a UTF-8 BOM file without rotating host identity", () => {
  const storeDir = fs.mkdtempSync(path.join(os.tmpdir(), "relaydex-device-state-"));
  const storeFile = path.join(storeDir, "device-state.json");
  const expectedState = {
    version: 1,
    macDeviceId: "mac-4",
    macIdentityPublicKey: "KqlDnYuZfC5agHX4RwDRQPbB1rhC6eNXd03UMmL63wY=",
    macIdentityPrivateKey: "m27LWVSV8iqILqMeTkOjtRm6fvPBNZCoZoiFYsUX1QQ=",
    trustedPhones: {
      "307bd87d-a874-41b4-b078-4dd285a01307": "eX0VK3EGBpe0QFycAEMGPIqO6zJN3tbbpMkSLEMrv7Y=",
    },
  };

  fs.writeFileSync(storeFile, `\uFEFF${JSON.stringify(expectedState, null, 2)}`, "utf8");

  process.env.RELAYDEX_STORE_DIR = storeDir;
  const modulePath = require.resolve("../src/secure-device-state");
  delete require.cache[modulePath];
  const { loadOrCreateBridgeDeviceState } = require(modulePath);

  const loadedState = loadOrCreateBridgeDeviceState();

  assert.deepEqual(loadedState, expectedState);
});
