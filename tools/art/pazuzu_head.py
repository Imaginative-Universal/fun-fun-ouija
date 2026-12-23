"""His head as the ghost wears it: lit from above on the left, on nothing."""
import bpy,math
from pathlib import Path
from mathutils import Vector
R=Path(__file__).resolve().parents[2]
bpy.ops.wm.open_mainfile(filepath=str(R/'media/models/pazuzu.blend'))
s=bpy.context.scene; s.render.engine='CYCLES'; s.cycles.samples=128; s.view_settings.view_transform='Standard'; s.render.film_transparent=True
p=bpy.context.preferences.addons['cycles'].preferences; p.compute_device_type='OPTIX'; p.get_devices()
for d in p.devices: d.use=d.type=='OPTIX'
s.cycles.device='GPU'
s.render.resolution_x=s.render.resolution_y=1000
for o in list(s.objects):
    if o.name.startswith('Torus') : bpy.data.objects.remove(o)
b=next(x for x in bpy.data.materials['bronze'].node_tree.nodes if x.type=='BSDF_PRINCIPLED'); b.inputs['Metallic'].default_value=.35; b.inputs['Roughness'].default_value=.45
for at,e,c in (((-.5,-.9,1.1),16,(1,.93,.85)),((.6,-.6,.4),4,(.6,1,.75)),((0,.6,1.2),8,(1,.8,.6))):
    d=bpy.data.lights.new('l','AREA'); d.energy=e; d.color=c; d.size=.4; l=bpy.data.objects.new('l',d); s.collection.objects.link(l); l.location=at; l.rotation_euler=(Vector((0,-.05,.38))-l.location).to_track_quat('-Z','Y').to_euler()
c=bpy.data.objects.new('c',bpy.data.cameras.new('c')); s.collection.objects.link(c); s.camera=c; c.data.type='ORTHO'; c.data.ortho_scale=.30
at=Vector((0,-.05,.37)); a=math.radians(8); c.location=at+Vector((math.sin(a),-math.cos(a),0))*2; c.rotation_euler=(at-c.location).to_track_quat('-Z','Y').to_euler()
s.render.image_settings.file_format='PNG'; s.render.image_settings.color_mode='RGBA'; s.render.filepath=str(R/'shots/ghead.png'); bpy.ops.render.render(write_still=True)
