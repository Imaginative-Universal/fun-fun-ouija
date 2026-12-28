# To check on the headset

The owner played it through on the headset on 19 December 2026. What has changed since then has run only on the
emulator, with fake hands, a fake line of sight and a stand-in table. New or changed:

a. **Scan**: after Play, a ring of light over your real floor, walls and table; then your table outlined. Is the outline
   on its edge?
b. **Planchette** glows when you touch it.
c. **The wax seal** at the end of lessons 1 to 7: press and hold. Easy to reach, easy to hit?
d. **Salt** (lesson 5): hold a hand out low and sweep it round the chair. Can you close the ring sitting down? It closes
   itself at 58 % (`Circle.ENOUGH`). Does the real table hide the part under it?
e. **Sounds** behind you, and the breath in your ear: right place, right loudness? Nobody has heard these files.
f. **Veins**: on the skin, not floating over it? The heights are `thick` and 0.0125 in `HandMark.row`.
g. **Blood** (lesson 7): look up. Does it look wet? Does it land on your real table?
h. **Smoothness**: lessons 5 and 7 carry the most.
i. **Opening**: foxfires come out of your room, lean to a hand held out, and gather into the title. Too long? Too dark?
   One stays at your side: does it go out when you look at it?
j. **The bill** (lesson 8): threads drawn out of your palms into her. Do they start at your hands?
k. **The three ways out**: YES, NO and GOODBYE. Can you steer to each? After NO, look at the next title.
l. **Her name game** (lesson 9, after YES): your name burning on your real walls, flat on them, readable.
m. **Again**: play a second round. She should act as if you had never met, and the questions should differ.
n. **Her reminders** late in the game (take your hand away): the dark voice, not the child's. And "Wee-jee".
o. **The window** (lessons 5 and 7): a wooden sash set into your real wall, not a screen hung on it?
p. **Her shadow** (lesson 5): once the candle burns, it falls away from the flame.
q. **The great seal** (lesson 7): draw the star, then keep a hand on it. Do the threads reach your palm? Too bright?
s. (Playthrough 1 no longer has this; see the new ending below.) **She comes nearer** (lesson 8) each time she takes something, and ends face to face. Too near, or not near enough?
   `Approach.metres` in core `Unseen.kt`. Can you still reach Quit, on the right, and the whole board?
r. **Shades**: smoke figures at the edge of sight. Do they go when you look?

k, l and m above are out of date: there is now one way out of playthroughs 1 to 4 (YES), and "again" is the next playthrough.

## The new ending of playthrough 1, and shadows that are never seen (20 December 2026)

Testers: the ending was not scary enough, and a threat that can be looked at stops being one. None of this has been on a
headset. To go straight there: files `run1` and `lesson8` (see the next section).

1. **Shadows and figures**: turn your eyes, not your head, toward one. Is it gone before you have it? If you still catch
   them, raise `Periphery.GLANCE` (36 degrees from where the head points; the headset does not tell us where the eyes are).
2. (Items 2 to 4 now belong to lesson 9 only; in lesson 8 she is in front, see the next section.) **Her voice** behind the chair: does it come from behind your head? Loud enough? The same line
   also plays softly in both ears (`Speech.UNDER`): lower that if it spoils the direction, raise it if words are lost.
3. **Her fingers** beside your shoulders: at the very edge, only just there? `Nape.reach`, `Nape.SEEN`.
4. **Turn right round** during the bill. You should hear her go round behind you, and see nothing.
5. **The dark**: is it really black, with no strip of your room? Can you still see and press Quit?
6. **The face** was taken out on 27 December. The dark now holds only her eyes, coming nearer, for about 6 s; they go, the light comes back and it is
   all undone. Long enough? Too long? Is anything seen to vanish as the light returns?
   **Say no twice** (lesson 8, playthroughs 1 to 4): asked again once, in new words, then it goes on to the name without a yes.
   **Refuse the name** (lesson 8, "Who?"): go to NO, or wait 15 seconds. Leans in; then it pulls. Can you fight it, and feel it? `Refusal`, `Planchette.tug`.
7. **After the thanks** (lesson 9): steps up to the chair, a pause, and her last words from behind.
8. **Stairs** (lesson 7): see the next section.
9. **The next card**: after the ending, do players understand that there is another game waiting? Koko says it when the
   card turns out to be full, the card says "card 1 of 5", and the title offers "Play card 2".
10. **"You know this is just a game, right?"**: twice in each of playthroughs 2 to 5. Too often, or not enough?

## After the owner's playthrough (21 December 2026)

