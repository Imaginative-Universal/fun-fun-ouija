"""The Devil's chains (tarot, lesson 4): two generated rattles, slowed so that the links weigh something, one over the other.

    python tools/art/chains.py media/sfx/chains551.mp3 media/sfx/chains553.mp3      -> app/src/main/assets/sfx3d/chains.ogg
"""
import subprocess, sys
from pathlib import Path
OUT = Path(__file__).resolve().parents[2] / "app/src/main/assets/sfx3d/chains.ogg"
# The first begins where its links do; the second lies under it for the weight, without its top.
mix = ("[0:a]pan=mono|c0=0.5*c0+0.5*c1,aresample=48000,atrim=0.95,asetpts=PTS-STARTPTS,asetrate=48000*0.60,aresample=48000,highpass=f=70[a];"
       "[1:a]pan=mono|c0=0.5*c0+0.5*c1,aresample=48000,asetrate=48000*0.70,aresample=48000,highpass=f=60,lowpass=f=4200,volume=1.3[b];"
       "[a][b]amix=2:normalize=0:duration=longest,atrim=0:6.2,afade=t=in:d=0.01,afade=t=out:st=5.0:d=1.2,loudnorm=I=-15:TP=-1:LRA=14,aresample=48000[o]")
subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", sys.argv[1], "-i", sys.argv[2], "-filter_complex", mix, "-map", "[o]", "-ac", "1", "-c:a", "libvorbis", "-q:a", "5", str(OUT)], check=True)
