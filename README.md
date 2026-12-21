# Car Home — your own launcher for the TS18 head unit

Main screen:
- **YouTube panel** (left): the mobile YouTube site in a panel. ⤢ makes it full width, ⌂ goes to the YouTube home page, "App" opens the real YouTube app. Tapping full screen in a video fills the whole display; Back leaves full screen.
- **Navigator panel** (right): shows the Yandex Navigator widget. "Open" launches Navigator, "Widget" changes the widget, ⤢ makes the panel full width.
- **Gadgets**: clock and date, GPS speed, weather (open-meteo.com, no account needed; tap to refresh), music with song name and ⏮ ⏯ ⏭.
- **Dock**: 7 buttons. Tap an empty one to add an app. Long-press any button to change it. The last one opens all apps.

## 1. Build the APK (on your Windows laptop, once)

1. Install **Android Studio** from developer.android.com/studio (free).
2. Unzip `CarHome.zip`. In Android Studio choose **File → Open** and pick the `CarHome` folder.
3. Wait for "Gradle sync" to finish. The first time it downloads about 1–2 GB. If it asks to install an SDK platform or to "use Gradle wrapper", click OK/Install.
4. Menu **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
5. Click **locate** in the popup. The file is `app\build\outputs\apk\debug\app-debug.apk`.

## 2. Install on the head unit

1. Copy `app-debug.apk` to a USB stick and plug it into the head unit.
2. Open the file manager on the head unit and tap the APK. Allow installing from unknown sources if it asks.
3. Press **Home**. When Android asks which home app to use, pick **Car Home → Always**.
   If it doesn't ask: Settings → Apps → Default apps → Home app → Car Home.
   (On some TS18 units this is under Settings → Factory/Заводские → launcher selection.)
   To go back to the old theme, pick the old launcher there.

## 3. First start

1. **Location**: tap Allow. It's needed for speed and local weather.
2. **Map panel**: tap it, choose **Navigator — …** from the list, then tap **Create/Allow**.
   Open Yandex Navigator once before this, so its widget appears in the list.
3. **Song names**: tap the music card → turn on **Car Home music info** in notification access → press Home.
   Without this the ⏮ ⏯ ⏭ buttons still work, but no song name is shown.
4. **YouTube**: watching works without signing in. Google may block signing in inside the panel; use the "App" button for your account.

## Notes
- YouTube keeps playing sound when you open another app (useful for music); press pause before leaving if you don't want that.
- Speed shows 0 until the GPS has a fix.
- Weather starts with Tashkent and switches to your GPS position as soon as there is a fix.

## Change the look
- Colors: `app/src/main/res/values/styles.xml` (`accent`, `card`, `text`...).
- Background: `app/src/main/res/drawable/bg.xml`.
- Layout and panel sizes: `app/src/main/res/layout/activity_main.xml` (`layout_weight` of the YouTube vs Navigator panels: 1.15 vs 1).
After a change, build again (step 1.4) and install the new APK over the old one. Settings are kept.
