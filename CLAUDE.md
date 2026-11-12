# Notes for working on Siegeline

- **New missions and side missions** must follow the rules in [docs/LEVEL_DESIGN.md](docs/LEVEL_DESIGN.md):
  - a main route;
  - two or more alternatives;
  - a shortcut with a cost;
  - two or more threats, each with an answer;
  - a bonus job;
  - the checks (reachability, safe start, checkpoints, tests).
  Update the audit table there when a map changes.
- **Story:** every way a mission can end must open a side mission or be a filed lead (`Campaign.storyHooks`).
  See [docs/STORY.md](docs/STORY.md), and keep its chain and lead list in step with the code.
  `StoryHooksTest` enforces the rule.
- **Saved enums are stored by ordinal:** `HvtState`, `Merit`. Add new values at the end only.
- Tests: `./gradlew :shared:desktopTest :app:testDebugUnitTest --offline`.
