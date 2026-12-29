# JARVIS × GROK collaboration prototype

## Status

Experimental prototype on branch `jarvis/collab-integration-2026-12-29`.
It is not enabled on the default branch and does not change Android application code.

## Flow

A manually dispatched GitHub Actions workflow:

1. Sends the task independently to the configured OpenAI and xAI Responses APIs.
2. Sends both initial analyses to Grok for one cross-review round.
3. Sends the task, both initial analyses and the cross-review to OpenAI for a final synthesis.
4. Publishes the report as a comment on Issue #9.

The workflow does not trigger on comments or pushes. This avoids loops and unexpected API usage.
It does not edit files, create commits, change branches, approve PRs or merge code.

## Privacy and cost controls

- The target repository is public and the report is posted publicly on Issue #9.
- Do not submit passwords, API keys, personal information, private documents or confidential material.
- Both API requests set `store: false`; this is a request setting, not a promise that providers retain no operational or abuse-monitoring logs.
- The prototype makes four model requests per run: two independent analyses, one Grok cross-review and one OpenAI synthesis.
- Each response is capped at 700 output tokens and each task is limited to 8,000 characters.
- Provider usage may incur charges. An adult responsible for the account must review provider terms, account eligibility, billing and usage limits before configuring credentials.
- Never paste credentials into Issues, chat messages, source files or workflow inputs.

## Required GitHub Actions secrets

Only after an adult responsible for the accounts has reviewed and approved API use, configure these repository secrets:

- `OPENAI_API_KEY`
- `XAI_API_KEY`

The built-in `GITHUB_TOKEN` is supplied by GitHub Actions. Its workflow permissions are limited to reading repository contents and writing issue comments.

## Activation limitation

GitHub requires a `workflow_dispatch` workflow file to exist on the repository's default branch before it can be manually dispatched. Therefore this prototype must first be reviewed in its draft pull request. It is not runnable from this isolated branch through the Actions UI until the workflow is approved and made available on the default branch.

## Validation

The workflow runs the local Node.js unit tests before making any model request.
Live provider calls and public issue posting have not been executed as part of this implementation.
