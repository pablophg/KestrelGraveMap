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
write('com.mojang.authlib','GameProfile','public record GameProfile(String name){}')
write(ug+'.other','Location','public record Location(net.minecraft.resources.Identifier world,int x,int y,int z){}')
write(ug+'.grave','Grave','''public record Grave(long getId, com.mojang.authlib.GameProfile getProfile, eu.pb4.graves.other.Location getLocation, boolean isRemoved, boolean isEmpty){}''')
write(ug,'GravesApi','''import eu.pb4.graves.grave.Grave; public final class GravesApi{
 public static Collection<Grave> graves = List.of();
 public static Collection<Grave> getAllGraves(){return graves;}
}''')
write('com.flowpowered.math.vector','Vector3d','public record Vector3d(double x,double y,double z){}')
write(bm+'.markers','Marker','public abstract class Marker{}')
write(bm+'.markers','POIMarker','''import com.flowpowered.math.vector.Vector3d; public class POIMarker extends Marker{
 public String label,detail; public Vector3d position;
 public POIMarker(String s, Vector3d v){label=s;position=v;}
 public void setDetail(String s){detail=s;}
}''')
write(bm+'.markers','MarkerSet','''public class MarkerSet{
 private final Map<String,Marker> markers = new HashMap<>();
 public MarkerSet(String label, boolean toggleable, boolean hidden){}
 public Map<String,Marker> getMarkers(){return markers;}
}''')
write(bm,'BlueMapMap','public interface BlueMapMap { String getId(); Map<String,de.bluecolored.bluemap.api.markers.MarkerSet> getMarkerSets(); }')
write(bm,'BlueMapWorld','public interface BlueMapWorld { Collection<BlueMapMap> getMaps(); }')
write(bm,'BlueMapAPI','''public abstract class BlueMapAPI{
 public static BlueMapAPI api;
 public static synchronized Optional<BlueMapAPI> getInstance(){return Optional.ofNullable(api);}
 public abstract Optional<BlueMapWorld> getWorld(Object id);
 public abstract Collection<BlueMapMap> getMaps();
}''')
write("check","Check",'''import dev.kestrel.graves.GraveMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import eu.pb4.graves.GravesApi;
import eu.pb4.graves.grave.Grave;
import eu.pb4.graves.other.Location;
import com.mojang.authlib.GameProfile;
import net.minecraft.resources.Identifier;
import de.bluecolored.bluemap.api.*;
import de.bluecolored.bluemap.api.markers.*;
public class Check extends BlueMapAPI {
 static final String key="kestrel-active-graves";
 record View(String getId,Map<String,MarkerSet> getMarkerSets) implements BlueMapMap {
   View(String id){this(id,new HashMap<>());}
   Map<String,Marker> pins(){return getMarkerSets.get(key).getMarkers();}
 }
 View surface=new View("world"), caves=new View("caves"), nether=new View("nether"), end=new View("end");
 public Collection<BlueMapMap> getMaps(){return List.of(surface,caves,nether,end);}
 public Optional<BlueMapWorld> getWorld(Object w){return switch(w.toString()){
  case "minecraft:overworld" -> Optional.of(()->List.of(surface,caves));
  case "minecraft:the_nether" -> Optional.of(()->List.of(nether));
  case "minecraft:the_end" -> Optional.of(()->List.of(end));
  default -> Optional.empty();
 };}
 static Grave g(int id,String name,String world,int x,boolean removed,boolean empty){
   return new Grave(id,new GameProfile(name),new Location(new Identifier("minecraft:"+world),x,-29,30),removed,empty);
 }
 static void sync(){for(int i=0;i<40;i++)ServerTickEvents.end.onEndTick(null);}
 public static void main(String[] args) {
  new GraveMap().onInitialize();
  var p = g(10,"Alex","overworld",-500,false,false);
  var q = g(11,"Two","overworld",0,false,false);
  var n = g(12,"<bad>","the_nether",12,false,false);
  GravesApi.graves=List.of(p,q,n);
  sync();
  Check c=new Check(); api=c;
  var other=new MarkerSet("Other",true,false); c.surface.getMarkerSets.put("other",other);
  sync();
  assert c.surface.pins().size()==2 && c.caves.pins().size()==2 && c.nether.pins().size()==1 && c.end.pins().isEmpty();
  var pin=(POIMarker)c.surface.pins().get("grave-10");
  assert pin.position.x()==-499.5 && pin.position.y()==-28.0 && pin.position.z()==30.5;
  assert pin.detail.contains("Alex") && pin.detail.contains("Y -29");
  assert !((POIMarker)c.nether.pins().get("grave-12")).detail.contains("<bad>");
  sync(); assert c.surface.pins().get("grave-10")==pin;
  GravesApi.graves=List.of(g(10,"Alex","overworld",-500,false,true),g(11,"Two","overworld",0,true,false),n);
  sync();assert c.surface.pins().isEmpty() && c.nether.pins().size()==1;
  assert c.surface.getMarkerSets.get("other")==other;
  GravesApi.graves=List.of(g(12,"Two","the_end",90,false,false));
  sync(); assert c.nether.pins().isEmpty() && c.end.pins().size()==1;
  c.end.getMarkerSets.clear(); sync(); assert c.end.pins().size()==1;
  api=null; sync(); api=c=new Check(); sync(); assert c.end.pins().size()==1;
  GravesApi.graves=List.of(); sync(); assert c.end.pins().isEmpty();
  System.out.println("Marker lifecycle checks passed.");
 }
}''')
src=Path("src/dev/kestrel/graves/GraveMap.java")
sp.run(["java","--module","jdk.compiler/com.sun.tools.javac.Main","-encoding","UTF-8","-d",str(out),str(src),*map(str,stubs.rglob("*.java"))],check=True)
jar=Path('build/KestrelGraveMap-1.0.0.jar')
with zipfile.ZipFile(jar,'w',compression=zipfile.ZIP_DEFLATED) as z:
    z.write('fabric.mod.json')
    for f in (out/'dev').rglob('*.class'):z.write(f,str(f.relative_to(out)))
    z.write(src,'META-INF/source/GraveMap.java')
with zipfile.ZipFile(jar) as z:
    assert z.testzip()==None
    assert all(f.startswith('dev/kestrel/graves/') for f in z.namelist() if f.endswith('.class'))
    assert json.loads(z.read('fabric.mod.json'))['entrypoints']['main'][0].replace('.','/')+'.class' in z.namelist()
    print(z.namelist())
# Verify the original release against the current source, independent of ZIP dates.
released=Path('releases')/jar.name
if released.is_file():
    with zipfile.ZipFile(jar) as a, zipfile.ZipFile(released) as b:
        if set(a.namelist()) == set(b.namelist()) and all(a.read(n) == b.read(n) for n in a.namelist()):
            print('All archive entries match the released JAR.')
        else:
            print('Archive entries differ from the original build. Check the source and JDK version.')
import shutil
shutil.rmtree(out/'dev')
sp.run(["java","-ea","-cp",str(jar)+os.pathsep+str(out),"check.Check"],check=True)
if released.is_file():
    sp.run(["java","-ea","-cp",str(released)+os.pathsep+str(out),"check.Check"],check=True)
work.cleanup()
