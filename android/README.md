# ClickUp Upcoming

A fork of [joshuawowk/icue-widget-clickup](https://github.com/joshuawowk/icue-widget-clickup) (MIT), branch `upcoming`. Only `android/` and `.github/` differ. The original README follows below.

- **Upcoming layout** (the new default for "Show"): Overdue, then Today, then each following day. Undated and finished tasks stay out. Logic and headings: `data/Upcoming.kt`.
- **Tapping a task opens ClickUp**; the original details sheet is a widget setting.
- **The + button opens ClickUp's own new-task screen**; the original sheet appears only when ClickUp isn't installed. ClickUp doesn't document this, so it's copied from its stock widget's "+ Task" button and could break with a ClickUp update (`Nav.clickUpNewTaskIntent`).
- **Looks like Todoist's Upcoming widget:** a two-line row with ClickUp's status circle (dashed, half filled, or checked) in the priority color, then the subtask count (done/all), the date, a description icon, ClickUp's status badge, and tags, with the list at the right. The status, subtask, and list icons are ClickUp's own, from its web app; a list icon takes the list's ClickUp color, or gray if it has none. Colors are in `style/Palettes.kt` (`TodoistDark`, `TodoistLight`); sizes and spacing are in `Dims` and `Gaps` in `widget/WidgetContent.kt`. Subtasks are included.
- **Read-only by default:** tapping the ring to complete a task is a widget setting, off.
- **Resizes like Todoist's widget:** text and spacing stay the same at any size. On a narrow widget each row's second line keeps the date first, then the status, subtasks, and description icon, each whole or left out, and the list name takes what room is left. In the header, the logo and then Refresh step aside so the title fits; Refresh is still in the filter bar. Logic: `planLine` in `widget/WidgetContent.kt` and `fitParts` and `headerExtras` in `widget/WidgetMath.kt`.
- **Rows line up with Todoist's widget at any screen density:** every row is a 48 dp box around the circle, with room above it and twice that below, and each divider sits over its row's bottom edge, as in Todoist. Paddings are worked out in whole pixels the way Todoist's code rounds them, so a ClickUp and a Todoist widget side by side stay level all the way down, on a phone or a tablet. Row density maps to Todoist's widget sizes: Compact = Small (no room), Comfortable = Normal (2 dp), Spacious = Large (4 dp). Logic: `rowInsets`, `sectionInsets`, `overdueInsets`, and `headerInsets` in `widget/WidgetMath.kt`.
- Dates follow Todoist's format ("Nov 28"). When a refresh fails, the header says "offline" and when it last updated.

Build with `./gradlew testDebugUnitTest assembleRelease` (JDK 21). `release.jks` and `keystore.properties` sign releases; both are ignored by git. Without that same key, a new build can't update the installed app, only replace it after an uninstall.

Take upstream changes with `git fetch upstream && git merge upstream/main`.

---

# ClickUp Tasks — Android home-screen widget

The Android sibling of the iCUE widget in the repo root: a glanceable, **My Day**-style list of your
open ClickUp tasks on your home screen, with the same look and behaviour — circular check circles,
due chips (Overdue / Today / Tomorrow), priority stars, list names, a status/priority filter bar,
quick-complete with Undo, and a task detail view with subtasks and status changes.

Built with Jetpack Glance (Compose for widgets), WorkManager and Material 3. Talks directly to the
ClickUp API with your personal token — no companion service.

![ClickUp dark theme](docs/widget-clickup-dark.png)

**System (Material You)** — follows your wallpaper palette and light/dark mode live:

![Material You: dark, light and another wallpaper palette](docs/widget-material-you.png)

| Filter bar · quick-complete with Undo | Task details | Per-widget settings with live preview |
|---|---|---|
| ![](docs/filter-and-undo.png) | ![](docs/detail-sheet.png) | ![](docs/widget-settings.png) |

## Features

- **Two-line rows** — line 1: task name, due date on the right; line 2: list name, **requester** (your
  ClickUp "Requester" custom field, with its drop-down color) and tags on the left, priority on the right
  under the due date. Tags that don't fit beside the list name and requester move to a line underneath

  <img src="docs/widget-rows.png" width="420" alt="Task rows: due date and priority on the right; list name, requester and tags on the left">

- **Same function and form as the iCUE widget** — header with title, workspace and task count;
  due chips; **priority flags** and **tag chips** (in ClickUp's tag colors); priority stars; list names;
  "+N more"; offline fallback to the last good data
- Loads **every page** of tasks (ClickUp pages at 100), so large task lists are complete
- **Interactive**
  - Header buttons: **⟳ Refresh** and **+ New task** (name, list, due date, priority, description, assign to me)
  - Tap the **title** → Settings / Open ClickUp, and **Status** + **Priority** multi-select chips
    (same semantics as iCUE: all or none selected = show everything; an accent dot marks an active filter)
  - Tap a task's **circle** → quick-complete with an **Undo** bar before it's sent to ClickUp
  - Tap a **task** → details sheet: **description**, populated **fields** (assignees, dates, estimate, points
    and your custom fields — drop-downs, dates, text, numbers, progress…), **tags**, **priority** (tap to
    change), **subtasks** (X of Y done, quick-complete with Undo), **status pills**; Open in ClickUp
- **My Tasks** (everything assigned to you) or a **single list** (picked from your workspace, or by List ID)
- **Per-widget settings** — every widget instance has its own source, filters and style
- **Resizable** from 2×2 upward; the layout adapts (narrow widgets fit each row's details by importance and drop the count,
  logo, and Refresh; short ones the subtitle; the title always keeps its room)
- **Style**
  - **System (Material You)** — follows your wallpaper colors and light/dark mode (Android 12+; this is
    not Pixel-only — any Android 12+ phone with dynamic color works, though OEM palettes vary)
  - **ClickUp dark / light / follow dark mode** — the iCUE look
  - **Custom** text / accent / background colors
  - Background opacity, text size (80–140 %), row density (Compact, Comfortable, or Spacious, as Todoist's Small, Normal, and Large), optional background
    image with blur (shown below the header),
    and toggles for subtitle, count, list names, requester, due chips, priority, tags and stars
- **Refresh** every 15 / 30 / 60 / 120 min (Android's background minimum is 15 min) and on demand
- **States** like the iCUE widget: loading, setup (no token), all clear, filtered-to-zero, error
  (a rejected token says so and opens the app), and `• offline` with the last good data on network errors
- Works on any launcher — tested on **Microsoft Launcher** (pin from the app, resize handles, its own
  widget *Settings* menu) — and on Pixel Launcher; Android 12+ launchers also offer *Widget settings*

## Install

Sideload the APK (Settings → enable *Install unknown apps* for your browser/files app), or build it:

```bash
cd android
./gradlew assembleRelease        # app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
```

Requires Android 8.0+ (API 26). Material You colors need Android 12+.

## Setup

1. Open **ClickUp Tasks** → paste your **API token** (ClickUp → avatar → **Settings** → **Apps** →
   **API Token**, starts with `pk_`) → **Connect**. Or flip on **sample tasks** to try it without an account.
2. Add the widget: long-press an empty spot on your home screen → **Widgets** → **ClickUp Tasks**
   (or use **Add widget to home screen** in the app, where the launcher supports it).
3. Pick what it shows and how it looks (live preview at the top). Re-open the settings any time:
   tap the widget's title → **Settings**, use your launcher's widget settings, or open the app.

### Filter defaults

- **Show** — all open tasks, due today + overdue, or due this week.
- **Priority (default)** — which Priority chips start selected (All / Urgent only / High and up / Normal and up).
- **Default statuses** — which Status chips start selected when the widget loads or after you save its
  settings. Comma-separated status names (e.g. `In-Progress, Review`); case, spaces and dashes are ignored,
  so `In-Progress` also matches `in progress`. Blank, or no match, shows every status. Default: `In-Progress`.

## Privacy

The app talks **only** to `https://api.clickup.com` (GET to read, PUT when you complete a task or
change its status or priority, POST when you create one). The token is encrypted with an Android Keystore key, kept in app-private storage,
and excluded from backups. No analytics.

## Development

- Toolchain: JDK 17/21, Android SDK 36, AGP 9, Kotlin 2.3 (`./gradlew assembleDebug testDebugUnitTest`)
- `tools/mock_clickup.py` — a local mock of the ClickUp endpoints for device testing (debug builds only):

  ```bash
  python3 tools/mock_clickup.py &            # token: pk_test_token
  adb reverse tcp:8765 tcp:8765
  adb shell run-as io.github.comprehensivejason.clickupwidget.debug sh -c \
      'echo http://127.0.0.1:8765/api/v2 > files/api_base_override.txt'
  ```
- Release signing reads `android/keystore.properties` (gitignored); without it the release build is debug-signed.
- The release build is minified with R8 — test it on a device too (`proguard-rules.pro` keeps the Glance
  `ActionCallback` constructors that Glance instantiates reflectively; without that rule every widget tap
  silently does nothing in release only).
