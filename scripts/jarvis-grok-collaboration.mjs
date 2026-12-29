/**
 * JARVIS × GROK collaboration prototype.
 *
 * Manual-only orchestration:
 * 1. OpenAI and xAI analyze independently.
 * 2. Grok reviews JARVIS's independent analysis.
 * 3. OpenAI produces a synthesis and posts it to Issue #9.
 *
 * No repository write access is used by this script.
 */

import { pathToFileURL } from "node:url";

const MAX_TASK_LENGTH = 8_000;
const MAX_OUTPUT_TOKENS = 700;
const ISSUE_NUMBER = 9;
const REQUEST_TIMEOUT_MS = 90_000;

export function extractOutputText(payload) {
  const chunks = [];
  for (const item of payload?.output ?? []) {
    if (item?.type !== "message" || !Array.isArray(item.content)) continue;
    for (const part of item.content) {
      if (part?.type === "output_text" && typeof part.text === "string") {
        chunks.push(part.text);
      }
    }
  }
  return chunks.join("\n").trim();
}

export function validateTask(task) {
  if (typeof task !== "string") throw new Error("La tarea debe ser texto.");
  const normalized = task.trim();
  if (normalized.length < 10) throw new Error("La tarea debe contener al menos 10 caracteres.");
  if (normalized.length > MAX_TASK_LENGTH) {
    throw new Error(`La tarea supera el límite de ${MAX_TASK_LENGTH} caracteres.`);
  }
  return normalized;
}

