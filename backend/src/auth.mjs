import { createHmac, timingSafeEqual } from "node:crypto";

const ISSUER = "jarvis-backend";
const AUDIENCE = "jarvis-android";

function encode(value) {
  return Buffer.from(JSON.stringify(value)).toString("base64url");
}

function signature(input, secret) {
  return createHmac("sha256", secret).update(input).digest("base64url");
}

export function createAccessToken(subject, secret, lifetimeSeconds = 7 * 24 * 60 * 60, nowSeconds = Math.floor(Date.now() / 1000)) {
  if (!secret || secret.length < 32) throw new Error("JARVIS_JWT_SECRET must contain at least 32 characters.");
  if (!subject || typeof subject !== "string" || subject.length > 120) throw new Error("A valid token subject is required.");
  if (!Number.isInteger(lifetimeSeconds) || lifetimeSeconds < 60 || lifetimeSeconds > 30 * 24 * 60 * 60) {
    throw new Error("Token lifetime must be between 60 seconds and 30 days.");
  }
  const header = encode({ alg: "HS256", typ: "JWT" });
  const payload = encode({ iss: ISSUER, aud: AUDIENCE, sub: subject, iat: nowSeconds, exp: nowSeconds + lifetimeSeconds });
  const unsigned = header + "." + payload;
  return unsigned + "." + signature(unsigned, secret);
}

export function verifyAccessToken(token, secret, nowSeconds = Math.floor(Date.now() / 1000)) {
  if (!secret || secret.length < 32 || typeof token !== "string") return null;
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  const unsigned = parts[0] + "." + parts[1];
  const expected = Buffer.from(signature(unsigned, secret));
  const supplied = Buffer.from(parts[2]);
  if (expected.length !== supplied.length || !timingSafeEqual(expected, supplied)) return null;
  try {
    const header = JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
    const claims = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
    if (header.alg !== "HS256" || header.typ !== "JWT") return null;
    if (claims.iss !== ISSUER || claims.aud !== AUDIENCE) return null;
    if (typeof claims.sub !== "string" || !claims.sub || claims.sub.length > 120) return null;
    if (!Number.isInteger(claims.exp) || claims.exp <= nowSeconds) return null;
    if (!Number.isInteger(claims.iat) || claims.iat > nowSeconds + 60) return null;
    return { subject: claims.sub, expiresAt: claims.exp };
  } catch {
    return null;
  }
}
