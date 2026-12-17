# Daily Reminders artwork

## Scenes

The eight illustrations were generated for this project with ChatGPT Image Generation on 17 December 2026. They are bundled as 1280 × 720 WebP resources under `app/src/main/res/drawable-nodpi`. The following are production briefs and SHA-256 prefixes for the source PNGs and shipped WebPs. The application itself performs no generation and requests no images from a server.

| Resource | Composition | Source PNG | Bundled WebP |
| --- | --- | --- | --- |
| `scene_roof_day` | Windblown red scarf, rooftop cat, blue sky and a sunlit hillside town | `8800a0e764c52b80` | `e86c1e9059093871` |
| `scene_roof_night` | Rooftop cat, violet evening sky, peach clouds and lit windows | `7566cb0cc4016149` | `3881a843d52ebc45` |
| `scene_winter_day` | A fox and a decorated fir in a snowy valley by daylight | `835fa95f0cec175f` | `97e66b7c1e44729f` |
| `scene_winter_night` | Warm Christmas lights, fox and a snowy village beneath the aurora | `b7c4336eeec2cd7a` | `52ce0cfd098efeba` |
| `scene_lagoon_day` | Turquoise surf, white sail and a lighthouse on the headland | `04e3057ac31d7c0f` | `863116e782b2161e` |
| `scene_lagoon_night` | Deep blue waves, a distant sail and the lighthouse beam | `f3e59e8df401a65b` | `1fdd7bf47e6b25a0` |
| `scene_blossom_day` | A crane and arched garden bridge framed by flowering branches | `ea4ed91a7c30a31c` | `0401fd9f0cbb9b2c` |
| `scene_blossom_night` | A crane over a lantern-lit bridge and reflected pink blossoms | `8240881fccd1b34f` | `648cff922ba20017` |

The display text, progress segments, moving sun or moon, light points and short particle effects are drawn in Compose. Their position and state respond to the reminder data.

## Type and symbols

- [Outfit](https://github.com/Outfitio/Outfit-Fonts) is bundled as a variable font from the Google Fonts distribution. See the [SIL Open Font License](../app/src/main/res/raw/outfit_license.txt).
- Interface icons adapted from [Lucide](https://github.com/lucide-icons/lucide) use paths from `lucide-static` 1.93.0 with project sizing, tint and strokes. The XML comments identify the original icons. The [ISC and MIT notices](../app/src/main/res/raw/lucide_license.txt) ship inside the APK.
- The adaptive cat clock and monochrome launcher mark were drawn for this app. Android supplies the final icon mask.

The bundled licenses are also under **Settings → About Daily Reminders**. Documentation screenshots use synthetic data in native Android UI tests.
