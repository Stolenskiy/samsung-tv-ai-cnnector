---
name: write-spec
description: Write, refine and approve a TV Agent feature or spike spec from the templates in docs/specs/_templates — stable requirement IDs, EARS wording, acceptance criteria, verification, plan, approval gate. Use before implementing any feature, when a spec turns out wrong during implementation, or when the user asks to draft or change a spec.
---

# Write a spec

## 1. Gather

- The feature entry in `features.json` (id, epic, dependencies, verification).
- `docs/product/vision.md` (scenarios S*, constraints C*), `docs/architecture/overview.md`, the
  ADRs the feature touches, the parent spec if it refines one.
- Evidence: `docs/device/*.md` (measured facts win over research), then `docs/research/`.
  Treat "reported", "community" and "assumption" items as hypotheses; say so in the spec.
- Protocol details come from primary sources (library source code, official docs). Record the
  source and date in the spec's Context.

## 2. Write

Copy `docs/specs/_templates/feature-spec.md` (or `spike-spec.md`) to
`docs/specs/<area>/<FEATURE-ID>-<slug>.md`. Areas: `foundation`, `tv-control`, `device-spike`,
`catalog`, `memory`, `skills`, `remote`, `maintenance`, `distribution`.

- Requirement IDs: `<AREA>-<TOPIC>-R<n>`, uppercase, unique across all specs
  (`grep -rn "<AREA>-<TOPIC>-R" docs/specs` before choosing). Never renumber or reuse; withdraw
  instead.
- One behaviour per requirement, EARS form ("When <trigger>, the system shall <response>").
  Include the unwanted-behaviour cases (TV off, timeout, missing token, unknown TV name).
- Every requirement has at least one acceptance criterion and a planned automated test; behaviour
  only the real TV can show also gets an on-device step.
- MCP tools: name (`snake_case`, area prefix), parameters with descriptions, result text shape,
  and the optional `tv` argument (ADR-0006).
- Out of scope and open questions are explicit; open questions name who answers them.
- Plan: 3–8 ordered tasks, each a commit.

## 3. Approval gate

- Needs the user's approval: anything that changes product behaviour, scope, external
  dependencies (new library, service or account) or constraints. Ask in Ukrainian with a short
  summary: what the feature does, the tool names and arguments, what is out of scope, what needs
  the TV. Record `Approval: approved-by: user, YYYY-MM-DD` and set `Status: approved`.
- May be self-approved: a refinement of an approved parent spec with no new product decision.
  Record `Approval: approved-by: agent (refinement of <parent>)`.
- Then set the feature's `status` in `features.json` to `spec-approved` and its `spec` path.

## 4. Keep it true

- When implementation or an on-device check shows the spec was wrong, change the spec in the same
  commit as the code and add a changelog line with the reason and the evidence.
- A change that alters behaviour the user approved goes back through the gate.
- After implementation set `Status: implemented`; the feature becomes `done` in `features.json`
  only when its verification passed (see `AGENTS.md`).
