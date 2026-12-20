# Spikes

Emulator eyrie_62 (OS 6.2.1), Spatial SDK 6.2.8. Nothing here has been on a headset yet.

## 1. A hole punched through a surface (19 Dec 2026): works on the emulator

`breach/Breach.kt`. `PortalComponent(world, enable, doubleSide = false, allowClipping = true, allowEntityCrossing = true)`
with a `PortalMaterial` on a mesh of our own (a ragged fan of 44 points), and a `PortalWorldComponent` on the entity
holding what is behind. In a Mixed Stage, over the room:

- The mesh's own outline is the hole's outline: no plane or shader needed.
- Only what is inside the mouth shows; spheres behind it sit at depth and hide one another.
- Where the world has nothing, the portal draws black (its default solid background).
- Scaling the mouth entity opens and closes the hole.
- The portal world is a child of the hole's root, beside the mouth, so the pair moves as one.
- No sign in the log or the frame times that three portals are a problem (worst gap 306 ms, when the third was made
  in mid-play: make them while a lesson is being built).

Since seen on the emulator: a hole on a wall the room scan found, a trapdoor in the floor (the hole on its back), a window
and a round mirror (other outlines), baked GLB models behind a hole.

Not seen yet: things reaching out (`PortalCrossableComponent`), stereo depth, and all of it over real passthrough.

## 2. Koko as a flat picture (19 Dec 2026): works on the emulator

A 740 x 1024 PNG with alpha on `MeshResource.createPlane` (upright, facing +z) with a TRANSPARENT `UnlitMaterial`:
clean edges, no green fringe, colours as drawn. Expression edits from ComfyUI come back scaled by 0.9925 and shifted
by about 4 px, the same each time, so `tools/art/faces.py` lines them up and takes only the eyes and the mouth.

## 3. The emulator's home screen

Right after boot, home can open over an app that is already running and push its Stage into the background: no planes,
hands `NOT_IN_FULL_SPACE`, and the recording shows home. `tools/emu/check_app.sh` looks for that and starts the app again.

## 4. The room on the emulator

57 planes: 18 walls, 1 floor, 5 ceilings, 3 tables (tops 0.35 to 0.70 m up, 3 to 6 m from the player). None is within
reach, so a run on the emulator uses a stand-in table. The floor plane is 0.40 m above the Stage's y = 0, and it is
found only after `build()`: read `ctx.floor` each time, never once at build.
