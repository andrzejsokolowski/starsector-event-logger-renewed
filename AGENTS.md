# Event Logger - Renewed

These instructions apply to this repository, including when it is opened without the parent mod workspace.
The workspace `AGENTS.md` one folder up still governs releases, packaging, Git identity and communication.

## Venolio

Tasks, history and test lists: the **Event Logger - Renewed board** in the author's Venolio app
(space Local files, page Starsector mods), database `fcc195b1-55e2-444f-be0a-28fc668b5bc6`. Ticket
ids start with ELR. ELR-1 (ticket "Event Logger - Renewed 1.0.0: Events tab of every fleet log
message") holds the author's request. Update the board during the work. Venolio shows no ticket
numbers yet, so find a ticket by its title. Read the board with `query_database` on the database id
above, and open a ticket with `fetch` or `get_page`. Notion is no longer used (since 2026-12-08).
The Venolio tools (`mcp__venolio__*`) are deferred: load them with ToolSearch first.

## What it is

Every fleet log message (the cards at the bottom left of the campaign screen) is kept on an "Events" tab of
the Intel screen. A from-scratch remake of b2c's Event Logger
(https://git.dest-unreachable.net/d-u.net/starsector-eventlogger), which crashed, had wrong version
tracking and needed NativeUI. No code of the original is used. id `event_logger_renewed`, package
`eventloggerrenewed`, staging folder `EventLoggerRenewed`, no dependencies. Plain Java 17.

## Build

`./gradlew releaseZip` compiles against the game (`starsectorPath` in gradle.properties), runs the checks and
writes `EventLoggerRenewed.zip`. `checkNoForbiddenApis` fails the build on java.io, java.nio.file,
java.lang.reflect, or any named game class outside `api` except CampaignEngine, CampaignUIPersistentData and
IntelTabData. `checkLog` runs `test/src/.../LogCheck` (saved entries round trip).

## How it works

- `MessageWatcher`: every card goes through `CampaignState.getMessageList().getMessages()`, plain text lines too
  (`addMessage(String)` wraps them in a MessageIntel). Each frame the cards are compared with last frame's by
  identity; a new card is copied once from `card.getInfo()` (the card's own tooltip), label by label: first
  label = title with its colour, the rest = lines. If the text is not built yet it waits up to 30 frames, then
  falls back to the intel's title.
- `EventLog`: an `ArrayList` in sector persistent data (`event_logger_renewed_log`), one `ArrayList<String>` per
  entry: date, icon, title, title colour in hex, then one string per line. Only Java types in the save, so
  removing the mod is safe. Newest 2000 kept. On load every entry is decoded and stored again, so only what
  `encode()` wrote is ever saved; anything else is dropped.
- The save is XML 1.0 (XStream over the JDK's StAX writer and reader, see `CampaignGameManager`). The writer
  copies control characters (U+0000 to U+001F except tab, LF, CR), lone surrogates, U+FFFE and U+FFFF into the
  file as they are, and the reader then refuses the whole save. Never use one as a separator, and pass every
  logged string through `LogEntry.clean`. 1.0.0 and 1.0.1 split fields with U+001E and lines with U+001F, and
  every save holding an entry failed to load ("An invalid XML character (Unicode: 0x1e)", ELR-1 Changes).
- `checkLog` saves and loads the log through the game's XStream 1.4.10 and StaxDriver (the same `--add-opens`
  as the game's vmparams), and checks that the old U+001E form still fails there.
- `EventsTab`: when the INTEL core tab is open (docked: the encounter dialog's core, as
  `CampaignState.getCurrentCoreTab` decides), finds the intel tab panel (`getCurrentTab`, has `getEventsPanel`),
  adds a button holder right of the last child in the tab button row and the `EventsPanel` page below it.
  The game picks its page from `IntelTabData.getSelectedTabIndex()` (0 Intel, 1 Planets, 2 Factions, anything
  else falls to Intel). Events uses 50. While selected, the game's three pages (`getEventsPanel`,
  `getPlanetsPanel`, `getFactionPanel`) are faded to 0, which also stops their input. A game button press
  fades its page in and sets its index itself. If no game page is visible 3 frames after leaving Events, the
  faded ones are given back.
- `Reflect`: method handles by name only. The game's UI class names change with every hotfix.
- Show button: `IntelTabData.setSelectedTabIndex(0)`, `setSelectedIntel`, then
  `showCoreUITab(INTEL, intel)`, the same path a fleet log card click takes.
- `EventsPanel` rows: a `TooltipMakerAPI` places every new element `belowLeft` of the one added just before it
  (`StandardTooltipV2Expandable.addCustom`, `prev`), not at `getHeightSoFar()`. So after the Show button is
  added and moved beside its row (`rightOfMid`), a zero-height `addSpacer` is moved back `belowLeft(row, 0)`
  before the next row. 1.0.0 to 1.0.2 moved the button with `inTL` and nothing else, and every later row was
  drawn under that button at the right edge (ELR-1 Changes, 2026-12-11).
- Each build of the list gets its own panel (`listBox`), and that panel is what gets removed. A scrolling
  `TooltipMakerAPI` sits inside a scroller, and the scroller is what `addUIElement` adds to the panel, so
  `removeComponent(list)` removes nothing. Up to 1.0.3 every search, Clear and new message drew the new list over
  the old one. The list's panel has its own plugin that hands the Show clicks on.
- Bulleted card lines are two labels (the bullet, then the text: `addPara` in bulleted list mode). `LogEntry`
  joins a line that is only a bullet to the next one, also when an older entry is loaded.
