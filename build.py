"""Offline compilation and behavior checks with test doubles. None of the doubles ship as classes."""
from pathlib import Path
import os, subprocess as sp, zipfile, json, tempfile
os.chdir(Path(__file__).resolve().parent)
work = tempfile.TemporaryDirectory()
stubs=Path(work.name)/'fixture'
out=Path(work.name)/'classes'
Path('build').mkdir(exist_ok=True)
def write(pkg,cls,code):
    p=stubs/pkg.replace('.','/')/(cls+'.java')
    p.parent.mkdir(parents=True,exist_ok=True)
    p.write_text('package '+pkg+'; import java.util.*; '+code+'\n')
bm='de.bluecolored.bluemap.api'
ug='eu.pb4.graves'
ev='net.fabricmc.fabric.api.event'
write('net.fabricmc.api','ModInitializer','public interface ModInitializer {void onInitialize();}')
write('net.minecraft.server','MinecraftServer','public class MinecraftServer {}')
write(ev,'Event','public abstract class Event<T> {public abstract void register(T handler);}')
write(ev+'.lifecycle.v1','ServerTickEvents','''import net.fabricmc.fabric.api.event.Event;
public final class ServerTickEvents {
 public interface EndTick { void onEndTick(net.minecraft.server.MinecraftServer s); }
 public static EndTick end;
 public static final Event<EndTick> END_SERVER_TICK = new Event<>() { public void register(EndTick e){end=e;} };
}''')
write('net.minecraft.resources','Identifier','public record Identifier(String s) {public String toString(){return s;}}')
write('com.mojang.authlib','GameProfile','public record GameProfile(UUID id,String name){}')
write(ug+'.other','Location','public record Location(net.minecraft.resources.Identifier world,int x,int y,int z){}')
write(ug+'.grave','Grave','''public record Grave(long getId, com.mojang.authlib.GameProfile getProfile, eu.pb4.graves.other.Location getLocation, boolean isRemoved, boolean isEmpty){}''')
write(ug,'GravesApi','''import eu.pb4.graves.grave.Grave; public final class GravesApi{
 public static Collection<Grave> graves = List.of();
 public static int calls; public static Collection<Grave> getAllGraves(){assert Thread.currentThread().getName().equals("main");calls++;return graves;}
}''')
write('com.flowpowered.math.vector','Vector3d','public record Vector3d(double x,double y,double z){}')
write(bm+'.markers','Marker','public abstract class Marker{}')
write(bm+'.markers','POIMarker','''import com.flowpowered.math.vector.Vector3d; public class POIMarker extends Marker{
 public String icon; public int x,y; public void setIcon(String str,int a,int b){icon=str;x=a;y=b;} public String label,detail; public Vector3d position;
 public POIMarker(String s, Vector3d v){label=s;position=v;}
 public void setDetail(String s){detail=s;}
}''')
write(bm+'.markers','MarkerSet','''public class MarkerSet{
 private final Map<String,Marker> markers = new HashMap<>();
 public MarkerSet(String label, boolean toggleable, boolean hidden){}
 public Map<String,Marker> getMarkers(){return markers;}
}''')
write(bm,'AssetStorage','public interface AssetStorage { Optional<java.io.InputStream> readAsset(String name)throws java.io.IOException; }')
write(bm,'BlueMapMap' ,'public interface BlueMapMap { AssetStorage getAssetStorage(); String getId(); Map<String,de.bluecolored.bluemap.api.markers.MarkerSet> getMarkerSets(); }')
write(bm,'BlueMapWorld','public interface BlueMapWorld { Collection<BlueMapMap> getMaps(); }')
write(bm,'BlueMapAPI','''public abstract class BlueMapAPI{
 public static BlueMapAPI api;
 static java.util.function.Consumer<BlueMapAPI> up,down;
 public static void onEnable(java.util.function.Consumer<BlueMapAPI> listener){up=listener;if(api!=null)up.accept(api);}
 public static void onDisable(java.util.function.Consumer<BlueMapAPI> listener){down=listener;}
 public static void enable(BlueMapAPI a){api=a;if(up!=null)up.accept(a);}
 public static void disable(BlueMapAPI a){api=null;down.accept(a);}
 public abstract Optional<BlueMapWorld> getWorld(Object id);
 public abstract Collection<BlueMapMap> getMaps();
}''')
src=sorted(Path("src").rglob("*.java"))
sp.run(["java","--module","jdk.compiler/com.sun.tools.javac.Main","-encoding","UTF-8","-d",str(out),"Check.java",*map(str,src),*map(str,stubs.rglob("*.java"))],check=True)
version=json.loads(Path('fabric.mod.json').read_text())['version']
jar=Path(f'build/KestrelGraveMap-{version}.jar')
with zipfile.ZipFile(jar,'w',compression=zipfile.ZIP_DEFLATED) as z:
    def add(f, name):
        info = zipfile.ZipInfo(name)
        info.create_system = 3
        info.external_attr = 0o100644 << 16
        z.writestr(info, Path(f).read_bytes(), compress_type=zipfile.ZIP_DEFLATED)
    add('fabric.mod.json', 'fabric.mod.json')
    for f in sorted((out/'dev').rglob('*.class')):
        add(f, f.relative_to(out).as_posix())
    for f in src:
        add(f, 'META-INF/source/'+f.name)
    add('LICENSE','META-INF/LICENSE')
with zipfile.ZipFile(jar) as z:
    assert z.testzip()==None
    assert all(f.startswith('dev/kestrel/graves/') for f in z.namelist() if f.endswith('.class'))
    assert json.loads(z.read('fabric.mod.json'))['entrypoints']['main'][0].replace('.','/')+'.class' in z.namelist()
    print(z.namelist())
import shutil
shutil.rmtree(out/'dev')
for mode in [[],['early']]:
    sp.run(["java","-ea","-Djava.awt.headless=true","-cp",str(jar)+os.pathsep+str(out),"check.Check",*mode],check=True)
work.cleanup()
