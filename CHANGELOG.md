# Changelog

## [1.1.5] - 2026-12-17

### Fixed

- Charged travel items now declare all charge variants explicitly, so owned pieces such as
  `Ring of dueling(7)` are used instead of falling back to a missing full-charge variant.
- Bank item selection checks the bank first, then inventory and equipped items, and ignores
  zero-quantity placeholders when counting owned supplies.

## [1.1.4] - 2026-12-15

### Fixed

- Fixed ship and ferry fares from Shortest Path, such as Captain Barnaby's 30-coin Brimhaven
  ferry, are now included in the required coins.
- Advancing to a new stop after the bank closes now recalculates its inventory-only navigation
  hints, so bank-visit hops such as Soul Wars no longer replace the teleport Shortest Path
  actually uses.
- Crop outlines now require the patch's farming varbit, so decorative trees such as the yews in
  Falador Park are no longer selected instead of the farming patch tree.

## [1.1.3] - 2026-12-14

### Fixed

- Farming cape and royal seed pod transports now resolve their real untradeable item IDs.
- Shortest Path keeps the Inventory and Bank supply result separate from the inventory-only
  navigation result, so reopening the bank no longer drops bank-only transport items.
- Config changes that affect the supply plan are refreshed on the client thread, including paid
  protection toggles.
- Quetzal whistle tiers are ranked by capacity when choosing the bank tab icon.
- Charter ship legs now add their exact coin cost to the bank plan, including Cabin Fever's
  half-fare discount and the current route's full walking distance.
- The bank tab shows a **Recommended** section with stamina potion guidance when the route
  requires more run energy than the player currently has; extended stamina is preferred when
  the player owns it.
- Route ordering now applies a bounded 2-opt and block-relocation pass on the existing patch
  groups, preserving Farming Guild, seaweed, no-harvest and split-run restrictions without
  adding Shortest Path queries.

## [1.1.2] - 2026-12-04

### Fixed

- Growth timers now round planting times down to the last farming tick, matching RuneLite's
  Time Tracking plugin. Patches that are already done are no longer shown as growing for up to
  one growth tick.
- Quetzal whistle transport lines now use the actual whistle items instead of their tradeable
  blueprints. Enhanced, perfected and perfected (i) whistle capacities are now correct.
- Shortest Path teleport-item overrides now use its display names, so bank planning always
  queries **Inventory and Bank** regardless of the player's configured teleport-item mode.
- Rada's blessing transport lines now resolve all Kourend & Kebos diary tiers from the start of
  the run instead of leaving the blessing out of the bank plan.

## [1.1.1] - 2026-12-02

### Changed

- Rune pouch contents are re-read when the pouch changes. Normal, locked and divine pouch
  variants are supported.
- Tablet transports without a dedicated mapping, such as Salve Graveyard, are included in the
  bank plan.
- Bare charter destinations such as Brimhaven, Ardougne and Catherby no longer create tablet or
  spell supply lines. Only explicit tablet/teleport lines do.
- Fairy-ring routes now add a Dramen or Lunar staff when Lumbridge & Draynor Elite is not
  completed.
- The bank tab is planned only while the bank is open, and **START RUN** reports **Open your
  bank.** instead of entering the route-building state.
- Runs stop automatically when the player logs out, disconnects or hops worlds.
- Reduced per-frame rowboat scene scans and unnecessary per-tick patch and task refreshes.

### Fixed

- Rune pouch contents could be omitted from the bank tab until the run was restarted.
- Some tablet transport lines were shown in the route but missing from the bank tab.
- Lumbridge Home Teleport no longer requests spell runes.
- Fairy-ring transports could be shown in the route without the required staff in the bank plan.
- The bank tab could change between openings when the bank was closed during planning.

## [1.1.0] - 2026-11-29

### Added

- Account-aware patch access filtering for quests, diaries and Farming Guild tiers.
- Transport-item filtering for teleport lines, including Draynor Manor, Kharedst's memoirs,
  diary cloaks/rings and other inventory teleports.
- A **Shortest Path Plugin required!** warning when starting a run without Shortest Path.

### Changed

- Shortest Path is now required to start a run. It is checked only when **START RUN** is pressed.
- Teleport lines that require an item not in the bank, inventory or equipped gear are hidden.

## [1.0.0] - 2026-11-29

First public release.

### Added

- Farm run planning and tracking for allotment, herb, tree, fruit tree, calquat, hardwood and
  seaweed patches.
- Patch timers with optional import from RuneLite's Time Tracking plugin.
- Seed selection per patch type, including a **Best** option based on Farming level.
- Supply planner with grouped items, paid protection, compost selection and bank-tab layout.
- Split runs for plans that need more than 28 inventory slots, including a bank stop and a
  second-part bank tab that shows only the remaining supplies.
- Route planning with teleport selection and optional Shortest Path integration.
- Seaweed routing through the Fossil Island bank island and the underwater approach.
- Step-by-step patch guidance, world and inventory highlights, minimap guidance and bank-tab
  item actions.
- Paid-protection checkboxes for trees, fruit trees and hardwood, enabled by default.
- Harmony Island allotment support.

### Fixed

- Fruit trees now stay targeted until Check-health is complete, then switch to the farmer.
- Hardwood removal defaults to paying the gardener 200 coins; the axe is optional.
- The split-run warning stays left-aligned, uppercase and within the sidebar width.
- Crop and farmer targeting across tile object types and patch NPCs.
- Overlay action-item lookups and per-tick state reads are cached to reduce work on the client
  thread.

## [0.1.0] - 2026-11-25

### Added

- Initial project skeleton from the RuneLite example plugin.
- Plugin identity (`Braindead Farm Run`), package `com.romte.braindeadfarmrun` and config group
  `braindeadfarmrun`.
- Build setup, Plugin Hub metadata and CI workflow.