1. **The circle** (lesson 5) is now Arcana Lab's: two rough lines of sand, 1.07 m from you. It glows,
   with low mist over it, brightest where it falls and all round when it closes. Too bright, or too faint, in your room? Does it lie flat on your floor? Does it run under furniture oddly?
2. **Stairs** (lesson 7): the woman with the wet hair stands at the top until you look. Look away and back: she is lower,
   standing another way, and quite still while you look. Core `Descent`: `CAUGHT`, `MOST` (treads each time), `PACE`.
   Every tread squeaks as she comes onto it (27 December), three sounds at random, the owner's choice. Loud enough, too loud, and from the stairs? `Stairs.squeak`, `tools/art/stairs_sound.py`.
3. **The window** (lessons 5 and 7) is always the same woman.
4. **The ending** (lesson 8): the paper falls away from you, the light goes down, and she is in front in dark mist. Can you
   make out a shape, and no more? Eyes bright enough? `Herself.SHADOW`, `MIST`, `room`, `CLOSE`. Do the threads clearly run
   from your hands to her?
5. **The book** (lesson 6): letters burn while you face it, brightest where your eyes rest. The log says `grimoire: read at ... by the eyes` (or `head`,
   if eye tracking was refused). `Grimoire.REACH` is how far round. Is it in the right place, or beside it?
6. **No standstill** at the start of lesson 6: `mesh ...: upload took ... none for ... ms` once or twice is all right;
   `worst gap` of seconds is not.

7. **Filmed figures at the edge of sight** (every playthrough) and on the stairs had never been in the scene at all: only
   heard and logged (`Film.stand()` now puts them there). So every one you meet is new. Too many, too bright, too near?

### Mirrors like water, and the basement's figures (21 December 2026; neither tried with a real hand or heard)

1. **The black mirror** (lesson 5): when Koko says "Put a finger in", do. Do rings run out from the finger, and
   does what stands in the mirror bend with them? **Does the part of your finger past the glass vanish?** While a mirror is up the system's own cut-out of your hands is off
   (`hands: ours to cover` in the log) and we keep a window open for the part this side of the glass. If the whole hand
   vanishes, or shows through whole, or its outline is ragged or late, say which: `Water.RADII`, `Water.SKIN`.
2. **The tall mirror** (playthrough 3, lessons 4 and 5): the same, up to the wrist.
3. **The basement's figures** (lessons 6 to 8, playthrough 1): each comes nearer while it slides out to the very edge of sight. Can you
   see that something is there, and never quite get it? Turn slowly, then fast. Core `Drift`: `FIRST`, `LAST`, `PACE`.
4. **Their sounds**: clicking in the throat and wet breath (the woman with the wet hair, on the stairs too), clicking (the
   bent one), wheezing (the old one), a moan (the veiled one), dragging (the crawling one). From the right place? Any that sound silly?
5. **The flicker**: a snap of torn tape when one figure becomes another; fainter when it only changes its stance.
6. **The woman with the wet hair** is the first night's picture again: no face under the hair, until she is within about a metre (the basement,
   `Unseen.CLOSE`; the last look at her below the stairs, `Stairs.FACE`; the black mirror when she is right behind the glass). Is it seen, and long enough?
7. **The door** (lesson 7): she leaves the window and tries the barred door (blows, a long lean that bends the planks, one last blow) before
   the stairs. `room/Door.kt`, `tools/models/door.py`. Too loud? Do you see the wood bend, with the head and hands in it?
8. **The coin** (lesson 5) is struck metal now, with a fox on it. Does it read as gold, and catch the light as it slides?
9. **The credits** say at once that the next game is a different one. Did you want to play it?
10. **Drawing the glyph** (lesson 5) squeaks like a grease pencil, louder and higher the quicker the finger. `Sounds.grease`, `tools/art/grease.py`.
11. **Playthrough 2** opens with "Oh good. You came back." and Koko knows the player throughout lesson 1.
12. **The Devil's chains** (lesson 4): as Koko says "See the chains?" heavy chains rattle behind you and over your head. From there, and heavy
    enough? Louder than her? `Around.haunt("chains")`, `tools/art/chains.py`.

13. **Taking a game up again**: quit in the middle of any lesson, once with things on the table, and come back. Everything that stood there
    should stand there again (core `SetOut`, `Game.restore`). On the emulator: `lesson4` and `beat38` beside `autoplay`, or "4+beat38" in a tour.

## The five playthroughs (new, no real hand has tried any of it)

To go straight to one: an empty file `run2` to `run5`, and `lesson1` to `lesson9`, beside the app's `autoplay` flag (see
`tools/emu/check_app.sh`). With `autoplay` the hands play by themselves, so for a real try play it through.

