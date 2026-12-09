# NOTES: CLASSIFIER helper (repeat classifier and Curated gate)

Worktree `/home/user/wt/classifier`, branch `wt/classifier`. Brief: `wip-1.1/briefs/07-classifier.md`.

Started: Wed Dec 9 13:36:59 UTC 2026. Base commit e07e80e.

Scratch directory (outside the repository): `/home/user/work/classifier-scratch/`. It holds the
unmodified engine bundle built from e07e80e (`engine-old.js`, SHA-256 12f77f74...3ab8b69) for
before and after comparisons, and the scan scripts.

## Status

- [ ] Part 1: repeat classifier (`engine/src/policy.js`)
- [ ] Part 2: Curated gate (`engine/src/adapter.js`: `curatedAccepts`, `curatedSet`, `parseCuratedRules`)
- [ ] Full host suite (`bash tooling/cloud_session.sh check`)

## Read before starting

`00-common.md`, `07-classifier.md`, `docs/PLAN-1.1.md` (all), `AGENTS.md`, `wip-1.1/README.md` (all),
`HANDOFF.md` (all), `data/CURATED_NOTICE.md`, `engine/src/policy.js`, `engine/src/adapter.js`,
`scripts/data/quality.js`, `engine/tests/policy.test.mjs`, `engine/tests/curated.test.mjs`,
`engine/tools/bench-evaluate.mjs`, the reviewers' scripts `repro_classifier.mjs`, `t10` to `t14`,
`t20` to `t22`, `t24` and their saved output.

## Decisions

(filled in as work proceeds)

## Measurements

(filled in as work proceeds; each with the command that produced it)

## Edits outside my own files

(none so far)

## Open questions

(none so far)
