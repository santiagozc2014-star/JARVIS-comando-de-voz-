import test from "node:test";
import assert from "node:assert/strict";
import {
  extractOutputText,
  validateTask,
} from "./jarvis-grok-collaboration.mjs";

test("extractOutputText collects output_text from message items only", () => {
  const payload = {
    output: [
      { type: "reasoning", summary: [{ type: "summary_text", text: "hidden reasoning" }] },
      {
        type: "message",
        content: [
          { type: "output_text", text: "First paragraph." },
          { type: "refusal", refusal: "not included" },
          { type: "output_text", text: "Second paragraph." },
        ],
      },
    ],
  };

  assert.equal(extractOutputText(payload), "First paragraph.\nSecond paragraph.");
});

test("extractOutputText handles missing or empty output", () => {
  assert.equal(extractOutputText({}), "");
  assert.equal(extractOutputText({ output: [] }), "");
});

test("validateTask trims valid task text", () => {
  assert.equal(validateTask("  Review the lifecycle race.  "), "Review the lifecycle race.");
});

test("validateTask rejects too-short, non-string and oversized tasks", () => {
  assert.throws(() => validateTask("short"), /al menos 10 caracteres/);
  assert.throws(() => validateTask(null), /debe ser texto/);
  assert.throws(() => validateTask("x".repeat(8_001)), /supera el límite/);
});