1. **Menu and Quit** lie flat on the table, to the left. Easy to read and to press? Ever in the way of a hand?
2. **Who is playing**: names in the list, and New game. Two names, each with its own progress. Past lesson 1, a name asks: Continue, Start this card over, or That isn't me. "Erase all saves" in the menu says whose they are, asks, and empties the list.
3. **Seance** (2, lessons 4 and 5): a fingertip to each wick; both hands flat on the table; both hands raised to the face.
4. **Attic** (2, lessons 6 to 8): lift the trunk's lid with a hand. Is the sloping roof too close?
5. **Mirror** (3, lessons 4 and 5): a hand on the glass, six times. When it bursts, do pieces come too near the face?
6. **Behind the glass** (3, lessons 6 to 8): one tall mirror, stuck back together out of its pieces. Find the piece she is in; she is in more of them each time.
7. **Birth chart** (4, lessons 4 and 5): turn the wheel with a hand; touch a star. Is the far side in reach?
8. **Paper door** (4, lesson 6): touch each heap of leaves. When the walls go, is the plain comfortable?
9. **Buer** (4, lessons 7 and 8) climbs round you, a foot at a time. Does following him make you dizzy? Is he still comic?
   **The slow flashes** (4, lesson 3, third time the light goes; 4, lesson 8, when he comes; 2, lesson 8, when Pazuzu wakes):
   does the veil cover everything, hands too? Is it comfortable? Can Quit still be pressed? Gentle must have none.
   **Pazuzu grows in black smoke** (2, end of lesson 6; twice in lesson 7): it closes over him, pours over the rim of the trunk and
   across the floor, and thins about him where he is now, taller. No cut and no blackout. Is he ever seen to jump? Too slow? (`Pour`.)
   Awake (lesson 8) he comes nearer slowly, in plain sight. The last time in lesson 7, do his eyes rise well?
   **What sits under the rafters** (2, lesson 6): is it only just seen? Is the hum felt more than heard? Look away and back.
10. **Ward** (5, lesson 4): one flat palm held out. Too strict? `Arms.hands`: 0.62 for the way it faces, 0.24 m from the head.
11. **Bolt**: palms facing each other for a second, then push. Does it go off by itself, or not at all? (0.45 m/s, 5 cm)
12. **Sign** (5, lesson 5): trace it in the air with a fingertip. `SIZE`, and 4.5 cm of slack.
13. **Salt**: a hand in the bowl on the right, then throw. Hand tracking may lose a fast hand: pinching the bowl throws too.
14. **The fights** (5, lessons 7 and 8): is 1.8 s enough to get a palm up? Too long? The dog stops 0.72 m from the face
    (1.05 m in the gentle setting): too near? Can it be followed while Koko is calling out?
15. **The end** (5, lesson 8): GOODBYE works at the first try, the name is crossed out on the card, and is gone from the title.

16. **The table** (20 December: a low table was missed, and the stand-in stood about 13 cm above it). Is the board on the
    real top now? If not, the log says why: `adb logcat -d -s "FunFunOuija!"`, the lines that start `table:` list every
    level surface the scan knows, its name, height, tilt, size and distance, what was wrong with it, and which was chosen.
    After Play a sign sinks to the table and asks the player to look down: do the eyes follow it, and is it in the way?
    **Table height** (the button between Menu and Quit): does laying a hand on the table put the line on its top? The log
    says what it read (`height:` and `table: set to`). `HandLevel.SKIN` is the guess to change if it is always a little off.
    21 December: the scan ran a corner of the table out between the player's legs. The line should now be a plain rectangle
    on the table (`table: scanned ...; taken as ...` in the log has both outlines, to test `TableFit.tidy` on). **Find it
    again** restarts plane detection (`walls: looking again`), but the headset keeps its own map and may report the same
    planes; **Put the board under my hand** is the way out when it does: does the board land where the hand lay?
17. **The start**: foxfires a second or two after launch, with the loading behind them. Do they ever freeze?
18. **The eye** (lesson 3): skin at first, then it opens, looks about and finds you. Does it look at your face from where you
    sit? Does your room shine in it? Do the lashes stay behind the wall? `Eye.AWAKE` is how long it sleeps. Also try the
    gentle setting: slower, and it does not snap to you.

From the first version, still worth a look:

1. **Table**: sit at a real table and start. The board should lie flat on it, the right way round, within reach.
   Koko should say "That one is perfect". Then try away from any table: she says she brought her own.
2. **Planchette**: rest your fingers on it. It moves; lift them and it stops. In lesson 1, can you spell your name?
3. **Edge of vision** (lessons 2 and 3): something to the side that goes when you look at it.
4. **Holes**: the eye in lesson 3 and the window in lesson 5 sit on a real wall, with depth behind them.
5. **Hands**: touch the tarot deck; trace the sigil; light the candle; pull the coin; flick at the window; a palm on the
   book (lesson 6) and on the seal (lesson 7). Are the ink veins on your hands, not beside them?
