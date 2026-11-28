# Agent Guidelines — Braindead Farm Run

RuneLite plugin. Java 11, source in `src/main/java/com/romte/braindeadfarmrun`, tests in
`src/test/java/com/romte/braindeadfarmrun`.

## Scope (v1)

- Allotment, herb, tree, fruit tree, calquat, hardwood and seaweed patches only.
- Anglers' Retreat hardwood is deliberately excluded because it is too inaccessible for a
  regular farm run.
- Essentials only: patch tracking, timers, supplies, route, bank tab, overlays and optional
  Shortest Path.
- No history, profit, yield, XP tracking, farming contracts, social links or banners.
- English in the UI, README, CHANGELOG and code comments.
- No migration or runtime dependency on other farm run plugins.

## Build, test and run

- Build and test: `.\gradlew.bat build --no-daemon`
- Launch the development client: `.\gradlew.bat run --no-daemon`
- Never claim an in-game feature is verified from a build alone. Tell the user exactly what to
  test and wait for their confirmation.

## Logging

- Use `log.debug()` for diagnostics.
- Never log per-frame or per-event messages at INFO. INFO is reserved for one-time
  startup/shutdown or genuinely infrequent events.

## Threading

- Never use `Thread.sleep()`.
- Never block `startUp()` or `shutDown()`; cancel scheduled work and use `shutdownNow()`. Do not
  call `awaitTermination()` in shutdown.
- Explicitly cancel scheduled tasks such as `ScheduledFuture` in addition to shutting down the
  executor.
- No blocking network or disk I/O on the client thread. Use the injected OkHttp client and its
  thread pool; call back into the game through `clientThread.invoke()`.
- Use `CompletableFuture.allOf()` for batching async work, not `CountDownLatch`.
- Widgets and other client state may only be touched on the client thread. If a config or
  panel action can run on AWT, defer the work with `clientThread.invokeLater`.
- If `Process.waitFor()` is ever unavoidable, pass a reasonable timeout.

## Performance

- Do not scan the whole scene every tick or frame. Track objects/NPCs from spawn/despawn events.
- Keep per-frame overlay work small and allocation-free where practical.
- Keep planning work off the client thread and debounce recomputes.

## API

- Use `net.runelite.api.gameval` constants (`InterfaceID`, `ItemID`, `VarbitID`, `SpriteID`,
  `ObjectID`, ...) instead of magic numbers when a constant exists.
- Look widgets up by their component ID from gamevals, not by manually combining group/child IDs.
- Use `LinkBrowser.browse` for URLs. `Desktop.open`, `Desktop.browse` and `LinkBrowser.open` are
  forbidden.
- Reflection, JNI/JNA, native memory, dynamic classloading/code generation and external
  processes are forbidden.
- Do not add new menu entries that cause actions to be sent to the server, and do not remove
  menu entries conditionally based on NPC type, friend status or similar conditions.
- `Client.menuAction` is forbidden. The only currently acceptable exception is the collection-log
  search call documented by RuneLite. `Client.runScript` is a sensitive API: scripts that send
  server actions are not allowed.

## HTTP and JSON

- Use the injected `OkHttpClient` for all HTTP requests. Do not create your own instance.
- Use the injected `Gson`. Never create one from scratch; use `.newBuilder()` when a derived
  instance is needed.
- Never use `HttpURLConnection`, `java.net.http.HttpClient`, Apache HttpClient or any other
  network client.
- Never execute OkHttp calls on the client thread. Prefer `enqueue()` so the request runs on the
  OkHttp thread pool.
- Do not add transitive RuneLite dependencies such as Gson, Guice or OkHttp to `build.gradle`.

## File I/O

- All file I/O must go through `net.runelite.client.util.Filepath`.
- Using `Filepath` requires `PluginDescriptor.internalName` to be set to the plugin's internal
  name.
- Use `Filepath.Chooser` instead of `JFileChooser`.
- Do not use `java.io` file APIs. Bundled classpath resources are not user data files, but they
  must still be read without `java.io.File`, `Files`, readers or writers.
- To migrate a legacy `.runelite` data folder automatically, set `PluginDescriptor.legacyDataDirectory`
  to the old folder name.

## Config

- Keep the config group specific (`braindeadfarmrun`) and never rename a group/key without a
  migration.
- Do not add dead or duplicated keys.
- A third-party-server feature must be opt-in and disabled by default. Its `warning` must be:
  `"This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers"`.

## Bank tab

- Use the `Bankmain.UNIVERSE` / `Bankmain.ITEMS` widget approach, not Bank Tags.
- Place the button at `x = 380`, `y = 5` (left of Quest Helper's button at `408`).
- Defer `setEnabled` to the client thread.
- Recreate the button on `WidgetLoaded(BANKMAIN)` and retry on `BANKMAIN_FINISHBUILDING`.
- Check that the button is a real child of the current bank widget; do not trust
  `getParent()` alone.
- Preserve placeholders, `noted` labels and withdraw actions.

## Packaging and assets

- Keep Java 11 compatibility and the example-plugin structure.
- Rename everything from the template. Do not leave `com.example`, `ExamplePlugin`,
  `ExampleConfig` or `example` as the config group.
- Do not include a `META-INF/services/net.runelite.client.plugins.Plugin` file.
- Do not commit build artifacts (`.class`, `out/`, `.tmp`, etc.).
- Keep icon PNGs small and make sure files with a `.png` extension really are PNGs.
- Keep a permissive licence (BSD-2 in this repo).
- Do not use `net.runelite` as the plugin package.

## Cleanup

- Remove unused fields, methods, config keys and imports.
- Remove comments that only restate the code or describe an outdated behaviour.
- Unregister overlays, listeners and subscriptions in `shutDown()`.
- Do not mix wholesale reformatting with feature changes.

## Testing

You cannot verify plugin behaviour yourself. Do not use screen capture or computer-use tools to
interact with RuneScape; automating game input violates Jagex's third-party client guidelines.

After a change:

1. Offer to launch the development client with `.\gradlew.bat run --no-daemon`.
2. Point the user to the "Using Jagex Accounts" instructions in the RuneLite wiki so they can log
   in to the development client.
3. Tell the user exactly what to test, including the golden path and relevant edge cases.
4. Wait for the user to confirm it works in-game before calling the task complete.

## Plugin Hub restrictions

The plugin must follow Jagex's third-party client guidelines and RuneLite's rejected/rolled-back
features rules.

- All code must be Java 11. Alternative JVM languages are not allowed.
- No Java reflection, JNI/JNA, native memory access, dynamic code loading/generation, Java
  (de)serialization or external processes.
- No input injection, autotyping or modifying outgoing chat messages.
- No combat or boss automation, attack prediction, projectile/landing indicators or prayer
  recommendations. New high-end PvM boss plugins are not accepted.
- No PvP scouting, level-based indicators, freeze timers, opponent identification or
  target-simplification.
- No unhiding hidden interface components, no moving/resizing click zones for combat, inventory,
  equipment, spellbook or prayer, no click-through inventory background, and no detached-camera
  world interaction.
- No crowdsourcing or exposing player data, and no credential storage.
- No adult or overtly sexual content and no plugins whose functionality is entirely driven by
  player-provided IDs.
- No plugin may manipulate core RuneLite UI, other plugins' configs or in-game content/assets.
- `Runtime`/`java.lang.management`, `KeyboardFocusManager`, `Robot` and non-OkHttp network
  clients are forbidden.

## Plan

Follow the phases and acceptance criteria in `PLAN.md`. Do not start a phase until the previous
one is green and manually verified where needed.
