import http from "node:http";
import { verifyAccessToken } from "./auth.mjs";

const MAX_BODY_BYTES = 48 * 1024;
const MAX_MESSAGES = 24;
const MAX_MESSAGE_CHARS = 8_000;
const MAX_TOTAL_CHARS = 32_000;
const DEFAULT_INSTRUCTIONS = "You are JARVIS, a helpful conversational assistant. Reply in the language used by the user. Be accurate, clear, and honest about uncertainty.";

function sendJson(res, status, value) {
  res.writeHead(status, { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" });
  res.end(JSON.stringify(value));
}

function sendSse(res, event, value) {
  if (res.destroyed || res.writableEnded) return;
  res.write("event: " + event + "\ndata: " + JSON.stringify(value) + "\n\n");
}

async function readJson(req) {
  const chunks = [];
  let size = 0;
  for await (const chunk of req) {
    size += chunk.length;
    if (size > MAX_BODY_BYTES) throw Object.assign(new Error("Request body too large."), { status: 413 });
    chunks.push(chunk);
  }
  try {
    return JSON.parse(Buffer.concat(chunks).toString("utf8"));
  } catch {
    throw Object.assign(new Error("Invalid JSON body."), { status: 400 });
  }
}

function validateMessages(value) {
  if (!Array.isArray(value) || value.length < 1 || value.length > MAX_MESSAGES) return false;
  let total = 0;
  for (const message of value) {
    if (!message || !["user", "assistant"].includes(message.role) || typeof message.content !== "string") return false;
    const content = message.content.trim();
    if (!content || content.length > MAX_MESSAGE_CHARS) return false;
    total += content.length;
  }
  return total <= MAX_TOTAL_CHARS && value[value.length - 1].role === "user";
}

function createRateLimiter(maxPerMinute, now = Date.now) {
  const windows = new Map();
  return (subject) => {
    const currentWindow = Math.floor(now() / 60_000);
    const previous = windows.get(subject);
    if (!previous || previous.window !== currentWindow) {
      windows.set(subject, { window: currentWindow, count: 1 });
      return true;
    }
    if (previous.count >= maxPerMinute) return false;
    previous.count += 1;
    return true;
  };
}

function parseUpstreamSseChunk(buffer, onEvent) {
  const lines = buffer.split("\n");
  const remainder = lines.pop() ?? "";
  for (const line of lines) {
    if (!line.startsWith("data:")) continue;
    const data = line.slice(5).trim();
    if (!data || data === "[DONE]") continue;
    try { onEvent(JSON.parse(data)); } catch { /* Ignore malformed upstream event frames. */ }
  }
  return remainder;
}

export function createServer({ env = process.env, fetchImpl = fetch, now = Date.now } = {}) {
  const maxPerMinute = Math.max(1, Math.min(120, Number(env.JARVIS_MAX_REQUESTS_PER_MINUTE ?? 20) || 20));
  const maxOutputTokens = Math.max(64, Math.min(2_000, Number(env.JARVIS_MAX_OUTPUT_TOKENS ?? 800) || 800));
  const allowRequest = createRateLimiter(maxPerMinute, now);

  return http.createServer(async (req, res) => {
    if (req.method === "GET" && req.url === "/health") {
      return sendJson(res, 200, { status: "ok" });
    }
    if (req.method !== "POST" || req.url !== "/v1/chat/stream") {
      return sendJson(res, 404, { error: { code: "not_found", message: "Endpoint not found." } });
    }
    if (!env.OPENAI_API_KEY || !env.JARVIS_JWT_SECRET || env.JARVIS_JWT_SECRET.length < 32) {
      return sendJson(res, 503, { error: { code: "server_not_configured", message: "AI backend is not configured." } });
    }

    const auth = req.headers.authorization ?? "";
    const match = /^Bearer\s+(.+)$/i.exec(auth);
    const identity = match ? verifyAccessToken(match[1], env.JARVIS_JWT_SECRET, Math.floor(now() / 1000)) : null;
    if (!identity) return sendJson(res, 401, { error: { code: "unauthorized", message: "A valid JARVIS session is required." } });
    if (!allowRequest(identity.subject)) {
      return sendJson(res, 429, { error: { code: "rate_limited", message: "Request limit reached. Try again shortly." } });
    }

    let body;
    try {
      body = await readJson(req);
    } catch (error) {
      return sendJson(res, error.status ?? 400, { error: { code: "invalid_request", message: error.message } });
    }
    if (!body || typeof body !== "object" || !validateMessages(body.messages)) {
      return sendJson(res, 400, { error: { code: "invalid_messages", message: "Conversation messages are invalid or exceed the configured limits." } });
    }

    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(new Error("Upstream timeout.")), 60_000);
    res.on("close", () => {
      if (!res.writableEnded) controller.abort(new Error("Client disconnected."));
    });

    try {
      const upstream = await fetchImpl("https://api.openai.com/v1/responses", {
        method: "POST",
        headers: {
          authorization: "Bearer " + env.OPENAI_API_KEY,
          "content-type": "application/json"
        },
        body: JSON.stringify({
          model: env.OPENAI_MODEL || "gpt-5.5",
          instructions: DEFAULT_INSTRUCTIONS,
          input: body.messages.map(({ role, content }) => ({ role, content })),
          stream: true,
          store: false,
          max_output_tokens: maxOutputTokens
        }),
        signal: controller.signal
      });

      if (!upstream.ok) {
        const status = upstream.status === 429 ? 429 : upstream.status >= 500 ? 503 : 502;
        return sendJson(res, status, { error: { code: status === 429 ? "provider_rate_limited" : "provider_unavailable", message: "The AI provider could not complete the request." } });
      }
      if (!upstream.body) return sendJson(res, 502, { error: { code: "empty_provider_stream", message: "The AI provider returned no stream." } });

      res.writeHead(200, {
        "content-type": "text/event-stream; charset=utf-8",
        "cache-control": "no-cache, no-transform",
        connection: "keep-alive",
        "x-accel-buffering": "no"
      });
      let buffer = "";
      const decoder = new TextDecoder("utf-8");
      let completed = false;
      let failed = false;
      for await (const chunk of upstream.body) {
        // Preserve multi-byte UTF-8 characters when a network chunk ends mid-character.
        buffer += decoder.decode(chunk, { stream: true });
        buffer = parseUpstreamSseChunk(buffer, (event) => {
          if (event.type === "response.output_text.delta" && typeof event.delta === "string") {
            sendSse(res, "delta", { text: event.delta });
          } else if (event.type === "response.completed") {
            completed = true;
            sendSse(res, "done", {});
          } else if (event.type === "error" || event.type === "response.failed") {
            failed = true;
            sendSse(res, "error", { message: "The AI provider reported an error." });
          }
        });
        if (controller.signal.aborted || res.destroyed) break;
      }
      buffer += decoder.decode();
      if (buffer.length > 0) {
        parseUpstreamSseChunk(buffer + String.fromCharCode(10), (event) => {
          if (event.type === "response.output_text.delta" && typeof event.delta === "string") sendSse(res, "delta", { text: event.delta });
          else if (event.type === "response.completed") { completed = true; sendSse(res, "done", {}); }
          else if (event.type === "error" || event.type === "response.failed") { failed = true; sendSse(res, "error", { message: "The AI provider reported an error." }); }
        });
      }
      if (!res.destroyed && !res.writableEnded) {
        if (!completed && !failed) sendSse(res, "error", { message: "The response stream ended before completion." });
        res.end();
      }
    } catch (error) {
      if (!res.headersSent) {
        sendJson(res, 502, { error: { code: "upstream_error", message: "The AI provider is temporarily unavailable." } });
      } else if (!res.destroyed && !res.writableEnded) {
        sendSse(res, "error", { message: "The connection was interrupted." });
        res.end();
      }
    } finally {
      clearTimeout(timeout);
    }
  });
}

if (import.meta.url === "file://" + process.argv[1]) {
  const port = Number(process.env.PORT ?? 8080);
  const server = createServer();
  server.listen(port, "0.0.0.0", () => process.stdout.write("JARVIS AI backend listening on port " + port + "\n"));
}