6. **Basement** (lesson 6): look down and left for the trapdoor. Is the room comfortable once it has closed in?
   Does the floor look like a floor?
7. **Ceiling** (lesson 7): look up.
8. **Last choice** (lesson 8): can you drag it to GOODBYE and keep it there for 14 seconds? Too hard, or too easy?
   `influence` in `lesson_8.json` sets it: nearer 1 is easier, and it must stay above 0.5 to be winnable.
9. **Sound**: her voice against the music, knocks from the right direction, nothing painfully loud.
10. **Leaving**: the quit button, whatever it says, and the system's own exit, at any moment. Then come back.
11. **Smoothness**: any stutter at the start of a lesson, above all 5 (the basement is being fetched) and 6.
- Play for more than an hour in one go: on the emulator the system ends the game for low memory after about 68 minutes.

## Hauntings by playthrough (new, 20 December; untried by any player)

- **The stairs** (lesson 7, first playthrough): the tall one now waits at the top, with steps sounding there, until you
  look round at it (18 s at most), and comes down while you watch. At the bottom it creeps only while you look away,
  slowly. Did you see it come down? Could you catch it moving?
- **Playthroughs 2 to 5** have none of the first one's ghosts or shade. Instead: small black things that scurry about
  the floor beside and behind the chair and scatter when you look down at them; black arms that grow up out of the
  floor and reach for your knees, and are snatched back when you look; and the demons that followed you.
- **New sounds**, louder and more often each playthrough: a door slam behind you, claws in the walls, steps that come
  right up behind the chair, scurrying under it, something wet sliding, steps on the ceiling, wings overhead, a ball that
  rolls up to your feet, three knocks, a nail on the window, humming, a music box, a tongue click in your ear, two claps,
  a dog growling and panting behind you. Listen for any that sound wrong (made by a model and not yet heard by anyone):
  above all `pant` and `click`. Is the slam too loud?
- **The opening**: the room goes dim round one small flame that only stands there while the game is made; the foxfires
  come when that is done. Do they fly evenly now? The log says how long the wait was and the longest frame
  (`opening: the fires go …`, `opening: the fires flew …`).
- **The line of light round the table** is one band with rounded corners. Are they clean on your own table?

## The basement and the seance (new, 21 December; seen on the emulator only, its sounds heard by nobody)

- **The seal's beat** (lessons 7 and 8): a double thud from the middle of the table, quicker and louder under your hands.
  Does it come from the seal? Is it too much under her voice? `Mandala.throb`.
- **The door**: the blows are heavier and sound as if the door were half as far away (`Door.NEAR`). Loud enough now?
- **The eye in the mouth** (lesson 7, 23 December) is the eye from the wall in lesson 3 (`breach/Eye.kt`): asleep, then looking about, and it finds you at
  "It's seen you". Do you know it again? Is it big enough from your chair? `Throat.FILL`, `EYE_AT`.
- **The mouth in the ceiling** moans from inside itself. Does it come from above? It is new inside: broken boards, then a
  red gullet with rings of teeth, and the eye at the far end. Can you see all the way up from your chair?
- **Drawing** (your name in lesson 5, the seal in lesson 7): the line burns itself in. Where it has got to is an ember with a thread
  of smoke, in place of the white cube. Can you still see where to put your finger?
- **At the basement window**: she leaves it to the right before the first blow on the door, and after the last one goes by it from the
  door to the stairs. Does Koko stand in the way of it from your chair?
- **The small one** (lesson 7) changes when you look away, or after 12 seconds if you never do. Before, staring at it stopped the game.
  A tester saw through it (27 December): its cut-out had holes inside the body. Is it solid now, against the red fire too? `tools/art/small.py`.
- **From one playthrough to the next**: about half the waiting, quicker credits, and only the end of the opening before the title.
- **The cards** (lesson 4) no longer deal themselves. A pinch or a touch counts only when a card is due, and once. Touch the
  deck while Koko talks: nothing. Leave your hand on it: nothing until you lift it. Touch it when she asks: one card.
- **The Sight** (lesson 4) was taken out on 27 December. After The Guest it goes straight to the press. Does the lesson still end well?
- **She who sits**: one may sit on your own chair or sofa, if the scan knows one: does
  she sit ON it, at the right height, facing the right way?
- **The woman above you** (any playthrough, by chance): head down out of the ceiling, up and to one side, grinning. Do you
  notice her without looking for her? Does she go when you look up? Does her body fade into your ceiling, or stop short?
