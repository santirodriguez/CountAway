# CountAway

<p align="center">
  <img src="docs/assets/branding/countaway.png" alt="CountAway" width="220" />
</p>

<p align="center">
  <strong>A lightweight Android counter for dates worth looking forward to — or remembering.</strong>
</p>

<p align="center">
  Pick a date. Add a time if you want. Put it on your home screen. Get on with your life.
</p>

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/santirodriguez/CountAway"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54" /></a>
  &nbsp;&nbsp;
  <a href="https://f-droid.org/packages/com.santiagorodriguez.countaway/"><img src="https://f-droid.org/badge/get-it-on.png" alt="Get it on F-Droid" height="54" /></a>
  &nbsp;&nbsp;
  <a href="https://play.google.com/store/apps/details?id=com.santiagorodriguez.countaway"><img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" height="54" /></a>
</p>

<p align="center">
  <a href="https://github.com/santirodriguez/CountAway/releases"><img src="https://img.shields.io/badge/GitHub-signed%20APK%20releases-181717?style=for-the-badge&logo=github&logoColor=white" alt="Signed APK releases on GitHub" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-4C9A73?style=for-the-badge" alt="Apache 2.0 license" /></a>
</p>

<p align="center">
  <sub>No accounts · no ads · no analytics · no cloud sync · no Internet permission</sub>
</p>

---

## The idea

I wanted a home-screen widget that simply showed how many days were left until something important.

Somehow, “count the days” often turns into an account, a subscription, a dashboard, and a minor career change.

CountAway skips all that. It counts the days and leaves you alone.

<table>
  <tr>
    <td width="33%" valign="top">
      <strong>Count what matters</strong><br /><br />
      Count down to future dates or count up from a starting date, with custom icons and optional times.
    </td>
    <td width="33%" valign="top">
      <strong>Keep it on Home</strong><br /><br />
      Follow one event or see several countdowns together with Upcoming.
    </td>
    <td width="33%" valign="top">
      <strong>Keep it yours</strong><br /><br />
      CountAway stays offline. Export JSON manually or opt in to backups in a folder you choose. No dashboard required.
    </td>
  </tr>
</table>

## Highlights

- **Count both ways:** count down to future dates or count up from a start date.
- **Start fresh when needed:** open the event menu on Home and choose **Reset to today** for a date-only count-up that started on a different day or **Reset to now** for a timed one. After confirming, use **Undo** to restore the previous start and history.
- **Optional event times:** show live hours, minutes, and seconds; event clock labels follow your device's 12/24-hour setting.
- **Single-event widgets:** Days (1×1), Days + hours, Only hours, and Full counter. The three timed formats start at 2×1 on compatible launchers.
- **Widgets:** tap the Widgets icon beside Filters on Home to add a single-event widget, set up Upcoming, or choose an existing widget to edit. Long-press an event to start with that event selected.
- **Flexible recurrence:** weekly, monthly, or yearly count-down events.
- **Widget appearance:** choose a background preset or a solid color, set the count, name, and icon colors independently, or hide the name and icon to keep the counter with its unit.
- **Background opacity:** adjust each widget from 0% to 100%, including Upcoming. Text and icons stay opaque. Check the contrast on your wallpaper.
- **Numbers only:** in Days, show a centered number without the sign, unit, name or icon. Turn it off to restore the previous name and icon settings.
- **Upcoming:** see several countdowns in one resizable widget. Start with compact Capsules or switch to Agenda or Essential. Filter by tag, show dates, or tap a row to open the event. Long titles can wrap to a second line when space allows.
- **List and calendar:** search by event name or tag in either view. Calendar search keeps your selected day. Switch to the list to see matches on other dates. Tap the month heading to jump to a different month or year.
- **Tags and notes:** group events with custom colors. Create an event while filtering by a named tag to start with that tag selected. You can remove it before saving. Tap Notes to expand or collapse private notes.
- **Archive:** open an event’s ⋮ menu and choose **Archive**. Reminders pause and the event disappears from Next countdown and Upcoming. Widgets linked directly to it keep working. Archiving a count-up doesn’t stop the clock.
- **Find an archived event:** open **Filters → Archived** and choose **Restore** from the event’s menu to bring it back. If a search across all active events finds only archived matches, tap **Search archived** to see them. Back returns to your original search.
- **Three appearance modes:** System, Light, and Dark for both the app and widgets.
- **Useful reminders:** optional local notifications for count-down events.
- **Smart widgets:** fixed widgets support both directions; **Next countdown** follows the nearest upcoming count-down event.
- **Share without the screenshot ritual:** Send a Ridge-style PNG card, or full text for exceptionally long titles.
- **Backup and restore:** import/export JSON manually, or opt in to verified automatic event backups. On Android 10+, copies default to Downloads/CountAway; you can choose another folder. JSON copies are unencrypted. Import replaces all events, notes, goals, reset history and tags, including archived events and unused tags.
- **Progress:** set a goal in days and turn on **Record future resets** when creating or editing a count-up. Open **Progress** from the event menu to review the last 12 recorded intervals.
- **Languages:** English, Español, Català, 简体中文, and 日本語.