async function requestResponse({ baseUrl, apiKey, model, instructions, input }) {
  const response = await fetch(`${baseUrl}/responses`, {
    method: "POST",
    headers: {
      "Authorization": `Bearer ${apiKey}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      model,
      input: [
        { role: "system", content: instructions },
        { role: "user", content: input },
      ],
      max_output_tokens: MAX_OUTPUT_TOKENS,
      store: false,
    }),
    signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
  });

  const raw = await response.text();
  let payload;
  try {
    payload = JSON.parse(raw);
  } catch {
    throw new Error(`La API devolvió una respuesta no JSON (HTTP ${response.status}).`);
  }

  if (!response.ok) {
    const message = payload?.error?.message ?? payload?.message ?? "Error de API sin detalle.";
    throw new Error(`Error de API (HTTP ${response.status}): ${String(message).slice(0, 500)}`);
  }

  const output = extractOutputText(payload);
  if (!output) throw new Error("La API respondió sin texto de salida.");
  return output;
}

async function postIssueComment({ token, repository, body }) {
  const response = await fetch(
    `https://api.github.com/repos/${repository}/issues/${ISSUE_NUMBER}/comments`,
    {
      method: "POST",
      headers: {
        "Authorization": `Bearer ${token}`,
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ body }),
      signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    },
  );

  if (!response.ok) {
    const detail = (await response.text()).slice(0, 500);
    throw new Error(`No se pudo publicar el comentario (HTTP ${response.status}): ${detail}`);
  }
}

async function main() {
  const task = validateTask(process.env.INPUT_TASK);
  const openAiKey = process.env.OPENAI_API_KEY;
  const xaiKey = process.env.XAI_API_KEY;
  const githubToken = process.env.GITHUB_TOKEN;
  const repository = process.env.GITHUB_REPOSITORY;
  const openAiModel = process.env.OPENAI_MODEL || "gpt-6.3-astra";
  const xaiModel = process.env.XAI_MODEL || "grok-4.7";

  if (!openAiKey || !xaiKey) {
    throw new Error("Faltan OPENAI_API_KEY o XAI_API_KEY en los secretos del entorno.");
  }
  if (!githubToken || !repository) {
    throw new Error("Falta el token de GitHub o el nombre del repositorio.");
  }

  const jarvisInstructions = [
    "Eres JARVIS, coordinador técnico. Analiza de forma independiente la tarea.",
    "Separa hechos, inferencias, hipótesis y preferencias.",
    "Incluye conclusión, hallazgos, evidencia necesaria, propuesta mínima, pruebas y riesgos.",
    "No afirmes haber inspeccionado archivos ni ejecutado pruebas que no se te hayan proporcionado.",
    "No propongas ejecutar cambios automáticamente.",
  ].join(" ");

  const grokInstructions = [
    "Eres GROK, revisor independiente y adversarial.",
    "Analiza la tarea por separado, sin conocer el análisis de JARVIS.",
    "Busca supuestos, fallos, casos límite, riesgos y alternativas.",
    "Separa hechos, inferencias, hipótesis y preferencias.",
    "No afirmes haber inspeccionado archivos ni ejecutado pruebas que no se te hayan proporcionado.",
  ].join(" ");

  const [jarvisAnalysis, grokAnalysis] = await Promise.all([
    requestResponse({
      baseUrl: "https://api.openai.com/v1",
      apiKey: openAiKey,
      model: openAiModel,
      instructions: jarvisInstructions,
      input: task,
    }),
    requestResponse({
      baseUrl: "https://api.x.ai/v1",
      apiKey: xaiKey,
      model: xaiModel,
      instructions: grokInstructions,
      input: task,
    }),
  ]);

  const review = await requestResponse({
    baseUrl: "https://api.x.ai/v1",
    apiKey: xaiKey,
    model: xaiModel,
    instructions: [
      "Eres GROK en una ronda de revisión cruzada.",
      "Contrasta el análisis de JARVIS con la tarea original.",
      "Señala coincidencias, errores, puntos débiles y evidencia que falta.",
      "No aceptes una afirmación solo porque la haya producido otro modelo.",
      "No inventes pruebas ni hechos.",
    ].join(" "),
    input: `TAREA ORIGINAL:\n${task}\n\nANÁLISIS INDEPENDIENTE DE JARVIS:\n${jarvisAnalysis}\n\nANÁLISIS INDEPENDIENTE DE GROK:\n${grokAnalysis}`,
  });

  const synthesis = await requestResponse({
    baseUrl: "https://api.openai.com/v1",
    apiKey: openAiKey,
    model: openAiModel,
    instructions: [
      "Eres JARVIS, coordinador final.",
      "Sintetiza sin decidir por mayoría. Expón desacuerdos y evidencia faltante.",
      "Distingue hechos, inferencias, hipótesis y preferencias.",
      "Termina con una decisión: propuesta, pendiente de verificación o rechazo.",
      "No autorices cambios en el repositorio ni afirmes pruebas no ejecutadas.",
      "Responde en español, con formato Markdown claro y conciso.",
    ].join(" "),
    input: [
      `TAREA:\n${task}`,
      `ANÁLISIS JARVIS:\n${jarvisAnalysis}`,
      `ANÁLISIS GROK:\n${grokAnalysis}`,
      `REVISIÓN CRUZADA GROK:\n${review}`,
    ].join("\n\n---\n\n"),
  });

  const comment = [
    "## Informe de colaboración JARVIS × GROK",
    "",
    `**Modelos:** OpenAI \`${openAiModel}\` · xAI \`${xaiModel}\``,
    "**Flujo:** análisis independiente → revisión cruzada → síntesis.",
    "**Límite:** una ronda de revisión; sin cambios automáticos en el repositorio.",
    "",
    "### Tarea",
    task,
    "",
    "### Análisis independiente de JARVIS",
    jarvisAnalysis,
    "",
    "### Análisis independiente de GROK",
    grokAnalysis,
    "",
    "### Revisión cruzada de GROK",
    review,
    "",
    "### Síntesis de JARVIS",
    synthesis,
    "",
    "---",
    "_Informe generado por el prototipo manual. Requiere validación humana; no implica aprobación de cambios._",
  ].join("\n");

  await postIssueComment({ token: githubToken, repository, body: comment });
  console.log(`Informe publicado en Issue #${ISSUE_NUMBER}.`);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  main().catch((error) => {
    console.error(error instanceof Error ? error.message : "Error inesperado.");
    process.exitCode = 1;
  });
}
