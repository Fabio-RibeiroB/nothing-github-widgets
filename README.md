# Nothing GitHub Widgets

Three Nothing-OS-styled Android home-screen widgets shipped in one tiny APK (zero third-party runtime dependencies) plus a provider-agnostic **Voyager** agent skill:

1. **GitHub Heatmap** — Dot-matrix contribution calendar (auto-scales visible weeks to widget width, private contributions included via GitHub GraphQL, streak counter, optional Nothing-red peak highlights).
2. **GitHub Feed (Issues / PRs / Discussions)** — Scrollable Nothing-styled list with whole-row viewport cuts, pinned footer, and red highlights for PRs awaiting your review.
3. **Voyager (North Star Bearing)** — A 3D pixel mini-galleon with billowing sails, fluttering red pennant, wind curls drawn in perspective, and a North Star beacon. Auto-adapts from compact `2x2` tiles to full `2x3+` Compass Ring layouts, a still scene that bobs briefly when you tap the boat or new data arrives, and tap-to-open **Captain's Log** showing the exact PR receipts pulling your repo off course.

## Visual Prototype

Open [docs/prototype.html](docs/prototype.html) in any browser to spin the 3D pixel galleon (`0°–180°`), test wind states, switch Nothing Dark / Light / Lucent themes, and compare Voyager layouts.

## Nothing OS 5.0 Theming

Matches Nothing OS **Classic**, **Dynamic**, and **Translucent ("Lucent")** widget cards automatically with Nothing's `20dp` corner radius, dual-layer `ALPHA_8` tintable masks (mono + `#D71921` red), `/system/fonts` Nothing typography (`Ndot-57`, `NDot57Caps`, `LetteraMonoLL`), and a `JobScheduler` `TriggerContentUri` watcher for instant theme switches.

## Setup

### 1. Android App
1. Download the APK from GitHub Actions (`nothing-github-widgets-apk`) and install it.
2. Open **Nothing GitHub** from your launcher and paste a GitHub Personal Access Token (`read:user`, `repo` for private contributions/repos, `read:discussion` for Discussions).
3. For **Voyager**, enter either:
   - a repo slug (`owner/repo`, reads `.voyager/status.json` from `voyager-status` or default branch using the same PAT), or
   - any direct HTTPS URL to a `status.json` file (Gist, raw URL, or Tailscale endpoint).
4. Add **GitHub Heatmap**, **GitHub Feed**, and/or **Voyager** widgets to your home screen.

### 2. Voyager Skill (Any Agent Provider)

Install the provider-agnostic skill from `skills/voyager`:

```bash
npx skills add Fabio-RibeiroB/nothing-github-widgets --skill voyager
```

Then ask your agent (Claude Code, Codex, Gemini, OpenCode, Cursor, etc.) to:
- **"Chart my North Star with voyager"** → inspects your repo, grills you on Mission, Waypoints, and Non-Goals (Reefs), and writes `.voyager/NORTH_STAR.md`.
- **"Run voyager log"** → classifies recent PRs/commits against `.voyager/NORTH_STAR.md` and writes `.voyager/status.json`.

Or copy [skills/voyager/references/voyager-action.yml](skills/voyager/references/voyager-action.yml) into `.github/workflows/voyager.yml` for hands-off PR-merge updates using any OpenAI-compatible LLM endpoint.

## Building & Previews

GitHub Actions (`.github/workflows/build.yml`) runs Robolectric unit tests (`gradle testDebugUnitTest`), exports dark/light widget preview PNGs (`widget-previews` artifact), and builds the APK on every push and pull request.
