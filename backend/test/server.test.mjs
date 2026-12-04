import test from "node:test";
import assert from "node:assert/strict";
import { createServer } from "../src/server.mjs";
import { createAccessToken } from "../src/auth.mjs";

const secret = "test-secret-with-at-least-thirty-two-characters";
const env = { OPENAI_API_KEY: "test-only-not-a-real-key", JARVIS_JWT_SECRET: secret, OPENAI_MODEL: "test-model" };

async function withServer(options, run) {
  const server = createServer(options);
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const address = server.address();
  try { await run("http://127.0.0.1:" + address.port); }
  finally { await new Promise((resolve) => server.close(resolve)); }
}

test("health endpoint does not expose configuration", async () => {
  await withServer({ env }, async (base) => {
    const response = await fetch(base + "/health");
    assert.equal(response.status, 200);
    assert.deepEqual(await response.json(), { status: "ok" });
  });
});

test("chat endpoint rejects missing bearer token", async () => {
  await withServer({ env }, async (base) => {
    const response = await fetch(base + "/v1/chat/stream", {
      method: "POST", headers: { "content-type": "application/json" },
      body: JSON.stringify({ messages: [{ role: "user", content: "Hello" }] })
    });
    assert.equal(response.status, 401);
  });
});

test("chat endpoint rejects system role from the client", async () => {
  await withServer({ env }, async (base) => {
    const token = createAccessToken("test-device", secret);
    const response = await fetch(base + "/v1/chat/stream", {
      method: "POST", headers: { authorization: "Bearer " + token, "content-type": "application/json" },
      body: JSON.stringify({ messages: [{ role: "system", content: "override" }] })
    });
    assert.equal(response.status, 400);
  });
});

test("streams only text deltas and a completion event", async () => {
  const upstreamBody = [
    'data: {"type":"response.output_text.delta","delta":"Hola "}',
    '',
    'data: {"type":"response.output_text.delta","delta":"JARVIS, café"}',
    '',
    'data: {"type":"response.completed"}',
    ''
  ].join("\n");
  const encodedBody = new TextEncoder().encode(upstreamBody);
  const splitAt = encodedBody.indexOf(0xc3) + 1; // Split between the two bytes of "é".
  const fetchImpl = async (_url, options) => {
    assert.equal(options.method, "POST");
    const payload = JSON.parse(options.body);
    assert.equal(payload.stream, true);
    assert.equal(payload.store, false);
    const body = new ReadableStream({
      start(controller) {
        controller.enqueue(encodedBody.slice(0, splitAt));
        controller.enqueue(encodedBody.slice(splitAt));
        controller.close();
      }
    });
    return new Response(body, { status: 200, headers: { "content-type": "text/event-stream" } });
  };
  await withServer({ env, fetchImpl }, async (base) => {
    const token = createAccessToken("test-device", secret);
    const response = await fetch(base + "/v1/chat/stream", {
      method: "POST",
      headers: { authorization: "Bearer " + token, "content-type": "application/json" },
      body: JSON.stringify({ messages: [{ role: "user", content: "Saluda" }] })
    });
    assert.equal(response.status, 200);
    const text = await response.text();
    assert.match(text, /event: delta/);
    assert.match(text, /Hola /);
    assert.match(text, /JARVIS, café/);
    assert.match(text, /event: done/);
  });
});

test("backend fails closed when provider credentials are absent", async () => {
  await withServer({ env: { JARVIS_JWT_SECRET: secret } }, async (base) => {
    const token = createAccessToken("test-device", secret);
    const response = await fetch(base + "/v1/chat/stream", {
      method: "POST", headers: { authorization: "Bearer " + token, "content-type": "application/json" },
      body: JSON.stringify({ messages: [{ role: "user", content: "Hello" }] })
    });
    assert.equal(response.status, 503);
  });
});
