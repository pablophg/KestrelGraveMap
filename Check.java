package check;
import dev.kestrel.graves.GraveMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import eu.pb4.graves.GravesApi;
import eu.pb4.graves.grave.Grave;
import eu.pb4.graves.other.Location;
import com.mojang.authlib.GameProfile;
import net.minecraft.resources.Identifier;
import de.bluecolored.bluemap.api.*;
import de.bluecolored.bluemap.api.markers.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public class Check extends BlueMapAPI {
 static final String key="kestrel-active-graves";
 static Thread main;
 static final UUID owner=UUID.nameUUIDFromBytes("Alex".getBytes());
 static final byte[] face=face();
 static byte[] face(){
    String[] pix={"aaaabbaA","abbcbbba","abcccccc","bbcbbcbc","bfdbbdff","cdfddfdc","cddeeddc","dddccddd"};
    int[] colors={0x642916,0x391728,0x9c4630,0xffbd83,0xa45646,0x4267be};
    BufferedImage image=new BufferedImage(48,48,BufferedImage.TYPE_INT_ARGB);
    for(int y=0;y<48;y++)for(int x=0;x<48;x++)
       image.setRGB(x,y,0xff000000|colors[pix[y/6].toLowerCase().charAt(x/6)-97]);
    try(var out=new ByteArrayOutputStream()){ImageIO.write(image,"png",out);return out.toByteArray();}
    catch(Exception e){throw new AssertionError(e);}
 }
 static class View implements BlueMapMap{
    final String id;
    final Map<String,MarkerSet> sets=new HashMap<>();
    final AtomicInteger reads=new AtomicInteger();
    volatile CountDownLatch gate;
    volatile byte[] supplied=face;
    volatile boolean invalid;
    final AtomicInteger badReads=new AtomicInteger();
    View(String id){this.id=id;}
    public String getId(){return id;}
    public Map<String,MarkerSet> getMarkerSets(){return sets;}
    public AssetStorage getAssetStorage(){return name->{
      if(Thread.currentThread()==main||invalid)badReads.incrementAndGet();
      reads.incrementAndGet();
      if(gate!=null)try{gate.await(3,TimeUnit.SECONDS);}catch(InterruptedException e){throw new IOException(e);}
      byte[] data=supplied;
      if(invalid)badReads.incrementAndGet();
      return data!=null && name.equals("playerheads/"+owner+".png") ? Optional.of(new ByteArrayInputStream(data)):Optional.empty();
    };}
    Map<String,Marker> pins(){return sets.get(key).getMarkers();}
    POIMarker pin(int n){return (POIMarker)pins().get("grave-"+n);}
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
   return new Grave(id,new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()),name),new Location(new Identifier("minecraft:"+world),x,-29,30),removed,empty);
 }
 static void tick(){ServerTickEvents.end.onEndTick(null);}
 static void sync(){for(int i=0;i<40;i++)tick();}
 static BufferedImage decode(String icon)throws Exception{
    assert icon.startsWith("data:image/png;base64,");
    var bytes=Base64.getDecoder().decode(icon.substring(icon.indexOf(',')+1));
    var image=ImageIO.read(new ByteArrayInputStream(bytes));
    assert image.getWidth()==40 && image.getHeight()==48;
    assert image.getRGB(0,0)==0 && image.getRGB(20,47)!=0;
    return image;
 }
 static void waitFace(View v,int id,String fallback)throws Exception{
   for(int i=0;i<200 && v.pin(id).icon.equals(fallback);i++){Thread.sleep(10);sync();}
   assert !v.pin(id).icon.equals(fallback);
 }
 public static void main(String[] args) throws Exception {
  main=Thread.currentThread();
  var p=g(10,"Alex","overworld",-500,false,false);
  var q=g(11,"Two","overworld",0,false,false);
  var n=g(12,"<bad>","the_nether",12,false,false);
  GravesApi.graves=List.of(p,q,n);
  Check c=new Check();
  c.surface.gate=new CountDownLatch(1);
  if(args.length>0) enable(c);
  new GraveMap().onInitialize();
  if(args.length==0){
    sync(); assert GravesApi.calls==0;
    CompletableFuture.runAsync(()->enable(c)).join();
  }
  assert GravesApi.calls==0;
  var other=new MarkerSet("Other",true,false); c.surface.sets.put("other",other);
  tick();
  assert c.surface.pins().size()==2 && c.caves.pins().size()==2 && c.nether.pins().size()==1 && c.end.pins().isEmpty();
  var pin=c.surface.pin(10);
  assert pin.position.x()==-499.5 && pin.position.y()==-28.0 && pin.position.z()==30.5;
  assert pin.detail.contains("Alex") && pin.detail.contains("Y -29");
  assert !c.nether.pin(12).detail.contains("<bad>");
  assert pin.x==20 && pin.y==47;
  String fallback=pin.icon;
  ImageIO.write(decode(fallback),"png",new File("build/fallback.png"));
  for(int i=0;i<39;i++)tick();
  assert GravesApi.calls==1;
  tick(); assert GravesApi.calls==2 && c.surface.pin(10)==pin;
  c.surface.gate.countDown();
  waitFace(c.surface,10,fallback);
  waitFace(c.caves,10,fallback);
  var portrait=c.surface.pin(10);
  var img=decode(portrait.icon);
  ImageIO.write(img,"png",new File("build/portrait.png"));
  assert c.surface.pin(11).icon.equals(fallback);
  assert c.caves.pin(10).icon.equals(portrait.icon);
  var original=ImageIO.read(new ByteArrayInputStream(face));
  for(int y=0;y<16;y++)for(int x=0;x<16;x++)
     assert img.getRGB(12+x,14+y)==original.getRGB(3*x+1,3*y+1);
  sync(); assert c.surface.pin(10)==portrait;
  assert c.surface.reads.get()==2 && c.surface.badReads.get()==0;
  GravesApi.graves=List.of(p,g(15,"Alex","overworld",4,false,false));
  sync();assert c.surface.pin(15).icon.equals(portrait.icon) && c.surface.reads.get()==2;
  GravesApi.graves=List.of(g(10,"Alex","overworld",-500,false,true),g(11,"Two","overworld",0,true,false),n);
  sync();assert c.surface.pins().isEmpty() && c.nether.pins().size()==1;
  assert c.surface.sets.get("other")==other;
  GravesApi.graves=List.of(g(12,"Two","the_end",90,false,false));
  sync(); assert c.nether.pins().isEmpty() && c.end.pins().size()==1;
  c.end.sets.clear(); sync(); assert c.end.pins().size()==1;
  CompletableFuture.runAsync(()->disable(c)).join();
  var count=GravesApi.calls;
  sync(); sync(); assert GravesApi.calls==count;
  Check next=new Check(); enable(next); tick(); assert next.end.pins().size()==1;
  GravesApi.graves=List.of(); sync(); assert next.end.pins().isEmpty();
  next.surface.supplied=new byte[]{1,2,3};
  GravesApi.graves=List.of(p);sync();Thread.sleep(100);sync();
  assert next.surface.pin(10).icon.equals(fallback);
  assert next.caves.pin(10).icon.equals(portrait.icon);
  disable(next);
  Check delayed=new Check();
  delayed.surface.gate=new CountDownLatch(1);enable(delayed);tick();
  for(int i=0;i<100 && delayed.surface.reads.get()==0;i++)Thread.sleep(5);
  assert delayed.surface.reads.get()==1;
  var stopping=CompletableFuture.runAsync(()->disable(delayed));
  Thread.sleep(50);assert !stopping.isDone();
  delayed.surface.gate.countDown();
  stopping.get(3,TimeUnit.SECONDS);
  delayed.surface.invalid=true;
  Check replacement=new Check(); replacement.surface.supplied=null;
  enable(replacement);tick();Thread.sleep(100);sync();
  assert delayed.surface.badReads.get()==0;
  assert replacement.surface.pin(10).icon.equals(fallback);
  replacement.surface.supplied=face;
  if(args.length>0) {
     Thread.sleep(8100);sync();waitFace(replacement.surface,10,fallback);
     assert replacement.surface.pin(10).icon.equals(portrait.icon);
  }
  disable(replacement);
  System.out.println("PASS: "+(args.length>0?"early enable and late skin recovery":"late enable")+", portraits, caching, disabled and reload, multi-dimension, cleanup");
 }
}
