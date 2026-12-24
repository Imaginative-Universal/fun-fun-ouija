# How it was built

Fun Fun Ouija! was made in December 2026 by one person directing a coding agent, Claude Code (Claude Fable 5.2 for the first plan, Claude Opus 5.5 and 5.6 for the build). The
owner chose the story, played on the headset and said what was wrong. The agent wrote the code, scripts, shaders and
model scripts, tested on the PICO emulator, and changed what the play notes asked for. The git history follows it in order.

## The loop

1. **Play.** The owner plays a card on the headset and sends notes in plain words: "it is using the same audio that Pazuzu does".
2. **Find.** The agent finds the cause in the code, the scripts or the logs.
3. **Change.** Code, a line of dialogue, a sound or a picture.
4. **Test.** Unit tests read every lesson of all five playthroughs and check the rules: no strobing, no dead ends, no
   fight that can be lost, no line id used twice.
5. **See.** The agent starts the emulator with `pico-cli`. The game plays itself with pretend hands (`autoplay`), while a
   tour script turns the view, films the moments named in it and reads the log (`tools/emu/`).
6. **Say what is not known.** Loudness, comfort and real hands cannot be judged on an emulator. Those go on a list for the
   headset (`docs/HEADSET.md`).

## What made that possible

- **A script apart from the code.** Lessons are JSON beats. `:core` is plain Kotlin with no Android in it, so its tests run in seconds.
- **Every gesture has a pretend version**, so the whole game can be run by a machine.
- **Rules written down.** `AGENTS.md` holds the owner's decisions, so that a later session does not undo them.

## PICO features used

- Spatial SDK 6.2.8, one Full Stage over passthrough; SpatialUI for the panels.
- Scene understanding: the real table takes the board, and walls and ceiling open.
- Hand tracking: planchette, cards, candles, traced signs, palms on glass, spells, and knocks on the real table.
- Eye tracking: things at the edge of sight are gone when looked at.
- Sound placed in the room, and Shader Graph materials written by script and packed with `pico-cli`.

## Tools

| Work | Tool |
|---|---|
| The first plan | Claude Code (Claude Fable 5.2) |
| Code, script drafts, shaders, testing | Claude Code (Claude Opus 5.5 and 5.6), PICO CLI and emulator |
| Voices | ElevenLabs, by its API and its MCP server |
| Pictures, filmed figures, sound effects, lesson music | ComfyUI with open models (Qwen-Image and Wan 2.2 among them), on our own computer, through an MCP server the owner made |
| Three music tracks | Google Lyria |
| Models | Blender 5.1, by Python script and a Blender MCP server; MPFB (CC0) for the arms at the seance |

Some building blocks (hands, walls, audio, effects) come from the owner's own prototypes, FUI Lab and Arcana Lab, both
begun in December 2026.
