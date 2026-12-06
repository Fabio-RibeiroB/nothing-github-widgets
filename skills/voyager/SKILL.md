---
name: voyager
description: Set up a repo's North Star mission, measurable Waypoints checklist, and Non-Goal Reefs, or score recent PRs/commits to compute a deterministic Voyager heading and publish .voyager/status.json for the Nothing OS Voyager widget. Works with any coding agent provider.
---

# Voyager — North Star & Drift Tracking

Keep a repository sailing toward its **North Star** instead of drifting into AI-era scope creep and slop.

Voyager has two workflows. Pick based on what the user asked (or check whether `.voyager/NORTH_STAR.md` exists):

1. **Chart (`init`)** — Create or revise `.voyager/NORTH_STAR.md` by inspecting the codebase and grilling the user.
2. **Log (`log` / `check`)** — Evaluate recent PRs (or commits) against `.voyager/NORTH_STAR.md`, compute the deterministic heading (`0°–180°`) and wind (`tailwind` / `calm` / `headwind`), and write `.voyager/status.json`.

---

## Workflow 1: Chart a Repo's North Star (`init`)

1. **Recon the codebase first** (do not ask questions the repo already answers):
   - Read `README.md`, package/build manifests, and `git log -n 15 --oneline`.
   - Draft a crisp candidate **North Star** (1 sentence), **2–6 Waypoints Ahead** (concrete milestones plotted on the current leg), and **3–5 Reefs / Non-Goals** (explicit drift red lines).
2. **Grill the user briefly** (one question at a time, max 4–5 sharp questions):
   - Challenge vague missions ("improve developer experience" → what concrete outcome?).
   - Push for **Non-Goals (Reefs)**: *"What shiny feature or abstraction would be tempting to add in a weekend PR, yet would hurt this repo?"*
   - Confirm which Waypoints are plotted **Ahead** (`[ ]`) vs already **Hit** (`[x]`).
3. **Write `.voyager/NORTH_STAR.md`** following [references/NORTH_STAR.template.md](references/NORTH_STAR.template.md).
4. **Ask how they want `.voyager/status.json` updated**:
   - **Skill-driven (zero API key cost)**: run this skill (`voyager log`) whenever you want to update heading, or on a recurring agent schedule.
   - **GitHub Action (hands-off on PR merge)**: copy [references/voyager-action.yml](references/voyager-action.yml) to `.github/workflows/voyager.yml`.
5. Run Workflow 2 once to generate an initial `.voyager/status.json`.

---

## Workflow 2: Log Bearing & Detect Drift (`log`)

1. Read `.voyager/NORTH_STAR.md`. Count unchecked `[ ]` checkboxes (`ahead` — waypoints plotted ahead on the current leg) and checked `[x]` checkboxes (`done` — waypoints hit).
2. Gather the 10 most recently merged PRs sorted by `mergedAt` descending (`gh pr list --state merged --limit 30 --json number,title,url,additions,deletions,body,mergedAt`, then sort by `mergedAt` desc and take top 10 — `gh pr list` orders by PR number, not merge time), falling back to the last 10 non-merge commits (`git log -n 10 --stat`) if the repo doesn't use PRs.
3. Classify **each PR/commit** into exactly one bucket (never guess an angle directly):
   - `on_plan` — directly advances a named Waypoint (`W1`, `W2`, …)
   - `maintenance` — bugfix, tests, CI, docs, or cleanup of existing scope
   - `deviation` — new feature, DSL, or refactor **not** on the Waypoints list
   - `violation` — crosses a Reef (Non-Goal), introduces speculative bloat/abstraction, or reverts/churns recent work
4. Write a concise receipt (`<= 70 chars`) per item citing the exact Waypoint or Reef.
5. Compute **heading** and **wind** deterministically from the classified receipts (index `0` = newest):
   - Bucket target angles: `on_plan = 0`, `maintenance = 12`, `deviation = 75`, `violation = 165`.
   - Item weight: $w_i = 0.85^i \cdot \log_2(2 + \text{additions}_i + \text{deletions}_i)$.
   - `headingDeg = round(sum(angle_i * w_i) / sum(w_i))` clamped to `[0, 180]`.
   - `wind`:
     - `headwind` if any recent item is `violation` OR `(deviation + violation weight) / totalWeight >= 0.40`
     - `tailwind` if `on_plan weight / totalWeight >= 0.45` and no `violation`
     - `calm` otherwise
6. Write `.voyager/status.json` matching the v1 schema (`version: 1`, `repo`, `northStar`, `updatedAt`, `headingDeg`, `wind`, `plan: { ahead, done, total, driftPrs }`, `receipts` — including `total: done + ahead` keeps older widget builds backwards-compatible).
7. **Report the bearing to the user** (`headingDeg`, `wind`, `ahead` waypoints plotted) — and if `headingDeg >= 45`, explicitly surface the drifting PRs and ask whether to **cut the drift** or **promote it onto `.voyager/NORTH_STAR.md`** (intentional course adjustment). If `ahead == 0`, prompt the user to chart the next leg of waypoints.
