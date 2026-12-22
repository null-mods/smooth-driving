"""python build.py [game_dir] [jdk_bin]  -- builds SmoothDriving.jar. Needs a JDK 21 or newer.
The game's classes are Java 25. An older javac refuses to read them, so the build reads copies
with the class version byte lowered. The copies stay in a temp folder."""
import os, subprocess, sys, tempfile, zipfile, shutil
here=os.path.dirname(os.path.abspath(__file__))
game=sys.argv[1] if len(sys.argv)>1 else r'C:\Program Files (x86)\Steam\steamapps\common\ProjectZomboid'
jdk=sys.argv[2] if len(sys.argv)>2 else r'C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\bin'
tmp=tempfile.mkdtemp(prefix='smoothdriving-build-')
try:
    cp=[]
    for name in ('ZombieBuddy.jar','projectzomboid.jar'):
        out=os.path.join(tmp,'ct-'+name)
        with zipfile.ZipFile(os.path.join(game,name)) as zi, zipfile.ZipFile(out,'w',zipfile.ZIP_STORED) as zo:
            for i in zi.infolist():
                if not i.filename.endswith('.class'): continue
                d=bytearray(zi.read(i))
                if d[6]*256+d[7]>65: d[6:8]=bytes([0,65])
                zo.writestr(i.filename,bytes(d))
        cp.append(out)
    classes=os.path.join(tmp,'classes'); os.makedirs(classes)
    src=os.path.join(here,'src','smoothdriving')
    files=[os.path.join(src,f) for f in os.listdir(src) if f.endswith('.java')]
    subprocess.run([os.path.join(jdk,'javac.exe'),'-proc:none','-cp',os.pathsep.join(cp),'-d',classes]+files,check=True)
    jar=os.path.join(here,'SmoothDriving','42','media','java','client','SmoothDriving.jar')
    os.makedirs(os.path.dirname(jar),exist_ok=True)
    subprocess.run([os.path.join(jdk,'jar.exe'),'cf',jar,'-C',classes,'smoothdriving'],check=True)
    print('built',jar)
finally:
    shutil.rmtree(tmp,ignore_errors=True)