- **The boy at the window** (playthrough 4, lesson 2): he comes up out of the fog, scratches, asks to be let in. Play it twice,
  once with yes and once with no. Is his "thank you" right behind you? Can you hear him clearly through the glass?
- **The woman on the stairs** is seen from the side, a foot on each of two steps, another way each time you look. Do her feet
  stand on the treads? Does she look flat? She turns a little toward you (`Stairs.side`).
- **The fox at the end** (lesson 8): a new man's voice, deep and slow, from the figure, with a lower double behind you on
  both sides and a whisper going round your head. Too much? Is it
  understood? Her jaw opens as she nears, spit hangs from it, and the wet sounds are behind you.
- **The face in the dark**: something goes round you and nearer, a moment of nothing, then a different sound from each of
  five sides and the scream in front. TOO LOUD? Start with the volume low. `Around.shock`; gentle has none of it.
- **Going by behind you** (every playthrough): feet and cloth, or someone running, from one ear round to the other.
  Does it pass behind, or through your head? `Around.pass`, `away`.
- **The seance** (playthrough 2, lessons 4, 5 and 7): flames on the wicks; a hand comes to rest beside each of yours, a pale
  one on the right, a green one on the left. Do they lie on the table beside your own hands, and stay out of them? Turn to
  look: "Don't look! You'll break the seance." Does she say it only when you mean to look, and not when you look at your
  own hands? `Sitters.update`: 9 degrees for a hand, 17 for an elbow, 22 for a shoulder.

## The later nights (new, 21 December; seen on the emulator only, its sounds and voices heard by nobody)

To go straight to one: files `run2` to `run5` and `lesson1` to `lesson9`, as above.

- **Menu tab** (everywhere): one small tab on the table, left. Look at it, or bring a finger near, and it unfolds. Does it open when you want it
  and stay shut when you do not? Quit is inside. `Game.wantMenu`: 13 degrees, 17 cm, 2.5 s.
- **The headset's own hands** (23 December): `Visible` was asked for everywhere from 22 December, for the coin's sake, and showed a cut-out of
  the real hand over the board; it did not hide the coin. Now `Default` again (`hands: as the system shows them`). Are the ghost hands back at the
  board, and does a hand still hide the coin?
- **Your hand hides the coin** (2, lesson 2; 1, where the coin is called): asking the system for the real hands was not enough (22 December: the coin
  showed through a hand laid over it). While a hand is low over the coin and not quick we keep a window of our own open, the shape of the hand (`HandWindow`); anywhere else, as in the wave at the window, there is only the system's own picture (23 December: ours trailed a quick hand). Does the coin
  vanish under the palm? Is there a rim of bare table round the fingers? Then `HandWindow.FLESH` is too thick, or the 3 cm it is pulled to the eye too much.
- **Hide and clap** (2, lesson 2): the coin lies on the board, on the little gate at the top edge; the planchette goes out of its way. A hand flat over it for 2.5 s; after 45 s it goes on alone. At the claps the coin is gone for good: lift your hand and there is nothing. Three sets of two claps, 1.8 s apart: close behind on the left, at the right ear, in front of the face (23 December: louder, and three in place of one). Loud enough? Can you tell where each is?
- **Arms out of the ceiling** (2, lesson 3): over the table, glowing green, dripping, out of a hole full of green mist. One comes to 46 cm from your face (`Tentacles.NEAR`) and stops.
  Too near, too long? Is the hole on your real ceiling? Gentle: three arms, none near.
- **The poppet** (2, lesson 5): pinch a pin, push it into the doll. Does a pin come to the fingers at once, and go in where you put it? Can you
  leave the last one (25 s)? Then lesson 6: a red mark on the back of your hand for each pin. On the skin?
- **The corner** (2, lesson 7): somebody with their back to you, to the right behind Koko. The corner darkens first; when the candles go the dark closes over them, and thins to an empty corner.
- **The gardener** (3, lesson 2): after LOOK BEHIND HER she stands behind Koko with a pair of shears, six snips, and is gone with the last. Does
  the snip land as the blades meet, and come from her? Then lesson 5, after "There's nobody behind you": the same shears, close behind your head,
  three snips, and three more nearer. Loud enough? Behind you, and not in front? `Frights.snipBehind`.
- **A hand in the mirror** (3, lesson 4, and the black mirror in 1): held in front of the glass, the system cuts your hand out, so its edge should be
  clean; from 2.5 cm off it is our own cut-out, now in the shape of a hand. Is there still a rim of the room round the fingers? Then `Water.FLESH` is too
  thick. Do fingertips vanish early? Then it is too thin. Does the change-over show? `Water.REACH`.
