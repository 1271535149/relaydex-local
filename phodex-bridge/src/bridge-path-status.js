// FILE: bridge-path-status.js
// Purpose: Answers bridge path-inspection requests so mobile clients can suppress stale directories and show empty projects.
// Layer: Bridge helper
// Exports: handleBridgePathStatusRequest, handleBridgeProjectDirectoriesRequest, resolvePathStatusEntries, resolveProjectDirectoryEntries
// Depends on: fs, path

const fs = require("fs");
const path = require("path");

function handleBridgePathStatusRequest(rawMessage, sendResponse) {
  let parsed;
  try {
    parsed = JSON.parse(rawMessage);
  } catch {
    return false;
  }

  const method = typeof parsed?.method === "string" ? parsed.method.trim() : "";
  if (method !== "bridge/pathStatus" || parsed?.id == null) {
    return false;
  }

  sendResponse(JSON.stringify({
    id: parsed.id,
    result: {
      entries: resolvePathStatusEntries(parsed?.params?.paths),
    },
  }));
  return true;
}

function handleBridgeProjectDirectoriesRequest(rawMessage, sendResponse, fsModule = fs) {
  let parsed;
  try {
    parsed = JSON.parse(rawMessage);
  } catch {
    return false;
  }

  const method = typeof parsed?.method === "string" ? parsed.method.trim() : "";
  if (method !== "bridge/projectDirectories" || parsed?.id == null) {
    return false;
  }

  const rootPath = normalizeRequestedPath(parsed?.params?.rootPath) || process.cwd();
  sendResponse(JSON.stringify({
    id: parsed.id,
    result: {
      rootPath,
      entries: resolveProjectDirectoryEntries(rootPath, fsModule),
    },
  }));
  return true;
}

function resolvePathStatusEntries(rawPaths, fsModule = fs) {
  if (!Array.isArray(rawPaths)) {
    return [];
  }

  const seenPaths = new Set();
  const entries = [];
  for (const rawPath of rawPaths) {
    if (typeof rawPath !== "string") {
      continue;
    }

    const trimmedPath = rawPath.trim();
    if (!trimmedPath || seenPaths.has(trimmedPath)) {
      continue;
    }

    seenPaths.add(trimmedPath)
    entries.push({
      path: trimmedPath,
      exists: isExistingDirectory(trimmedPath, fsModule),
    });
  }

  return entries;
}

function resolveProjectDirectoryEntries(rootPath, fsModule = fs) {
  const normalizedRootPath = normalizeRequestedPath(rootPath);
  if (!normalizedRootPath || !isExistingDirectory(normalizedRootPath, fsModule)) {
    return [];
  }

  let directoryEntries = [];
  try {
    directoryEntries = fsModule.readdirSync(normalizedRootPath, { withFileTypes: true });
  } catch {
    return [];
  }

  return directoryEntries
    .map((entry) => buildProjectDirectoryEntry(normalizedRootPath, entry, fsModule))
    .filter(Boolean)
    .sort(compareProjectDirectoryEntries);
}

function buildProjectDirectoryEntry(rootPath, entry, fsModule) {
  const name = normalizeRequestedPath(entry?.name);
  if (!name || shouldHideProjectDirectory(name)) {
    return null;
  }

  const candidatePath = path.join(rootPath, entry.name);
  if (!isExistingDirectory(candidatePath, fsModule)) {
    return null;
  }

  return {
    path: candidatePath,
    name: entry.name,
  };
}

function compareProjectDirectoryEntries(left, right) {
  const nameComparison = left.name.localeCompare(right.name, undefined, { sensitivity: "base" });
  if (nameComparison !== 0) {
    return nameComparison;
  }
  return left.path.localeCompare(right.path, undefined, { sensitivity: "base" });
}

function shouldHideProjectDirectory(name) {
  if (name.startsWith(".")) {
    return true;
  }

  return [
    "node_modules",
    "build",
    "dist",
    "out",
    "coverage",
    "__pycache__",
  ].includes(name.toLowerCase());
}

function isExistingDirectory(candidatePath, fsModule) {
  try {
    return fsModule.statSync(candidatePath).isDirectory();
  } catch {
    return false;
  }
}

function normalizeRequestedPath(value) {
  if (typeof value !== "string") {
    return "";
  }
  return value.trim();
}

module.exports = {
  handleBridgeProjectDirectoriesRequest,
  handleBridgePathStatusRequest,
  resolveProjectDirectoryEntries,
  resolvePathStatusEntries,
};
