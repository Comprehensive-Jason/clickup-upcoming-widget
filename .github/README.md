# ClickUp Upcoming

An Android home-screen widget for ClickUp that looks like Todoist's Upcoming widget. It lists your overdue tasks first, then today's, then each following day's. Tapping a task opens it in ClickUp, and the + button opens ClickUp's new-task screen.

<img src="../android/app/src/main/res/drawable-nodpi/widget_preview.png" width="360" alt="The widget with sample tasks: an Overdue section, then Today, Tomorrow, and later days">

ClickUp's own Today widget leaves out tasks that are long overdue and shows little more than a title. This one also shows each task's due date, status, subtask count, tags, and list.

## Install

Requires Android 8.0 or later.

**With [Obtainium](https://github.com/ImranR98/Obtainium)**, which also handles updates: [add this app](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://add/https://github.com/Comprehensive-Jason/clickup-upcoming-widget), or paste this repo's address into Obtainium's Add App screen.

**By hand:** download the APK from the [latest release](https://github.com/Comprehensive-Jason/clickup-upcoming-widget/releases/latest).

Then:

1. Open **ClickUp Upcoming** and paste your own ClickUp API token (in ClickUp: avatar, **Settings**, **Apps**, **API Token**).
2. Tap **Add widget to home screen**.
3. To change how it looks, tap **Upcoming** on the widget, then **Settings**. Background opacity, theme, text size, and what each task shows are all there.
4. Optional: so the widget also refreshes on its own schedule while Battery Saver is on, set the app's battery usage to **Unrestricted** (long-press the app icon, **App info**, **Battery**). On Samsung phones, also check that it isn't listed under **Settings**, **Battery**, **Background usage limits**.

The token is encrypted on your device and only sent to ClickUp. The app has no analytics.

## More

- [android/README.md](../android/README.md): how it works and how to build it.
- [Original README](../README.md): the project this is forked from.

Forked from Josh Wowk's [icue-widget-clickup](https://github.com/joshuawowk/icue-widget-clickup), [MIT license](../LICENSE). Not affiliated with ClickUp or Todoist; ClickUp's icons belong to ClickUp.
