# JARVIS AI backend (AI-01)

This service proxies the official OpenAI Responses API. The Android app never receives the OpenAI API key.

## Requirements

- Node.js 20 or newer.
- An adult-managed server environment and billing account.
- HTTPS at the public deployment endpoint.
- Server-side secrets: `OPENAI_API_KEY` and a random `JARVIS_JWT_SECRET` of at least 32 characters.

Set secrets in the hosting provider's secret manager. Do not commit real values, add them to Android Gradle properties, or paste them into the app. A ChatGPT subscription does not provide API billing or API credits.

## Configure and run

1. Set `OPENAI_API_KEY`, `JARVIS_JWT_SECRET`, and optionally `OPENAI_MODEL` in the server environment.
2. Run `npm test`.
3. Run `npm start`.
4. Put the backend behind HTTPS. Do not expose the service over plain HTTP on a public network.
5. The adult operator can issue a short-lived device session token on the trusted server with `npm run issue-token -- --` replaced by `npm run issue-token -- <device-label> <days>`. The lifetime is limited to 30 days. Deliver the resulting token to the device owner through a private, supervised setup process. It is not an OpenAI API key.
6. Configure the Android build with the non-secret Gradle property `JARVIS_BACKEND_URL=https://your-backend.example`.

The token issuer prints a bearer token. Treat it as a password: never commit it, put it in screenshots, or send it to support channels. Revoke a device by rotating `JARVIS_JWT_SECRET` (this invalidates all issued device tokens).

## API

- `GET /health`: liveness only; does not report secret/configuration state.
- `POST /v1/chat/stream`: requires a signed, expiring JWT and a JSON body containing up to 24 user/assistant messages. The final message must be from the user.

The server enforces request-size, message-size, output-token and per-device request limits. It uses Responses API `stream: true` and `store: false`, forwarding text deltas as SSE events named `delta`, `done`, and `error`.

Conversation context is supplied by the Android client on each request. The server does not persist transcripts. Usage is still billable for every request; sending previous messages again counts toward input usage. Configure provider-side spending limits and monitor usage in the adult-managed API account.

## Security notes and current limitations

- The JWT signing secret and OpenAI key remain server-only.
- Android stores only the short-lived device token encrypted with Android Keystore.
- Tokens are bearer credentials and can be extracted from a compromised/unlocked device; use short lifetimes and rotate the signing secret to revoke all tokens.
- The initial in-memory rate limiter resets on server restart and is not shared across multiple server instances. Production multi-instance deployment needs a shared rate-limit store.
- Add monitoring/alerts and a durable per-device revocation list before wider deployment.
- No audio is uploaded by this phase; this is text chat with streaming. Voice/STT/TTS and Realtime API are later phases.
- Never claim the Galaxy A30s is validated until tested physically.
