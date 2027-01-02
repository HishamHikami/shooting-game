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
- **Squad size is decided per mission, by the owner: ask before building or changing a mission.**
  Chapter 1 (Dust Gate) is 4 (you and 3 squadmates). Other chapters and side missions will take
  different numbers; it isn't fixed at 4. The code still has one size for all (`Roster.SQUAD_SIZE`,
  `SideMissionSquadTest`); make it a per-level setting when the first mission with another size is agreed.
- **The player is Command, and Command speaks** (owner's decision, 31 Dec 2026). The voice on the radio in
  the Instagram videos is the player. In the game the player is not silent: every order, ask and answer the
  player gives is spoken in Command's voice, from chapter 1 on. Don't build a feature that has the player give
  orders or talk without writing Command's lines for it: the lines go on a sheet for approval, then get
  recorded once. Command's voice is Damyen (`cLZJjgQQOC6OGbBGwVS6`, owner's pick, 31 Dec 2026; `voice/lines/command.txt`).
- **The master save** (`Settings.slot`, 3 careers): every career value is stored under `s<slot>.<key>`; options
  and the loadout are shared. Anything new a career should remember goes in a slot key (or `BaseState`).
- **The Base** (`core/Base.kt`, `core/Scenes.kt`, `BasePanel`): all 12 soldiers live there and move between
  places; operations and the squad pick start from its ops room. Romance is only between a man and a woman
  (owner's rule), Command is a man; `BaseTest` checks it.
- **No scripted couples in the game** (owner's decision, 31 Dec 2026): who falls for whom comes from each career's
  own chemistry (`BaseState.sparks`, rolled per career) and what the pair goes through. Hawk + Echo is the Instagram
  content's story, not the game's: their lines carry `spark hawk+echo` and play only when a career rolls it. Any line
  about a pair's romance needs that pair's spark (`· spark a+b` on a talk, `spark a+b` / `couple a+b` in a Base scene).
- **Saved enums are stored by ordinal:** `HvtState`, `Merit`. Add new values at the end only.
- Tests: `./gradlew :shared:desktopTest :app:testDebugUnitTest --offline`.
