# Sounds in Daily Reminders

<p>
  <img src="screenshots/sound-playing.png" width="34%" alt="A preview of Banyan playing while Skylight remains selected in dark mode" />
  <img src="screenshots/sound-water.png" width="34%" alt="Dewdrop selected for a hydration reminder in light mode" />
</p>

**Settings → Alerts & sounds** sets the defaults for new reminders. Choose **Alarm music** or **Notification sound**. New alarms start with Skylight. Notifications use the phone default until you choose a different tone.

For a single timed reminder, open **Sound & vibration** for a ringing alarm or **Notification sound** for an ordinary notification. Tap ▶ to preview a recording once. Tap the title to select it, then **Done** and save the reminder. A suggestion can move a track to the top. You always choose which sound to use.

**My audio** in the alarm picker opens your phone’s alarm tones, the audio file picker and any songs you’ve imported. Long recordings preview for up to 30 seconds. When a real alarm rings, it repeats and gradually increases in volume over 15 seconds. Check the phone’s alarm and notification volumes separately.

## Pick a sound

| Moment | Alarm | What you’ll hear | Short notification |
| --- | --- | --- | --- |
| Everyday | Skylight | Warm piano with a high answering phrase | Bloom |
| Wake up | Daybreak | Rising harp over soft piano | Bloom |
| Step outside | Orchard | Birds answering over a nylon guitar | Wren |
| Breakfast | Café | A syncopated guitar rhythm | Bento |
| Go for a walk | First steps | Marimba and a light backbeat | Orbit |
| Chores | Buttercup | Plucked strings with a little swing | Bento |
| Leave home | Coast road | Picked steel strings and muted strums | Rendezvous |
| Work out | Lift off | A dance beat and a short synth hook | Orbit |
| Deadline | Signal | Repeated, sharply defined synth notes | Knock |
| Appointment | Last call | Twin bells answered by piano | Rendezvous |
| Read or study | Wind chimes | Bells, harp and quiet spaces | Bookmark |
| Meditate | Banyan | Flute and handpan | Pebble |
| Pause and breathe | Tide pool | Guitar, a surf swell and water drops | Dewdrop |
| Finish work | Golden hour | Electric piano and a relaxed beat | Hush |
| Winter | Snow globe | A waltz with sleigh bells | Bloom |
| Bedtime | Moonlight | Soft piano with a long tail | Hush |

The table gives listening ideas. For example, a hydration reminder suggests Dewdrop and a reminder to water the plants suggests Wren. The picker uses local title hints, including English keywords. It never changes a saved selection based on the title.

## Change an existing notification

Android remembers a reminder’s channel after it is created. To switch an existing channel to one of the new tones, open **Notification sound**, tap the tone, then **Save to phone**. On Android 8 or 9, choose the Notifications folder when the file picker opens. Tap **Android settings → Sound** and choose the file named **Daily Reminders -** followed by the tone title. Some phones offer an **Add sound** option in their picker.

The file is an ordinary shared WAV. Keep it on the phone while Android uses it. For a phone tone or silence, open **Android settings** directly. Android controls the sound, volume and importance of [registered notification channels](https://developer.android.com/develop/ui/compose/notifications/channels). Changing a reminder’s title or the app’s defaults preserves those settings.

## Upgrading from 2.0.0

The recordings have changed. All twelve earlier alarm preferences still resolve using their existing keys. Imported audio stays in the library. On a new device, check the notification settings after restoring a backup.

| 2.0.0 | 2.1.0 |
| --- | --- |
| Soft pulse | Skylight |
| Chime | Wind chimes |
| Morning bells | Café |
| Digital alarm | Signal |
| Toast | Buttercup |
| Departure | Coast road |
| Platform bell | Last call |
| Clock out | Golden hour |
| Starting line | Lift off |
| Daybreak, First steps, Moonlight | New arrangements under the same names |

## Score and recording credits

The arrangements, percussion, synthesizers, bird calls, page rustle and water sounds were created for this app. The scores combine synthesized voices with individual instrument notes released under [CC0](https://creativecommons.org/publicdomain/zero/1.0/).

- The piano and nylon and steel guitar notes come from [Meta Open Sound, instrument recordings](https://github.com/facebookincubator/Meta-open-sound/tree/514c926efecdb3c7812bf00eedf8e5c8d61dd681/systems/instruments).
- Harp, marimba, pizzicato viola and flute notes come from [Versilian Studios Chamber Orchestra 2 Community Edition](https://versilian-studios.com/vsco-community/) at [this revision](https://github.com/sgossner/VSCO-2-CE/tree/440300901dfe9275fd84e0b7763af1f8443ae62e).

[recordings.tsv](../tools/music/recordings.tsv) records the exact source path, SHA-256, MIDI pitch and tuning correction of each note. The source repositories are pinned in [recordings.py](../tools/music/recordings.py). The app needs no network permission and Gradle uses the checked-in audio.

## Render and verify

Only sound authors need the studio environment. From the repository root, create a virtual environment and fetch the pinned notes once. The studio checks the digest of every note before decoding it.

```sh
python3 -m venv local-review/music-env
. local-review/music-env/bin/activate
python -m pip install -r tools/music/requirements.txt
python tools/music/recordings.py
```

Edit [alarms.py](../tools/music/alarms.py) or [notifications.py](../tools/music/notifications.py). A period in a phrase is a rest. A trailing plus accentuates the note, and a trailing minus softens it. The studio sets timing, stereo placement, reverb and loudness. A complete render takes no network access once the notes are cached.

```sh
python tools/generate_alarm_sounds.py --output local-review/rendered
python tools/music/check.py local-review/rendered
# Update the packaged files and their waveform data after reviewing the render.
python tools/generate_alarm_sounds.py
# Or render specific scores only.
python tools/generate_alarm_sounds.py daybreak dew
python tools/generate_fallback.py
python3 -m unittest discover -s tools -p 'test_*.py'
```

Each alarm is a 44.1 kHz stereo Vorbis phrase. The short notification files use mono 16-bit PCM WAV so the same files work in Android’s picker. The small safety cue has a separate, standard-library renderer. Each preview waveform uses 36 measurements of the encoded audio.

The optional studio check measures loudness, estimates true peaks with 4× oversampling, compares the first and last samples, and checks the onset and loudness of a 300–4300 Hz mono mix. Listen through a loop and check a real phone speaker as well. A band-limited mix cannot reproduce the speaker or the device’s volume settings.

[BuiltInAlarm.kt](../app/src/main/java/dev/gaurav/dailyrhythm/BuiltInAlarm.kt) defines the catalog. Keep keys stable for backups and schedules. Keep notification resource names stable because Android stores their named resource URIs in channels. The device journey suite exercises the Android decoders, preview, preferences and notification export on a disposable emulator.
