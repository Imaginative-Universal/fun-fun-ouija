"""What is on the other side of the paper girl: the fox herself (props/herself.glb), as if printed in ink on the back of her.

    "C:/Program Files/Blender Foundation/Blender 5.1/blender.exe" -b -P tools/models/paperback.py     then
    python tools/models/paperback.py      media/gen/paperback.png -> app/src/main/assets/koko/back.png
"""
import sys
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
RAW, OUT = ROOT / "media/gen/paperback.png", ROOT / "app/src/main/assets/koko/back.png"
W, H = 676, 1024
try:
    import bpy
except ImportError:
    bpy = None

if bpy:
    import math
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(ROOT / "app/src/main/assets/props/herself.glb"))
    s = bpy.context.scene
    m = bpy.data.materials.new("m"); m.use_nodes = True
    n, l = m.node_tree.nodes, m.node_tree.links
    n.clear()
    t, e, o = n.new("ShaderNodeTexImage"), n.new("ShaderNodeEmission"), n.new("ShaderNodeOutputMaterial")
    t.image = bpy.data.images.load(str(ROOT / "app/src/main/assets/props/herself.jpg"))
    l.new(t.outputs[0], e.inputs[0]); l.new(e.outputs[0], o.inputs[0])
    for q in s.objects:
        if q.type == "MESH":
            q.data.materials.clear(); q.data.materials.append(m)
    c = bpy.data.objects.new("cam", bpy.data.cameras.new("cam")); s.collection.objects.link(c); s.camera = c
    c.data.type = "ORTHO"; c.data.ortho_scale = 2.78
    c.location, c.rotation_euler = (0, -5, 1.33), (math.pi / 2, 0, 0)
    s.render.engine = "CYCLES"; s.cycles.samples = 24; s.cycles.use_denoising = False
    s.render.film_transparent = True; s.view_settings.view_transform = "Standard"
    s.render.resolution_x, s.render.resolution_y = W * 2, H * 2
    s.render.filepath = str(RAW)
    bpy.ops.render.render(write_still=True)
else:
    import numpy as np
    from PIL import Image, ImageDraw, ImageFilter
    from scipy import ndimage as nd
    im = Image.open(RAW).convert("RGBA"); a = np.asarray(im).astype(np.float32) / 255
    al = a[..., 3]; grey = a[..., :3] @ np.array([0.35, 0.45, 0.2], np.float32)
    grey = nd.gaussian_filter(grey, 1.5) / np.maximum(nd.gaussian_filter(al, 1.5), 0.02)
    # Four inks, and a line where one part stands before another.
    lo, hi = np.percentile(grey[al > 0.5], (3, 98)); k = np.clip((grey - lo) / (hi - lo), 0, 1) ** 0.9
    steps = np.array([[9, 7, 9], [26, 20, 22], [66, 50, 45], [198, 180, 152]], np.float32)
    level = np.digitize(k, (0.22, 0.46, 0.72)); rgb = steps[level]
    edge = np.hypot(nd.sobel(grey, 0), nd.sobel(grey, 1)); ink = np.clip((edge - 0.42) / 0.3, 0, 1)[..., None]
    rgb = rgb * (1 - ink) + np.array([5, 3, 5]) * ink
    pic = Image.fromarray(np.dstack([rgb, al * 255]).clip(0, 255).astype(np.uint8)).resize((W, H), Image.LANCZOS)
    # Her eyes, which the ink left empty.
    for x in (314, 354):
        y = 363
        g = Image.new("RGBA", pic.size); ImageDraw.Draw(g).ellipse((x - 5, y - 4, x + 5, y + 4), fill=(235, 20, 10, 255))
        pic = Image.alpha_composite(Image.alpha_composite(pic, g.filter(ImageFilter.GaussianBlur(4))), g.filter(ImageFilter.GaussianBlur(1)))
    pic.save(OUT); print(OUT, pic.size)
    b = Image.new("RGBA", pic.size, (150, 140, 128, 255)); b.alpha_composite(pic); b.convert("RGB").save(ROOT / "shots/paperback.png")
