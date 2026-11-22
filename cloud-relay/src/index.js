export class WarehouseTunnel {
  constructor(state, env) {
    this.state = state;
    this.env = env;
    this.socket = null;
    this.pending = new Map();
  }

  async fetch(request) {
    const url = new URL(request.url);
    if (url.pathname === "/connect") return this.connect(request, url);
    if (!url.pathname.startsWith("/api/")) return new Response("Not found", { status: 404 });
    if (!this.socket || this.socket.readyState !== WebSocket.OPEN) {
      return Response.json({ error: "Warehouse is offline. Start the Warehouse service on its phone." }, { status: 503 });
    }
    const method = request.method.toUpperCase();
    if (!["GET", "POST", "DELETE", "PUT"].includes(method)) return new Response("Method not allowed", { status: 405 });
    const bodyBytes = await request.arrayBuffer();
    if (bodyBytes.byteLength > 4 * 1024 * 1024) return new Response("Request too large", { status: 413 });
    const id = crypto.randomUUID();
    const headers = {};
    for (const name of ["authorization", "content-type", "accept"]) {
      const value = request.headers.get(name);
      if (value) headers[name] = value;
    }
    const payload = {
      type: "request",
      id,
      method,
      path: url.pathname.slice(4) + url.search,
      headers,
      body: bodyBytes.byteLength ? bytesToBase64(new Uint8Array(bodyBytes)) : ""
    };
    const result = await new Promise((resolve) => {
      const timer = setTimeout(() => {
        this.pending.delete(id);
        resolve({ status: 504, headers: { "content-type": "application/json" }, body: btoa('{"error":"Warehouse request timed out"}') });
      }, 190000);
      this.pending.set(id, (message) => {
        clearTimeout(timer);
        resolve(message);
      });
      try { this.socket.send(JSON.stringify(payload)); }
      catch {
        clearTimeout(timer);
        this.pending.delete(id);
        resolve({ status: 503, headers: { "content-type": "application/json" }, body: btoa('{"error":"Warehouse connection lost"}') });
      }
    });
    const responseBody = result.body ? base64ToBytes(result.body) : new Uint8Array();
    return new Response(responseBody, {
      status: result.status || 502,
      headers: { "cache-control": "no-store", ...(result.headers || {}) }
    });
  }

  async connect(request, url) {
    if (request.headers.get("Upgrade") !== "websocket") return new Response("WebSocket required", { status: 426 });
    const supplied = request.headers.get("x-twinai-relay-key") || "";
    if (supplied.length < 32) return new Response("Invalid relay key", { status: 403 });
    const keyHash = await sha256(supplied);
    const saved = await this.state.storage.get("relayKeyHash");
    if (saved && saved !== keyHash) return new Response("Invalid relay key", { status: 403 });
    if (!saved) await this.state.storage.put("relayKeyHash", keyHash);
    const pair = new WebSocketPair();
    const client = pair[0];
    const server = pair[1];
    server.accept();
    if (this.socket && this.socket.readyState === WebSocket.OPEN) {
      try { this.socket.close(1012, "Warehouse reconnected"); } catch {}
    }
    this.socket = server;
    server.addEventListener("message", (event) => {
      let message;
      try { message = JSON.parse(event.data); } catch { return; }
      if (message.type === "response" && typeof message.id === "string") {
        const resolve = this.pending.get(message.id);
        if (resolve) {
          this.pending.delete(message.id);
          resolve(message);
        }
      }
    });
    server.addEventListener("close", () => { if (this.socket === server) this.socket = null; });
    server.addEventListener("error", () => { if (this.socket === server) this.socket = null; });
    return new Response(null, { status: 101, webSocket: client });
  }
}

function bytesToBase64(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i += 0x8000) {
    binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  }
  return btoa(binary);
}
function base64ToBytes(value) {
  const binary = atob(value);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}
async function sha256(value) {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const parts = url.pathname.split("/").filter(Boolean);
    if (parts[0] === "connect" && parts[1]) {
      const id = env.TUNNELS.idFromName(parts[1]);
      return env.TUNNELS.get(id).fetch(new Request("https://tunnel/connect" + url.search, request));
    }
    if (parts[0] === "api" && parts[1]) {
      const id = env.TUNNELS.idFromName(parts[1]);
      const suffix = parts.slice(2).join("/");
      const target = new URL("https://tunnel/api/" + suffix + url.search);
      return env.TUNNELS.get(id).fetch(new Request(target, request));
    }
    return new Response("TwinAI Relay is running", { headers: { "content-type": "text/plain" } });
  }
};
