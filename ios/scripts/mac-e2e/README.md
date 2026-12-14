# Mac end-to-end suite

Presses every main control of the Mac (Catalyst) app and fails when one doesn't respond, responds late, or is too small to click. It drives the app through the Accessibility API, so it runs while you use the Mac: it never moves the pointer, never clicks, and never brings the app forward.

```sh
ios/scripts/mac-e2e/run.sh --build        # build, then run the whole suite
ios/scripts/mac-e2e/run.sh "Directions"   # reuse the last build; only steps whose names contain "Directions"
ios/scripts/mac-e2e/run.sh --keep --      # launch the app and test server and leave them running, for the CLI below
```

The process running it needs **Accessibility** access, and **Screen Recording** access for frame timing (System Settings › Privacy & Security). Without Screen Recording the suite still runs, timing only when the expected state appears.

## What a run does

1. Builds the Debug Mac app into `/tmp/parchment-mac-e2e/DerivedData` (`--build`), unsigned.
2. Copies it as `Parchment E2E.app` under the bundle id `app.parchment.e2e`, without its extensions, URL schemes and document types, and signs the copy ad hoc with `E2E.entitlements`. An installed Parchment keeps its own container, defaults, Keychain, `parchment://` links and Share menu.
3. Starts the [native test server](../../../scripts/native-test-server) on port 8797 (`MAC_E2E_PORT`) and launches the copy in the background (`open -g`), signed in as its admin user, with `-ApplePersistenceIgnoreState YES` so every run starts from one fresh map window.
4. Runs the steps in `Suite.swift`, then quits the app and the server and deletes the copy (`--keep` leaves them running).

## What each step checks

- **It responds.** The control is pressed with `AXPress`, as VoiceOver, Voice Control and Full Keyboard Access press it, and its expected result must appear: a page, a sheet, a field's value, a switch's new state.
- **It responds quickly.** ScreenCaptureKit streams the map window's own pixels at 60 fps (covered or not; never the screen), and the first changed frame after the press is the feedback time. Budgets: 150 ms for a control that changes in place, 400 ms for a page or sheet appearing, 700 ms for a base map change, which reloads the style. Override with `MAC_E2E_FEEDBACK_MS` and `MAC_E2E_PAGE_MS`. Delivering a press through the Accessibility API and capturing its frame costs 50–90 ms on its own, and a busy Mac adds more, so the suite prints the load average first.
- **It can be clicked.** `targets` steps fail on any button, menu or switch under 20 × 12 pt in the open window. Catalyst draws a stock-styled glyph button or menu as a native control sized to its symbol, which is how a row's ⋯ became 25 × 5 pt.
- **It stays put.** A step fails when it opens a window it shouldn't, and the suite hides the app and stops if it ever comes to the front.

Menus are never opened: even a background app's menu draws on screen over whatever is in front. Their buttons are still pressed for presence and checked for size, and menu bar commands run through their menu items, which runs them without opening the menu.

## Why not XCUITest

An XCUITest Mac Catalyst target launches the app in front and clicks with the real pointer, so it takes over the Mac for the length of the run. The Accessibility API presses controls in a background window without either.

## Finding the cause of a slow control

- `mac-e2e <pid> frames <query>` presses and prints every frame's change for a second.
- `mac-e2e <pid> ping <query>` presses, then times how soon the main thread answers a trivial query: a long gap is the main thread blocked.
- Attach Instruments while pressing in a loop: `xcrun xctrace record --template 'Time Profiler' --attach <pid> --time-limit 20s`. The copy carries `get-task-allow` for this.
- `mac-e2e <pid> probe <query>` asks the app (a Debug build launched with `-hit-probe YES`, which `run.sh` passes) what UIKit's hit test reaches at the control's centre, to find a view that swallows clicks.

`mac-e2e` with no arguments lists every command and the query syntax.
