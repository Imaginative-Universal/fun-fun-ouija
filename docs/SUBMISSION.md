# Text for the Devpost form

**Name:** Fun Fun Ouija!

**Tagline:** A cheerful paper fox teaches you to use a spirit board on your own table. It's only a game.

**Track:** Native Spatial SDK

## Inspiration

Kokkuri-san is a Japanese schoolroom game: a coin, a sheet of letters, and a spirit you must always send home. Mixed
reality seemed the right place for it. On a flat screen a ghost stays behind the glass. A headset looks at your room and
draws on it. Koko says so herself: "A screen was only ever a wall, and we are no good at walls."

## What it does

You sit at your real table. Koko, a paper cut-out fox girl, lays a board on it and teaches you the rules. There are
stamps to collect. Then the lessons change, Koko grows, your walls open, and things stand at the edge of your sight that
are gone when you look.

There are five playthroughs, each a different game: tarot and a basement, a seance and an attic, a mirror and what is
behind it, a birth chart and a paper door, and last a fight using the spells Koko taught you. Koko remembers you.
Only the fifth lets you say goodbye.

It is a horror game for adults. It has a gentle setting, no strobing, and a Quit that always works.

## How we built it

Kotlin and the PICO Spatial SDK 6.2.8, with Claude Code (Claude Opus models) as the coding agent. The owner played and
sent notes. The agent changed the game, ran the tests, and watched the game play itself on the PICO emulator through the
PICO CLI. `docs/HOW-BUILT.md` has the details. Other AI tools: ElevenLabs (voices), ComfyUI with open models (pictures,
figures, sound effects, music) and Google Lyria (three tracks).

## Challenges

- **An emulator has no hands.** Every gesture got a pretend version, so the whole game can be tested by machine.
- **What frightens is what you nearly see.** Figures leave at a direct look, but stay a moment for a head turned slowly.
- **Real rooms.** The game fits the board to the real table, opens the real walls, and brings its own table if there is none.

## What we are proud of

Sound comes from where a thing is, so you turn before you see it. The real room takes part: you knock on your own table to
answer the dead.

## What we learned

A coding agent goes much further when it can see its own work, and when it says plainly what it could not check.

## What's next

More playthroughs, more languages, and a release on the PICO store.

## Built with

Kotlin, PICO Spatial SDK, SpatialUI, PICO CLI, PICO emulator, Claude Code, Blender, ComfyUI, ElevenLabs, Google Lyria

## Testing instructions

Copy "For the judges" from `README.md`.
