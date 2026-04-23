const http = require("http");
const { WebSocketServer } = require("ws");
const { setupRelay, getRelayStats } = require("./relay");

const DEFAULT_PORT = 8787;
const DEFAULT_HOST = "127.0.0.1";

const port = Number.parseInt(process.env.PORT || String(DEFAULT_PORT), 10);
const host = process.env.HOST || DEFAULT_HOST;

const server = http.createServer((req, res) => {
  if (req.url === "/healthz") {
    const payload = JSON.stringify({
      ok: true,
      relay: getRelayStats(),
    });
    res.writeHead(200, {
      "Content-Type": "application/json; charset=utf-8",
      "Content-Length": Buffer.byteLength(payload, "utf8"),
    });
    res.end(payload);
    return;
  }

  res.writeHead(404, { "Content-Type": "text/plain; charset=utf-8" });
  res.end("Not found");
});

const wss = new WebSocketServer({ noServer: true });
setupRelay(wss);

server.on("upgrade", (req, socket, head) => {
  if ((req.url || "").startsWith("/relay/")) {
    wss.handleUpgrade(req, socket, head, (ws) => {
      wss.emit("connection", ws, req);
    });
    return;
  }

  socket.write("HTTP/1.1 404 Not Found\r\n\r\n");
  socket.destroy();
});

server.listen(port, host, () => {
  console.log(`[relay] listening on ws://${host}:${port}/relay/<sessionId>`);
  console.log(`[relay] health endpoint http://${host}:${port}/healthz`);
});
