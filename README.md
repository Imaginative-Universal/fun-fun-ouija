# Fun Fun Ouija!

A mixed-reality horror game for PICO, built with the PICO Spatial SDK (Kotlin) for the PICO Space Program Developer
Competition, native Spatial SDK track.

Koko, a cheerful paper fox girl, teaches you to use a spirit board on your own table. There are seven lessons to stamp
on your card, and it is only a game. Then the lessons change, and so does she, and things begin to stand at the edge of
your sight in your own room.

**Content note.** It is a horror game, though it does not begin as one: disturbing pictures, sudden scares, themes of
possession and the occult. It is for adults. The title has a gentle setting with fewer and softer scares, nothing
strobes, and Quit works at any moment.

## Five playthroughs

The game is made to be played again. Koko keeps a book of everybody who has played, and each new card is a different
game with its own rites, place and visitor. (Spoilers.)

| Card | Lessons 1-3 | Lessons 4-5 | Lessons 6-8 |
|---|---|---|---|
| 1 | The board | Tarot and table magic | The basement |
| 2 | The board answers too soon | A seance | The attic |
| 3 | Somebody else is pulling | A mirror, six times | Behind the glass |
| 4 | The board counts down | A birth chart | A paper door onto a plain |
| 5 | Koko is afraid | Battle spells | Every door at once, and the real ending |

## Install

1. Enable developer mode on the PICO headset and connect it with adb (USB or `adb connect <headset-ip>:5555`).
2. Download the APK, or build it (below). The APK link is on the contest entry page.
3. `adb install -r <the APK>`
4. Launch **Fun Fun Ouija!** from the app library.

The released APK is signed with the release key. A debug build, or one built without that key, must be uninstalled
first; its saved progress goes with it.

## For the judges

**With a headset.** Install as above, sit at a table, allow the permissions, choose **New game** and follow Koko. The first
lesson takes a few minutes; the game turns in lesson 4. Quit and Menu are on the tab at the left of the table.

**On the emulator.** It has no hands, so the game can play itself with pretend ones:

```
adb install -r -g <the APK>
adb shell mkdir -p /sdcard/Android/data/com.jamesashley.ouija/files
adb shell touch /sdcard/Android/data/com.jamesashley.ouija/files/autoplay
```

Then launch the game. Turn the view down to see the table. To go straight to a part, add two more files in the same way
and launch again: `run2` to `run5` for the playthrough (none for the first) and `lesson1` to `lesson9` for the lesson. Good
ones are `lesson4` (tarot), `run2` with `lesson4` (the seance), `run4` with `lesson6` (the paper door) and `run5` with
`lesson7` (the first fight). Delete the files to play by hand.

How the coding agent worked is in [docs/HOW-BUILT.md](docs/HOW-BUILT.md).

## How to play

- **Sit at a table or desk** with a clear space about the size of a big book, press **Play**, and look down at the
  table. The headset finds it and the board is laid on it. With no table in reach the game brings its own.
- **Permissions.** At first launch the system asks for spatial data (the table and walls), hand tracking and eye tracking.
- **Rest your fingers on the planchette** to let it move, and slide it to answer. Later lessons use your bare hands:
  touching cards and wicks, tracing signs, laying a palm on the glass, the book or the seal.
- **Beside the board** are Menu, Table height (if the board is not quite on the table) and Quit.
- Things at the edge of sight are meant to be gone when you look. Sound comes from places in the room, so play with
  the volume up, or down.
- Nothing you do or say is sent anywhere. What Koko remembers is kept on the headset, and "Erase all saves" in the menu wipes it.

## Build

Requirements: JDK 17 or newer (Android Studio's own will do) with `JAVA_HOME` set to it, and Android SDK 35, its path
in `local.properties` as `sdk.dir`. The Spatial SDK (6.2.8) comes from Maven.

```
./gradlew :core:test :app:assembleRelease
```

The APK is `app/build/outputs/apk/release/app-release.apk`. Without our signing key it is signed with your own debug
key, so it installs all the same. `:core` is plain Kotlin (the script, the board, the rules of what may be seen and
when); its tests check every lesson of all five playthroughs.

The PICO emulator (PICO OS 6 Spatial) runs the game, but it has no hands, no eye tracking and no table in reach.

## How it was made

Built with Claude Code (Anthropic; Claude Fable 5.2 for the first plan, Claude Opus 5.5 and 5.6 for the build) as the coding agent, to the owner's direction and after rounds
of play by the owner and testers. AI tools used:

- **Claude Code**: the code, drafts of the script, the shader graphs, the Blender scripts, testing on the emulator.
- **ElevenLabs**: the voices, Koko's and the fox's (`tools/vo`).
- **ComfyUI** with open models (Qwen-Image and Wan 2.2 among them), on our own computer: pictures, filmed figures, the
  lessons' music and sound effects (`tools/art`).
- **Google Lyria**: the music of the two fights in the fifth playthrough, and Buer's song in the fourth.
- **Blender 5.1**: models made by script, with their light baked in (`tools/models`). The arms at the seance start from
  MPFB, whose bodies and skins are CC0.

What the story borrows from folklore, old books and films, and what is invented, is in [docs/LORE.md](docs/LORE.md).

## License

Proprietary: copyright 2026 Imaginative Universal, Inc. All rights reserved. The contest judges may build, install and
evaluate it; anyone given the released APK may install and play it for personal use. See [LICENSE](LICENSE).
