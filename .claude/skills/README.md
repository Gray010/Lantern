# Skills index

Claude Code only loads skills one folder deep (`.claude/skills/<name>/SKILL.md`), so categories are folder-name prefixes. Licences and upstream links: SOURCES.md.

## `control-` Phone control: accessibility agent, AppFunctions, permissions, assistant role
- `control-pokeclaw-android-ai-agent`
- `control-appfunctions`
- `control-android-permissions-security`
- `control-runtime-permissions`
- `control-android-voice-assistant`
- `control-android-intent-security`

## `background-` Background work: WorkManager, coroutines, flows, storage
- `background-workmanager`
- `background-android-background-task-specialist`
- `background-kotlin-coroutines`
- `background-kotlin-flows`
- `background-datastore`
- `background-state-and-background-footguns`

## `perf-` Battery, memory and speed
- `perf-mobile-energy-efficiency-review`
- `perf-gc-mobile-android`
- `perf-android-performance-memory-leak-prevention`
- `perf-anr-audit-and-fix`
- `perf-generating-baseline-profiles`
- `perf-auditing-compose-performance`
- `perf-jetpack-compose-performance`
- `perf-deferring-state-reads`
- `perf-choosing-derivedstateof`
- `perf-using-efficient-effects`
- `perf-collecting-flows-safely`
- `perf-diagnosing-compose-stability`
- `perf-ordering-modifier-chains`
- `perf-optimizing-lazy-layouts`

## `light-` Ultra light: R8 shrinking, release size
- `light-configuring-r8-for-compose`
- `light-r8-analyzer`
- `light-android-release-signing`

## `ui-` UI: Compose, motion, design, accessibility, Rive
- `ui-compose`
- `ui-compose-expert`
- `ui-compose-motion`
- `ui-compose-graphics`
- `ui-mobile-principles`
- `ui-android-ux`
- `ui-material-design-3-ui`
- `ui-edge-to-edge`
- `ui-android-accessibility`
- `ui-compose-screens-footguns`
- `ui-compose-visuals-footguns`
- `ui-rive-rigging-components`
- `ui-cast` (genjutsu: animate one existing UI)
- `ui-paint` (genjutsu: whole visual look and design system)
- `ui-bunshin` (genjutsu: whole website with a team of agents; web only, not for the app)
- `ui-genjutsu` folder holds the shared `_jutsu` modules the three above load (no SKILL.md of its own)

## `core-` Core Android: baseline, debugging, testing, CI
- `core-android-dev`
- `core-android-debugging`
- `core-android-testing`
- `core-testing-setup`
- `core-footgun-scan`
- `core-android-ci-distribution`
- `core-security-audit` (Cloudflare: security audit of the codebase)
- `core-egm-brainstorm`, `core-egm-draft`, `core-egm-review`, `core-egm-review-loop`, `core-egm-resolve`, `core-egm-lite`, `core-egm-bootstrap`, `core-egm-drift-report` (Google Elephant-Goldfish Model: full-context "elephant" drafts a design, fresh-context "goldfish" subagents review it blind). Shared files: `.claude/egm/` (personas, standards, docs); reviewer subagents: `.claude/agents/`.

## `widget-` Widgets (Glance)
- `widget-glance-appwidget-updates-and-memory`
- `widget-glance-canonical-layouts`
- `widget-glance-app-widgets`