The project website is also available in [English](https://countaway.cajapersonal.org/?lang=en), [Español](https://countaway.cajapersonal.org/es/), [Català](https://countaway.cajapersonal.org/ca/), [简体中文](https://countaway.cajapersonal.org/zh-hans/), and [日本語](https://countaway.cajapersonal.org/ja/). The [privacy policy](https://countaway.cajapersonal.org/privacy/) covers all five languages.

### How count-ups measure time

Without a time, the counter advances at midnight. With a time, a goal of one day means 24 elapsed hours. For example, from 11 PM to 8 AM the next morning, a timed count-up shows nine hours on a night without a clock change.

**Reset to now** uses the current minute in the event’s time zone. You can reset several times a day, starting one minute after the previous start. If the clock moves back, wait until the repeated hour ends to reset. Adding or removing a time keeps recorded intervals at their original precision.

Older backups still import. To restore a backup with timed progress or timed history, use CountAway 1.3.1 or later. This also applies after you remove the time if recorded intervals still contain times.

### Restore a backup

Open **About → Import** and choose the JSON file. Review the import summary before confirming. Import replaces your library, so export a copy first. Widget placement and app settings are outside the backup.

Automatic backups aim to keep seven distinct verified copies. If the storage provider prevents safe cleanup, older files may remain. Turning backups off or changing folders leaves previous files in place.

## Screenshots

<table>
<tr>
<td align="center" valign="bottom"><a href="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="CountAway Home in dark mode with countdown and count-up events" height="265" /></a></td>
<td align="center" valign="bottom"><a href="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="CountAway event editor with a timed event" height="265" /></a></td>
<td align="center" valign="bottom"><a href="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="Upcoming widget setup with a compact preview" height="265" /></a></td>
<td align="center" valign="bottom"><a href="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" alt="CountAway About screen with version information and local backups" height="265" /></a></td>
<td align="center" valign="bottom"><a href="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" alt="Monthly calendar in light mode with two events on the selected day" height="265" /></a></td>
<td align="center" valign="bottom"><a href="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" alt="Upcoming and four single-event widgets, including a number-only countdown, on an Android home screen" height="265" /></a></td>
</tr>
<tr>
<td align="center"><strong>Home</strong></td>
<td align="center"><strong>Timed editor</strong></td>
<td align="center"><strong>Upcoming</strong></td>
<td align="center"><strong>About</strong></td>
<td align="center"><strong>Calendar</strong></td>
<td align="center"><strong>Home widgets</strong></td>
</tr>
</table>

<p align="center"><sub>Genuine Android screenshots · Original, unmodified pixels</sub></p>

## Privacy, by design

CountAway has no Internet permission, accounts, ads, analytics, or cloud sync.

CountAway does not send your events online. Manual and automatic JSON backups include notes, tags and colors, archived events, goals and recorded intervals. Anyone with access to the files can read them. Your document provider may sync them independently.

## Help improve CountAway

Found a confusing translation, a bug, or an idea worth sharing? See [how to contribute](CONTRIBUTING.md). You don't need Android experience to help with translations and feedback.

## Build

CountAway runs on Android 8.0 (API 26) or later.

Requires **JDK 17** and **Android SDK 36**.

```bash
./gradlew test lint assembleDebug assembleDebugAndroidTest assembleRelease
```

Maintainer signing and release steps are in [`docs/RELEASING.md`](docs/RELEASING.md), with Google Play preparation in [`docs/PLAY.md`](docs/PLAY.md) and F-Droid notes in [`docs/FDROID.md`](docs/FDROID.md).

---

## Support CountAway

<p align="center">
  A <a href="https://cajapersonal.org/"><strong>Caja Personal</strong></a> project.<br />
  Free, open source, and focused on the dates that matter.
</p>

<p align="center">
  <a href="https://cajapersonal.org/donate/"><img src="docs/assets/badges/donate.svg" alt="Support Caja Personal — Donate" height="46" /></a>
</p>

<p align="center"><sub><a href="https://countaway.cajapersonal.org/">Website</a> · <a href="https://countaway.cajapersonal.org/privacy/">Privacy</a> · <a href="LICENSE">Apache License 2.0</a></sub></p>