- **The button** (3, lesson 5): press it with a finger. Does it go down under the finger, and click when it should? Then the piece of mirror: your
  own hands in it, a little late. Leave it alone for 25 s in another game.
- **The sheet** (3, lesson 6): to the left. It is lower each time you look away and back.
- **The boy** (3, lesson 7): a bell under the table. LOOK DOWN between your knees. Too near, too loud? Gentle has the bell only.
- **Knocking** (4, lesson 2): knock on the real table, three times. Heard at the first knock? Does a hand that only lies down set it off?
  `Frights.rap`; a knock is now known by its movement (`Knocks`: it falls 1.3 cm or more, quickly, and stops within 8.5 cm of the table).
- **The light going** (4, lesson 3): slow, three times, somebody nearer each time. Comfortable?
- **The box again, and the walker** (4, lesson 5); **the poppet on a chair** (4): on your real chair or sofa, facing you?
- **Spiders** (5, lesson 2): out of a crack in a real wall, over it and down to the floor. On the wall, not in front of it? Do they reach you?
  Smooth enough?
- **Her other voice** (5, lesson 3): something is said from behind you while Koko speaks. Can you make out both?
- **Under the ceiling** (5, lesson 6): one click, behind and above. Look up.
- **Koko's last fight** (5, lesson 8): the fox stands up behind her. Can you see her, and still see the fight? `Battle` dims the room more now.
- **After it all** (5, lesson 9): an empty table, and the planchette goes to GOODBYE with nobody touching it.

## After the second card's play notes (new, 22 December; seen on the emulator only, its sounds heard by nobody)

- **Slow turn**: turn the head very slowly toward something at the edge of sight. It should stay about a second in full view; a quick turn still ends it.
  `Stealth.SLOW` (18 degrees a second) is a guess.
- **Second playthrough's ghosts**: different figures, and never the same crawler twice running.
- **Knocks** (lesson 5): knock on the real table with a fist or fingers, once for no, twice for yes. Is each knock counted once? On 22 December only one in many was: the log now says how each hand fell (`parlor: a hand fell`), `Knocks.FALL`, `FAST`, `NEAR`. The knocks are wood now, not a pan (`tools/art/raps.py`).
- **The instruments**: tambourine, violin and trumpet are heard each from its own place, and stop dead before they fall. They land flat, lie still about two seconds and fade. Knock once: they come up, do not play, and are put down.
  One knock was taken for two on 22 December: a hand that hovers first, a bounce and both fists at once now count as one. The log gives the count (`parlor: music NO, 1 knocks`).
- **Souls and sitters**: loud enough now? Each soul is heard from where it is; a breath beside the head with mist from it every 6 to 12 seconds.
- **Tentacles**: a gurgle from the hole, slime that follows the arms, a slurp when they go.
- **The coin** (lesson 2): three sets of claps, from three sides (above).
- **Pins**: in the head or the groin, Koko remarks on it, after the cry.
- **A table in the attic and the basement**: they hide the real one, so a wooden one of the same outline and height grows over it. Is it where your hands meet the
  real top? Too large or crooked means the scan's outline is. The log says `table: hidden, so ours stands there`.
- **The hands at the seance** are new, shaped from photographs. Do they still look real close to, and beside your own?
- **The dialog box** no longer flashes when its words change, and lies over her tails. Does it hold everywhere, the board's answers too?
- **Pazuzu between lessons** (6 to 7, 7 to 8): he stays where he stands; he used to go for a second. What sat in the corner in lesson 6 is taken back by the dark at the start of 7.
- **The ladder** (2, lesson 6): the hatch is at the scanned ceiling's height (2.40 m without one; the log says `the hatch is`), and the ladder goes up through it. Does it meet your ceiling and your floor?
- **Attic**: what sits in the corner is a model now, with too many arms, and should still be barely a shape. The corner goes dark first (5 s), and it shows out of the dark over the next 16: is it ever seen to arrive? Its arms take turns, slowly, and each is heard
  from where it is: joints as it goes, fingertips as they come down. Are they loud enough, and not too loud? Look away for a while: its head goes further over. The window: a moon (lesson 6), cloud, storm, then dust and locusts when he wakes.
- **Playthrough 4, lesson 6**: a knife tapping the floor to the right. Look for her. Gentle: she only fades.

## After the third card's play notes (new, 23 December; seen on the emulator only)

- **The fogged glass** (3, lesson 3, after IN THE GLASS): a piece of your wall is dark glass. Three breaths fog it, a hand comes down it, an eye looks out
  of the streak, blinks and is breathed over. Is the eye on your line, wherever you sit? Can you hear the breaths, the palm and the squeak, and from there?
  Its times are at the end of `Fogged.kt`; the sounds are made by `tools/art/cold.py`.
