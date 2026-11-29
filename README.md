# Braindead Farm Run

A RuneLite plugin for planning and tracking **allotment, herb, tree, fruit tree, calquat, hardwood and seaweed** runs.

> Status: v1.1.0. Core routing, supplies, timers, bank tab and patch guidance are implemented.
> See [PLAN.md](PLAN.md) for the roadmap.

## What it does

- Track patch states and growth timers for allotments, herbs, trees, fruit trees, calquats,
  hardwood trees and seaweed.
- Plan what to plant, what to bring and which patches to visit.
- Remember the patch types selected for the last run.
- Choose a specific seed or sapling per patch type; **Best** uses the highest-level crop your
  Farming level allows.
- Order the route and pick the best available teleport for each leg.
- Group supplies into equipment, tools, seeds, runes, travel and payments.
- Show the next step and highlight the relevant patch and inventory items.
- Provide a Farm run tab in the bank with stable placeholders and noted/unnoted labels.
- Split supply-heavy runs into two parts, with a bank stop showing only the supplies still
  needed for the second part.
- Send each stop to Shortest Path for a walking line.
- Route seaweed runs to the Fossil Island bank island, then guide the dive and swim to the
  patches because Shortest Path cannot enter the underwater area.

## Scope

v1 focuses on the essentials:

- Allotment, herb, tree, fruit tree, calquat, hardwood tree and seaweed patches.
- Timers, supplies, route and bank tab.
- Optional Shortest Path integration.

Not included in v1: history, profit, yield, XP tracking, farming contracts, social links or
banners.

## Build and run

Requirements: Java 11 and the Gradle wrapper.

```bash
# Build and run tests
./gradlew build --no-daemon

# Launch the development client
./gradlew run --no-daemon
```

On Windows:

```powershell
.\gradlew.bat build --no-daemon
.\gradlew.bat run --no-daemon
```

## Configuration

The plugin uses the `braindeadfarmrun` config group. The sidebar controls the run types, the
seed or sapling for each type, and paid protection. RuneLite's plugin settings control Time
Tracking imports and the bottomless compost bucket. Shortest Path is required to start a run;
the plugin checks it when you press **START RUN** and shows a warning if it is missing or
disabled.

Runs that need more than 28 inventory slots are split into two parts. The first bank tab holds
only the supplies for part one; after the bank stop, the tab shows only the remaining supplies
for part two.

## Development

- [PLAN.md](PLAN.md) — architecture, phases and acceptance criteria.
- [AGENTS.md](AGENTS.md) — engineering and Plugin Hub guidelines.

## Data sources

Crop growth stages, patch data and teleport requirements are validated against the OSRS Wiki
and RuneLite's Time Tracking plugin. Item, object, varbit and interface IDs use RuneLite's
`gameval` constants where available.

## License

BSD 2-Clause. See [LICENSE](LICENSE).
