# Fun Fun Ouija!

A mixed-reality game for PICO (Spatial SDK, Kotlin). It starts as a cute lesson in how to play with a Ouija board and
ends as cosmic horror. The guide, Koko, is a paper cut-out fox girl who grows and darkens over nine lessons. Package
`com.jamesashley.ouija`.

## Rules that hold everywhere

- Quitting always works, at once. The words on the button may change; what it does may not. Nothing touches the
  system's own exit. Erase all saves (in the menu, asked first) really wipes everything she knows (`Save.reset`).
- A plain content note comes before the first lesson, outside the fiction. No true strobing in any mode: the
  light may go out and come back in single flashes, but only through core `Flashes` (never two within half a second, which a
  test checks), never in the gentle setting, and the content note says so. The gentle setting means fewer and softer sudden
  scares.
- Koko is a mascot-style child who turns into a monster. Never sexualised, at any stage.
- No notifications.
- **What is not seen is what frightens** (testers' discussion, December 2026). Things at the edge of sight are never got a
  look at, in any lesson: they are gone by `Periphery.GLANCE`, and from lesson 5 the next is nearer, on the other side, with
  its sound behind (`Closing`). Anything that is shown straight on must be horrifying, short, and shown once.
  No jump scare that is not earned: the face that rushed up out of the dark at the end of playthrough 1 was taken out (owner, 27 December 2026).
  A demon that has to stay in plain sight stands in shadow and mist (`Shroud`), never fully lit; what comes nearer moves in
  the dark between flashes (`Flicker`). It may lean; the player's view never does.
- The ghosts' tape breaks come at least 1.3 s apart (`Ghosts.LEAST`), and are fades in the gentle setting: that is how
  the no-strobing rule is kept.

## Five playthroughs, and Koko's book

- The title asks who is playing, from the names in Koko's book (core `Book`), or a new game. Each name has its own
  progress. Every playthrough has nine lessons and starts again as "only a game"; `Pact.run` says which it is.
- After an ending the player is told that the next game is another one: Koko (`*_next` in lesson 9), the card ("card 1 of
  5") and the title, which goes straight on to it (`Pact.nextWaits`). "You know this is just a game, right?" is said once
  in each of playthroughs 2 to 5, at its worst moment; keep it that rare.
- Playthroughs 1 to 4 end one way: the player promises the first letter of somebody else's name and forgets (`ended` =
  `Pact.PROMISED`). NO and GOODBYE are answered and asked again. `Pact.again` then keeps the name, the count and who came through.

  | | Lessons 4-5 | Lessons 6-8 | Who comes through | Code in `acts/` |
  |---|---|---|---|---|
  | 1 | tarot, table spells | the basement | Koko herself | (in `Game.kt`) |
  | 2 | a seance | the attic | Pazuzu | `Seance`, `Attic`, `Pazuzu` |
  | 3 | a mirror, six times | one tall mirror, mended: your room without you | Lilith | `Glass`, `Behind` |
  | 4 | a birth chart | a paper door onto a plain | Buer | `Chart`, `Beyond`, `Buer` |
  | 5 | battle spells | every door at once | the Inugami, then Koko | `Battle`, `Arms`, `Openings`, `Inugami` |

- **A slow turn is rewarded** (owner, December 2026; the whole game). A quick glance ends whatever is at the edge of sight at once; a head
  turned by stealth (core `Stealth`, `ctx.slow`) lets it stay a second longer (`Linger`). Every new thing at the edge of sight asks both.
- **What can be looked at straight is heard from where it is** (owner, December 2026: spatial sound is the game's secret sauce). Use
  `Around.presence`, or `follow` for what moves. Every figure at the edge of sight has a call of its own (core `Haunt.CALLS`, `tools/art/calls.py`),
  to make the player look; a new figure needs one. Silence is the exception and is chosen; the silent
  ones are the shadows (`Shade`). Add to this list or add a sound.
- Whoever came through is met again at the edge of sight in that name's later playthroughs (`Pact.followers`).
- The fifth is the real end (`Pact.FREE`): the spells she taught are used on her, the others flee, and the name is
  struck from the book. Core `Duel` keeps the score of a fight: it can be won and never lost.
- Scripts: `script/lesson_N.json` is playthrough 1, `script/rK/lesson_N.json` the others. Line ids are unique across all.
- An `Act` is asked about every beat before `Game` does it itself. A rite must have an `auto`, or the emulator stops there.
  A lesson can be taken up in the middle, so an act sets its scene in `began`, not only in `perform`.
- The promised letter is fiction: it is kept in the app's own save on the headset, and nothing is ever sent.

## Where things are

- `core/`: plain Kotlin, no Android: board layout, planchette, lesson script and runner, the edge-of-vision rules,
  sigils and tracing, the save model, the rigged deck. Tests in `CoreTest`.
- `app/src/main/assets/script/lesson_N.json`: the lessons. Beat kinds are documented in `core/.../Script.kt`.
- `app/`: the game. `kit/`: shared building blocks copied from bridge-pico (its hands, head, walls, audio, meshes).
- `app/.../`: `story/` plays the beats, `board/`, `guide/` (Koko; AtBack, what is behind the chair; and Herself, the fox who stands before the player in dark mist), `unseen/` (edge of vision: filmed figures, and Shade, after arcana-lab's Umbra),
  `breach/` (holes, windows, the black mirror, the ceiling), `tarot/`, `spell/` (table magics, ink veins, book, ritual),
  `room/` (Basement; Foxfire, the opening before the title; Survey, the scan after Play; Names, the name on the walls), `audio/` (Around: sounds with a place in the room),
  `ui/Panels.kt`. `spell/Seal.kt` is the wax seal that ends lessons 1 to 7; `spell/Ring.kt` the salt and chalk round the chair (`Chalk.kt`: Arcana Lab's painted circle); `spell/Grimoire.kt` the book, whose letters burn while the player looks at it; `spell/Siphon.kt` collects the bill in lesson 8. In playthrough 1 the paper then falls away from the player and she stands behind it (`guide/Herself.kt`): never lit, a shape with tails in dark mist, the room's light down, only her eyes to look at. Then the dark, her eyes still in it and coming nearer; then they are gone, and it is all taken backwards. The dark is a dome 1.9 m off, so Quit stays readable inside it. `guide/AtBack.kt` (core `Nape`) makes that dark, and in lesson 9 the voice behind the chair; `spell/Mandala.kt` is the great seal alight (lesson 7; its light is additive, so it is drawn only once the basement has closed in). `Game.kt` joins them: `perform` is every "do", `rite` every "rite".
- `tools/art/`: `board.py`, `cards.py`, `pages.py`, `last.py` (pictures from ComfyUI), `cutout.py` (figure off a green
  ground), `ghosts.py` -> `footage.py` -> `atlas.py` (the filmed figures: stills, loops, sheets of frames), `veins.py`,
  `fangs.py` (Koko's look as a monster, k5), `humble.py` (her last ones, h1 to h3: ears laid down, after the last fight; `"do": "koko_as"`), `battle.py` (the sounds of the fights, and of the salt), `sfx_fetch.py`, `faces.py` (Koko's eyes and mouths), `scorch.py` (her later stage, from the earlier one), `fetch.py` (sounds), `claps.py`, `stairs_sound.py` (the treads of the basement stairs), `small.py` (the small one of lesson 7, solid inside: `cutout.py` thins what is dark or greenish within a figure).
- `tools/art/lion.py`: Buer's growls, his roars (each step nearer) and his feet, from `media/sfx/buer_*.mp3`.
- `tools/art/feral.py`: Koko as she fights, f1 and f2 (last round), over what `faces.py` cut.
- `tools/art/fight.py`: the owner's own tracks made to go round: the two fights and Buer's song (`media/gen/fight_dog.mp3`, `fight_koko.mp3`, `song_buer.mp3`). An act gives its own music by `Act.tune`.
- `tools/art/stills.py` and `buer.py`: the single pictures of playthroughs 3 to 5, out of `ghosts.py`'s stills. `tools/models/attic.py`: the attic and Pazuzu. `props.py bones`: the bones of a hand, one object each, which `Button.mirror` lays along the joints.
- `tools/shaders/`: the Shader Graph materials (`make_shaders.py`, then `pack.ps1`); the route is in
  `D:/Source/Repos/PICO-SHADER-GRAPH.md`.
- `tools/models/`: `basement.py`, `props.py` (candles, window, book, salt) and `herself.py` (Blender, light baked in, shown unlit). `media/`: sources, not in git.
- The graphs Flow, FlowAdd, Puff, Mote, Spark, Wheel, Dissolve and Phosphor (`tools/shaders/magic.py`) and kit `Ribbons.kt`, `Embers.kt` and `BakeMesh.wheel` come from arcana-lab.
- `BoundingBox` is a centre and half a size, not two corners: with corners a mesh vanishes from some views.
- "Start this card over" (`Pact.over`) is offered once a player past lesson 1 has said who they are: that card from lesson 1, all else kept.
  "Erase all saves" in the menu is another thing: it wipes everybody, and names them first.
- Erasing calls `wiped()` before the save is emptied, so that the closing game does not write everybody back.
- A panel hides what passes behind the whole of it, its clear part too: give one that floats before smoke or spirits no height
  (`Panel(id, w, null)`), and it is only as big as what it shows.
- An entity with no parent draws nothing and says nothing: a `Ghosts.film` needs `stand()` or a hole's world. Trust a still, not the log.
- A mesh, material or texture is freed with the last entity that wore it. Call `toGlobal()` on anything used again later: without it the window lost its frame.
- `tools/vo/vo.py`: her voice. Lines in `common.json` can come in any lesson, so each is built in all her later voices
  (`<id>_s3` to `_s6`) and `Story.say` picks one. `record` speaks only new or changed lines (the month's quota is small), `build` writes the
  files. Run both after changing a "say" line.
  A line with `"who": "fox"` is the nine-tailed fox's (cast.json: a man's voice, not Koko's). "Ouija" in a line needs a `spoken`
  text with "Wee-jee", or she says it wrong.
- NO or GOODBYE to the offer in lesson 8 (playthroughs 1 to 4) is asked once more, in other words, then taken for a yes: no line is heard twice
  (`theOnlyWayOutIsThePromise`). A name refused after that (`"refuse": true` on the steer, core `Refusal`): she leans in, then the planchette pulls to a
  letter, then takes it. Lines with `"if": "never"` (`l8_lean`, `l8_nag_1` ...) are said only when the code calls for them. While the fox
  stands there it is the fox who hurries the player, not Koko.
- Before lesson 5 of playthrough 1 little happens: one or two figures a lesson (`Haunt.few`), longer waits between noises
  (`Haunt.EARLY`), and no noise twice before the others have been heard (`Haunt.Deck`). Nobody is in the room while things are fetched
  (`Unseen.still`). Hand every texture over off the main thread, or the game stands still; the log says `stood still for N ms`.
- In playthrough 1 the woman with the wet hair, and the two like her, are never in the room before lesson 7's stairs (core
  `Haunt.indoors`); the window and the mirror may show her.
- There is no "Sight" any more (three women standing before the player at the end of lesson 4): it did not work, and the owner had it taken out
  (27 December 2026). Those women (`Haunt.three`) are met only at the edge of sight, from lesson 5 on. One who sits on a real chair or sofa (kit `Walls.seats`) comes by herself at other times.
- `Haunt.ABOVE` (the witch, one unbidden arrival in five) hangs head down out of the ceiling above the line of sight (`Pose.ABOVE`), and
  is gone by a glance like the rest. The flag file `witch` makes every scripted arrival her.
- The boy at the window (run 4, lesson 2; `Breaches.floater`): `breach` with `who`, then `plead`, a YES/NO steer, `let_in` or
  `turn_away`. His words: `tools/vo/window.py`.
- The fox's lines also have two layers each in `assets/vo_deep/` (made by `vo.py build`), which `Around.surround` plays behind the
  player and round their head.
- The later nights (`docs/PLAN-LATER-NIGHTS.md`): `acts/Doll.kt` (the poppet and its pins, runs 2 and 4), `acts/Button.kt` (the box, runs 3
  and 4), `acts/Spiders.kt` (run 5, lesson 2) and `acts/Frights.kt` (one-time scares). While one of them is on, nothing else comes to the
  edge of sight (`Unseen.upstaged`, and `ALONE` in `Game.kt`). What the player does with the pins and the button is a fact (`pins`, `pressed`).
- Koko has one true form: `guide/Herself.kt`, the nine-tailed fox. The back of her paper (`koko/back.png`) is made from that model by
  `tools/models/paperback.py`, and in run 5 she stands up behind the paper.
- A beat with `"under"` and `"undertext"` has a second line that comes from behind the player while Koko speaks; `vo.py` records it too.
- Menu and Quit are one tab on the table that unfolds when it is looked at or a finger comes near (`Host.menuFolded`, `Game.wantMenu`).
- `breach/Throat.kt`: the mouth in the ceiling; it leans along the player's line of sight, and at its end is the `Eye` from lesson 3's wall, which finds the player at the cue `found`. Its pictures: `tools/models/throat_tex.py`.
- `docs/SPIKES.md`: what was proven, and what was not. `docs/LORE.md`: what the script borrows, and what is ours.

## Working here

- Build and test, in the foreground, one Gradle at a time (rules in `D:\Source\Repos\CLAUDE.md`):
  `./gradlew --no-daemon --no-watch-fs "-Pkotlin.compiler.execution.strategy=in-process" :core:test :app:assembleDebug`
  with `JAVA_HOME` set to Android Studio's `jbr`. Something on this PC suspends Gradle's JVMs: run
  `tools/gradle/unsuspend.ps1` beside the build and stop it after.
- Release: `:app:assembleRelease`, signed by `keystore.properties` (git-ignored; the key is `~/.android/ouija-release.jks`). A clone
  without that file signs with the debug key: copy it in before building an APK to hand in. A release does not install over a
  debug build, and uninstalling loses the save, so the headset keeps debug builds while the game is being tested.
- Submitting: `D:/Source/Repos/pico-submit/verify_tag.sh` (fresh clone, version check, tag `v<version>`). A tag never moves.
- Emulator: `bash tools/emu/check_app.sh <name> <seconds> [first lesson 1-9]` (`RUN=2` to `5` for a later playthrough, with a tour each: `tour_r2.txt` to `tour_r5.txt`;
  `PROBE=tools/emu/look.sh LOOKS=...` for stills in other directions) takes the shared lock, runs, records to `shots/<name>/`,
  stops the emulator and frees the lock. `PROBE=tools/emu/tour.sh TOUR=tools/emu/tour.txt` takes stills and clips through
  several lessons in one run (`tour2.txt`: the opening, a second round, all three endings; `tour3.txt`: the late lessons first; `tour4.txt`, `tour5.txt`: the great seal and the bill). Not while ComfyUI is generating: both use the GPU.
- `PROBE=tools/emu/names.sh` checks two names with separate progress, and that erasing all saves empties the book. `PROBE=tools/emu/whole.sh
  FRESH=1` plays one name from playthrough 1 to the end of 5 and sums up the log.
- Stills come seconds after the beat they wait for. For anything short (a spell, the give-back) use a `rec` line in the tour.
- The emulator has no hands and no eyes, and no table in reach: lessons are played there by fake hands (`autoplay`).

## Status

- 19 Dec 2026: playthroughs 2 to 5 written; the lessons that are new in each ran on the emulator by fake hands, and no real hand has tried
  them. Voiced: 1 and 2 and the shared lines. 3 to 5 have captions only (about 21,700 characters to record, more than the
  month's quota had left; it resets on 26 December).
- 20 Dec 2026: one name played from playthrough 1 to the true ending by fake hands, in four sittings on the same save (the emulator
  restarted between them); the book was empty afterwards. It had stuck in playthrough 5, lesson 5, where the board was away when
  she asked for an answer: put right, and `CoreTest.theBoardIsOutWheneverItIsNeeded` now looks for that in every lesson.
- The emulator's `com.pico.spatial.runtime` gains about 43 MB a minute even with the game closed, and after about an hour the
  system ends the game for low memory. The game's own process stayed under 360 MB. Not known whether a headset does this.
- 19 Dec 2026: the old one-playthrough game was played from a wiped save to the epilogue in one run (19 minutes with fake hands: `FRESH=1 WAIT=5000`).
- 19 Dec 2026: all nine lessons written, voiced and played to the end on the emulator by fake hands, both endings too.
  The owner then played that version on the headset. What has changed since, and needs checking there: `docs/HEADSET.md`.
- The basement's two 4096 pictures take 10 to 15 s each to hand to the runtime on the emulator (off the main thread), so
  they are fetched a lesson early: `Game.ahead`. Her costumes and
  the tarot cards too: read at the start of a lesson they cost 1 to 3 s.
