# Text for the Devpost form

**Name:** Fun Fun Ouija!

**Tagline:** A cheerful paper fox teaches you to use a spirit board on your own table. It's only a game.

**Track:** Native Spatial SDK

## Inspiration

It started as an idea around how a game on rails can make a player feel in control. The second inspiration was the idea
that ghosts can only be seen out of the corner of your eye. A spirit board joins the two: your hand is on the planchette,
and you are never quite sure who is moving it.

## What it does

You sit at your real table. Koko, a paper cut-out fox girl, lays a board on it and teaches you the rules. There are
stamps to collect. Then the lessons change, Koko grows, your walls open, and things stand at the edge of your sight that
are gone when you look.

There are five playthroughs, each a different game: tarot and a basement, a seance and an attic, a mirror and what is
behind it, a birth chart and a paper door, and last a fight using the spells Koko taught you. Koko remembers you.
Only the fifth lets you say goodbye.

It is a horror game for adults. It has a gentle setting, no strobing, and a Quit that always works.

## How I built it

I made this game with Claude Code. I developed a story around those two ideas and used Claude Fable 5.2 to plan the first
draft of the game.

I built a workflow for images, music and short movies using an MCP I created for ComfyUI. I used Google Lyria for
additional music, a Blender MCP for any 3D modeling I needed, and an MCP for ElevenLabs for generated voices. I gave all
of these tools to Claude Opus 5.5, and later Opus 5.6, to build the actual app in Kotlin with the PICO Spatial SDK 6.2.8.

I then played the game on the headset and said what was wrong, in plain words. The agent changed the code, the script or
the sound, then ran the tests. It started the PICO emulator with the PICO CLI, let the game play itself with pretend
hands, and looked at the pictures. What it couldn't judge, like loudness, comfort and real hands, it put on a list for me.
Then I put the headset on again, and we iterated for several days until the game felt complete.

`docs/HOW-BUILT.md` has the details.

## Challenges

- **An emulator has no hands.** Every gesture got a pretend version, so the whole game can be tested by machine.
- **What frightens is what you nearly see.** Figures leave at a direct look, but stay a moment for a head turned slowly.
- **Real rooms.** The game fits the board to the real table, opens the real walls, and brings its own table if there is none.

## What I am proud of

Sound comes from where a thing is, so you turn before you see it. The real room takes part: you knock on your own table to
answer the dead.

## What I learned

A coding agent goes much further when it can see its own work, and when it says plainly what it could not check.

## What's next

More playthroughs, more languages, and a release on the PICO store.

## Built with

Kotlin, PICO Spatial SDK, SpatialUI, PICO CLI, PICO emulator, Claude Code, Blender, ComfyUI, ElevenLabs, Google Lyria

## Testing instructions

Copy "For the judges" from `README.md`.
