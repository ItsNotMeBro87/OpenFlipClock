# OpenFlipClock v0.2.0 Beta

Lightweight flip clock for Android 5.0+ (API 21). Pure Java, no libraries, one custom View.

## Build the APK with GitHub (no Android Studio)
1. Create a new empty repository on github.com.
2. Upload **everything in this folder** (including the hidden `.github` folder) to the `main` branch.
   Easiest: install Git, then `git init && git add -A && git commit -m init && git branch -M main && git remote add origin <url> && git push -u origin main`.
3. Open the repo's **Actions** tab, wait for "Build APK" to finish (~3-5 min).
4. Open the finished run, download the **OpenFlipClock-v0.1.0-beta** artifact (a zip containing the APK), unzip, and install it.
   (You may need to allow "Install unknown apps".)
5. If the build fails, open the failed step, copy the log and send it to Claude.

## Using it
Tap the clock to reveal the menu button (top-left), tap it to open Settings.

## Signing
`app/openflipclock.jks` is a public keystore so updates install over older builds. For a Play Store release, make your own private one.

## v0.2.0 Beta changes
Pomodoro + Flowmodoro modes, left-edge swipe drawer, square flip tiles with a real split gap, colour wheels
(background / flipboard / number), tap-to-open settings (no accidental scroll changes), reset to default,
Wallhaven search fix. Appearance is now: Dark, Light, Custom color, Wallhaven, Local image.
Planned for v0.2.1: alarms (up to 10, no vibration by default, custom sounds) and more wallpaper sources.

## v0.2.1 Beta changes
Alarms (up to 10, snooze, no vibration by default, system/local sounds, bell on the clock), phase-end notifications
for Pomodoro/Flowmodoro while the app is closed, long break after 4 rounds + today's focus total, size sliders,
display corner radius, brightness + night dimming schedule, optional screensaver, settings that show only options
for the chosen appearance, Credit screen, scrollable color picker, larger timer layout.
Planned for v0.2.2: Pexels and Bing daily wallpaper sources.

## v0.2.2 Beta changes
Pexels (own free API key) and Bing daily image sources, scrollable drawer and dialogs (landscape),
color picker laid out side by side in landscape, timer buttons position option (bottom/left/right in landscape),
size sliders up to 130%.

## v0.3.0 Beta changes
One-screen app: three swipeable pages (Stopwatch/Timer | FlipClock | Pomodoro/Flowmodoro), tap for an icon bar,
pinch to resize, hold + drag for brightness, swipe up for in-app settings sheets (no more separate settings page),
rounded modern style, page transitions, stopwatch and timer, wallpaper library storage (recent 20 + stars).

## v0.3.1 Beta changes
Appearance sheet with Dark / Light / Custom swatches, Favorites (starred, kept) and Recent (last 20) wallpapers;
color picker and the Wallhaven / Pexels / Bing browsers now open inside the app (sheet pages with a back button);
timer pages: tiles truly centered, side toggle exactly mid-screen, icon buttons instead of text.

## v0.3.1 Beta 2 (patch)
Equal-size icon buttons, timer pages swipe back to the clock from any area (only vertical slide sets the time),
swipe down closes the settings sheets, Laps list for the stopwatch, new icons (gear for global settings,
sliders for page settings), global settings icon only on the clock page.

## v0.3.2 Beta changes
Alarms live inside the app: Alarm icon on the clock -> in-app alarm list (sheet); adding/editing turns the flip tiles into
the editor (slide up/down on the tiles to set the time, weekday chips, label, sound, delete). Ringing screen restyled
with flip tiles in your colors. About moved into Global Settings. Old separate Alarm and Credit screens removed.

## v0.3.3 Beta changes
Calendar page (swipe down on the clock; ICS feeds such as public holidays; settings via the icon bar), end-of-page glow,
page transition styles (slide, fade, zoom, flip, swivel, rotate, cube), clock fonts / weight / size, and a more reliable
swipe-down-to-close for the settings sheets.

## v0.3.4 Beta changes
Calendar (landscape): grid on the left or right with a big date tile + events; alphabetical country list; two-page transitions
(real cube / door / flip with the old page shown while the new one arrives); toggle switches instead of check boxes;
quick appearance as one block of thumbnails (starred, Dark, Light, Custom, recent); unstarred wallpapers become the most recent;
alarm editor re-arranged in landscape (days on the left, buttons on the right); small clock removed from timer pages;
Global Settings order: Appearance, Style, Display, General; battery setting moved to Global.

## v0.3.5 Beta changes
Fixed: every settings sheet closed the app on Android 5.x (the new toggle switches used an Android 6+ call); a settings page
that fails to build now shows the error instead of closing the app. Calendar: round month buttons are back; the event list
scrolls (drag or fling, with a scroll indicator); in landscape the selected date is a large number with a smaller day name,
aligned left, with no box, and it only appears when a date is selected; new "Day name" option (Friday / Fri).
End-of-page glow now also shows on the Timer page. Quick appearance thumbnails are wide in landscape and tall in portrait,
and the sheet re-lays itself out when the screen rotates.