- **The pieces of the mirror** (3, lesson 5): the small ones reflect your own room, as the headset knows it: light and color, not a sharp picture. Pinch one
  and twist, or move the hand: does it turn as you mean it to, and come near enough? The limits in `Glass.hands` are guesses. Gaze and pinch turns it by itself.
- **The tall mirror** (3, lessons 6 to 8; 23 December): the drawn room and the man at his board are gone. Every piece is a mirror and reflects your own room, as the headset
  knows it: light and color, not a sharp picture. Lilith is in one piece in lesson 6, three, then six in lesson 7, and in all of it in lesson 8. Can you tell it is
  your room? Is the piece she is in easy to find, but not at once? `Behind.settle`; the breaks are `kit/.../Pane.kt`.
- **Your hands in the piece of mirror** (3, lesson 5, after the button; 23 December): only the bones are left of them, a third of a second late. Do they follow your
  fingers, with the backs of the hands the right way round? The joints are only known for real hands, so nobody has seen them move. `Button.mirror`; the bones are `props.py bones`.
- **Pazuzu has four wings** (2, lessons 6 to 8, and his ghost afterwards): the same bronze as before, with a second pair up and out. Does he still fit in the trunk?
- **The opening is low** (23 December): the first flame and the ring of fires are 30 degrees under the eyes, over where the table is likely to be, and rise into the title.
  Do you look down by yourself? Is the neck comfortable? Is the table found sooner after Play (`table:` in the log)? `Foxfire.LOW`, `LOW_AT`.
- **The table's edges** (23 December): the line round the table was some 9 cm short and up to 5 degrees askew, because the
  fit cut into the scan's rounded corners. Now a rectangle is fitted at any angle (`TableFit.tidy`), and an older reading under
  the table is passed over. Do all four sides lie on the real edges? Every outline is in the log: `table: scanned ...; taken as ...`.
- **The thing in the attic's corner** (2, lesson 6; 23 December) sits still: it no longer turns after your head. Lean from side to side. Its head still goes further over while you look away.
- **The breath beside you** (2, lessons 4 and 5; 23 December): the mist hung before the eyes for good if the hands withdrew in the middle of it. Now it thins away, and stays where it was breathed.
- **The credits** (all cards; 23 December) are a page of a sticker book now: flags, a paw for every game, and a little face for each of the cast, that says the same grim things. As the last line comes they all stop blinking and look at you. Is it funnier? Can every line be read from the chair?
- **The bill** (all cards): it takes ordinary things now: candy (if you were asked, and said you like it) or a first kiss; sleep, and an itch for each pin;
  a song's words, the oldest friend; fire's warmth, anything green; every dog. Twenty new lines, heard by nobody yet. A card begun before has them in place of the old ones.
- **They linger** (3, 4 and 5; 23 December): what is at the edge of sight stays a quarter of a second longer for each stamp once you look at it, 1.75 s with a full card. `Haunt.linger`.
- **Each ghost has its own sound** (all cards; 23 December), from where it stands, to make you look: a croak for the wet-haired woman, cracking joints when she crawls, sobs for the widow, chattering teeth for the old man on all fours, an owl for Lilith, and so on; every 5 to 7 seconds while Koko is not speaking, but once only before lesson 5 of playthrough 1. Nobody has listened to them yet: is each one right for its ghost, loud enough, and does it come from the right place?
- **Pazuzu** (3 on; 23 December) came fifteen times in seven lessons, five times as often as anybody else. A demon that followed you now comes once a lesson at most (`Haunt.due`).
- **Her words and the near mirror** (3, lesson 8; 23 December): the box comes forward along your line of sight, and stays before the glass (`Behind.clear`).
- **She says it again** (all cards; 23 December): when a thing for the hands is not done she says her line about waiting and then the instruction once more; a question, from her second time on.
  Hands that move, or try the wrong thing, put her off for 28 seconds now, not 40, and no longer start the clock again. Too soon for you? `Patience.MOST`. `"again"` in a script names the line, where it is not the last one said.
- **Days left** (4, lesson 2; 23 December): the board spelled SLEEPS, which only some children count in.
- **The paper door on the plain** (4, lessons 6 to 8; 23 December): its opening had a picture of the plain of its own, and Buer went out of sight behind it. Once the walls are gone the
  door is an empty frame, and he is seen through it. Does the change show, as the last of the room goes?
