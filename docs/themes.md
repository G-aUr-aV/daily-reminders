# Adding a theme

Start in [ThemeCatalog.kt](../app/src/main/java/dev/gaurav/dailyrhythm/ThemeCatalog.kt). A theme is an `Edition`. The choice of light, dark, pure black or system display is independent. You can reuse any existing scene.

## One catalog entry

1. In the `Edition` enum, replace the last entry’s final semicolon with a comma. Add a new entry below it and end that entry with a semicolon.
2. Choose a stable lowercase ID, display name, `Scenery`, and two sets of `Inks`. Keep the ID when renaming the label. It is the value stored in backups.

The example below reuses the town with the Lagoon colors. This is enough to add a fifth choice to the gallery.

```kotlin
HARBOR("harbor", "Harbor", Scenery.TOWN,
    Inks(0xF1FAFF, 0x122F4B, 0x005E8C, 0x5E429D, 0x006951, 0xAC3B5D, 0x994617, 0x99E6F7, 0xFAD895),
    Inks(0x071A2C, 0xE5FCFF, 0x60D5FB, 0xBAABFF, 0x60E5C9, 0xFFABC9, 0xFFD28F, 0x155493, 0x41D9D0));
```

| Argument, in order | Used for |
| --- | --- |
| `canvas`, `ink` | Page, text, dividers, muted text and raised surfaces |
| `primary` | Main actions, chart, selected destination and notification accent |
| `secondary` | Alternate actions, day type and reading |
| `success` | Completed reminders and progress |
| `rose`, `contrast` | Extra reminder glyphs |
| `sky`, `horizon` | Fallback while the image is decoding |

All inputs are opaque RGB. `Inks.scheme` derives the Material 3 roles. Pure black uses the night palette with a black canvas. Keep the common Material error roles for destructive actions. Use `MaterialTheme.colorScheme` in new components. Only illustration and glyph code needs the extra inks.

## Optional artwork

Place two 1280 × 720 WebP files in `app/src/main/res/drawable-nodpi`. Leave the left half calm for text and keep the subject just below the settings button. The bottom fifth fades into the canvas. Settings and reading use wider crops. For `SKY`, leave open space for the moving disc.

Add a `Scenery` with both resource IDs, one of `SKY`, `SNOW`, `GLINTS` or `PETALS`, and optional light positions. Each position is an x/y pair from zero to one on the original image, ordered by when it lights up. Record the source in [artwork.md](artwork.md). The renderer mirrors the landscape for right-to-left layouts.

## Where it flows

- `Edition.entries` drives the gallery, including odd numbers of choices. The preview uses today's actual counts.
- `LocalEdition` and `LocalNight` track changes while a screen stays open. `SceneArt` draws the picture, lighting and tint together. A cached thumbnail can appear while the selected full-size scene loads.
- `MainActivity` and `AlarmPresentation` supply the colors, type and shapes through `AgendaTheme`. This covers editor, sheets, time pickers, reading, history, settings and the app-owned alarm panel.
- `DailyRemindersWidget` resolves the same colors for Android RemoteViews. Follow system supplies both variants to launchers on API 31+. Older launchers use the current appearance on refresh. Android 8 widgets use the system sans serif family because launcher layouts on that version ignore variable font weights.
- Notifications request the theme accent. Android controls notification layout, permission prompts, launcher masking and system pickers. Startup uses the bundled default colors until preferences load.
- The stable key `theme.edition` is included in encrypted backups. Missing or unknown values resolve to Rooftops. Changing a theme leaves reminder data and display mode alone.

## Check an addition

```sh
./gradlew :app:testHardenedUnitTest \
  --tests '*ThemeCatalogTest' --tests '*DailyRemindersWidgetTest' \
  --tests '*HorizonNativeScreenTest' --tests '*ReviewMigrationBackupTest'
```

The widget tests render small and full sizes on Android 8 and 13. The palette checks visit every entry. The screen tests select every edition in Light, Dark and Pure black, check stored values and capture `app/build/reports/quiet-native/living-<id>-<mode>.png`. While the gallery stays open, a pixel comparison checks that each preview switches back to its night scene when you go from Light to Pure black.

Inspect the pictures for contrast against the actual artwork. With Appearance still open, switch between several themes, then change the display mode. The picture should update along with the selected card, without scrolling back to the top. Check Settings, a real home-screen widget and an alarm with the system set to both light and dark. Try Android's disabled animation setting and 200% text.
