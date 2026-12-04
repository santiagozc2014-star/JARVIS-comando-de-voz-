import test from "node:test";
import assert from "node:assert/strict";
import { createAccessToken, verifyAccessToken } from "../src/auth.mjs";

const secret = "unit-test-secret-with-more-than-thirty-two-characters";

test("issued token validates for the intended audience", () => {
  const token = createAccessToken("test-device", secret, 600, 1_000);
  const claims = verifyAccessToken(token, secret, 1_100);
  assert.equal(claims.subject, "test-device");
  assert.equal(claims.expiresAt, 1_600);
});

test("expired token is rejected", () => {
  const token = createAccessToken("test-device", secret, 60, 1_000);
  assert.equal(verifyAccessToken(token, secret, 1_061), null);
});

test("tampered token is rejected", () => {
  const token = createAccessToken("test-device", secret);
  const tampered = token.slice(0, -1) + (token.endsWith("a") ? "b" : "a");
  assert.equal(verifyAccessToken(tampered, secret), null);
});

test("weak signing secret is rejected", () => {
  assert.throws(() => createAccessToken("test-device", "short"));
});
