import { createAccessToken } from "../src/auth.mjs";

const secret = process.env.JARVIS_JWT_SECRET;
const subject = process.argv[2];
const days = Number(process.argv[3] ?? "7");

if (!subject) {
  process.stderr.write("Usage: npm run issue-token -- <device-label> [lifetime-days]\n");
  process.exit(2);
}
if (!Number.isFinite(days) || days <= 0 || days > 30) {
  process.stderr.write("Lifetime must be greater than 0 and no more than 30 days.\n");
  process.exit(2);
}

try {
  const token = createAccessToken(subject, secret, Math.floor(days * 24 * 60 * 60));
  process.stdout.write(token + "\n");
} catch (error) {
  process.stderr.write(error.message + "\n");
  process.exit(1);
}