- **"The clock wound"** (4, lesson 8; 23 December) is read to rhyme with "sound" now, not as an injury.
- **Eyes of their own in the wall** (4 and 5; 23 December): a goat's in playthrough 4 (Buer), the buried dog's in playthrough 5. Playthrough 3 keeps its fogged glass. Does the bar of the goat's pupil read?
- **Who the dog is** (5, lessons 3 to 7; 23 December): Koko tells what was done to him, what he is to her, and what he has come for. Six new lines. Is it enough, and early enough? Too grim?
- **The fights have stakes** (5, lessons 7 and 8; 23 December). Four candles are your life: every blow that gets through puts one out, the room darkens and your heart is heard. He comes in three rounds, worse in
  each: thrown off, back from another side, cracks burning wider, growl and bark lower and bigger. Against him the bolt is red; against her it is blue and splits in five. Her blows pull gold threads out of
  your hands. Is it hard enough? Too long? Is the bark too loud, close by? `Duel`, `Battle.LAIRS`.
- **The sign is fire** (5, lesson 5), and burns on whoever it lands on.
- **It all comes back** (5, lesson 8; 23 December): nine seconds of light pulled out of her into your hands, with a wind that sucks at the room. Do the threads end in your palms? Too bright?
- **Koko at the end** (5, lesson 8; 23 December): she kneels with her ears down once she is beaten, then stands with her hands clasped, and hugs her book as she crosses you out. She is small, and blinks again.
- **Salt** (5; 23 December): the bowl is a real one, and each pinch and throw has a short sound of its own. They used a hiss of over six seconds, and a dozen quick ones piled up. Scoop fast: is it quiet as soon as you stop?
- **The boy under the table** (3, lesson 7; 23 December) was easily missed. The bell rings, Koko says not to look under the table, and it rings again; he waits 36 seconds for you to look down. Turning either the head or the eyes down finds him now; if he is missed again, the log says how far off both were (`the boy waits`).
- **"I could be clever about it"** (3, lesson 8; 23 December): Koko lets slip how she could fool you. Does it come back to you at the end of playthrough 5?

- **What comes nearer has its own sound** (23 December): the bronze scrape (`drag`) is Pazuzu's alone now. Bare feet, one of them dragged, for the one who walks across the room (4, lesson 5);
  damp cloth on the table for the hands beside yours at the seance (2); a rush of cloth and breath for the veiled one who charges (4, lesson 3); a hem over the floor for Lilith (3, lessons 6 to 8).
  Made by `tools/art/nearer.py`; nobody has listened to them yet.

- **The other side is back to front** (3, lesson 8; 23 December): from when Lilith and the player change places until they are traded back, the board (YES is on the right), the letters it spells,
  the list and the stamp card are reversed, and the list and the card change sides. Her captions and Quit are not: they have to be read. Can you still find YES and a letter? The list now hangs on the mirror's side and draws in to keep clear of it: does it ever cut into the glass?
- **Buer is heard, and is never cut** (4, lessons 6 to 8, and going by in 5; 23 December): two growls and a snarl from his face, every 7 to 10 s; a growl at each flash of light as he comes, a roar once he stands before the player, and another at each step nearer as the bill is read (growls when gentle);
  a thud on the dirt where each foot comes down, louder as he comes nearer. He fades out and in, goes on round from one lesson to the next, and jumps only in the dark. Are the thuds in time with his feet, and can you tell where he is with your eyes shut?
- **The two fights have their own music** (5, lessons 7 and 8; 23 December): the owner's two tracks, `fight_dog` and `fight_koko`, each played from its first note, from when the fight can be fought until it is won,
  then 16 s of none, and the lesson's own again. Can you still hear his growl before a strike, and Koko calling out which spell? Too loud? Do you hear where it goes round (every 2 min 36 s)? `Battle.tune`, `tools/art/fight.py` (`LOUD`).
- **Your good side** (3, lesson 5): after "All better!" Koko owns up that it is still on the list. What is owed has a dash on the list now, not a check mark; what is paid is struck through.
- **The dog's barks** (5, lesson 7; 24 December) are about twice as loud, and the music dips for each. Loud enough over it, and not too loud at your face? `Battle.dog`, `tools/art/battle.py`.
- **Buer's song** (4, lesson 6; 23 December): the owner's track, from when the paper door opens to the end of the lesson. It is low for 25 s and swells as the walls go. Does it cover Koko? `Beyond.tune`.
- **Koko fights as something wilder** (5, lesson 8; 23 December): with the first spell the paper folds down and gets up as `f1`, wide on her feet with her claws out; before the last round as `f2`, on one knee, in rags and still snarling.
  She winces when she is hurt. Beaten, she is the paper child with her ears down, as before. Can you tell the last round by her? Is she too dark to see by then? `Battle.feral`, `tools/art/feral.py`.
