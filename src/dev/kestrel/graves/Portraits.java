package dev.kestrel.graves;

import de.bluecolored.bluemap.api.BlueMapMap;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

/** Lifetime is one BlueMap session. Only the server thread edits the cache. */
final class Portraits implements AutoCloseable {
    private static final System.Logger LOG=System.getLogger("KestrelGraveMap");
    private static final int MAX_BYTES=256*1024;
    private static final String DEFAULT=defaultIcon();
    private final ExecutorService worker=Executors.newSingleThreadExecutor(job -> {
        Thread t=new Thread(job,"Kestrel-Grave-Portraits");
        t.setDaemon(true);
        return t;
    });
    private final Object storageLock=new Object();
    private volatile boolean closed;
    private final Map<Key,Entry> cache=new HashMap<>();
    private record Key(String map,UUID player) {}
    private static final class Entry {
        Future<String> task;
        String icon=DEFAULT;
        long expires;
        boolean used;
        int misses;
    }

    private static String defaultIcon() {
        try { return Headstone.icon(null); }
        catch(IOException | RuntimeException | LinkageError e) {
            LOG.log(System.Logger.Level.WARNING,"No PNG support. Using the standard BlueMap pin.",e);
            return null;
        }
    }

    String get(BlueMapMap map,UUID player) {
        if(player==null || DEFAULT==null) return DEFAULT;
        var key=new Key(map.getId(),player);
        var entry=cache.computeIfAbsent(key,k->new Entry());
        if (entry.used) return entry.icon;
        entry.used=true;
        long now=System.nanoTime();
        if(entry.task!=null && entry.task.isDone()) {
            try {
                String loaded=entry.task.get();
                entry.icon=loaded==null ? DEFAULT : loaded;
                entry.misses=loaded==null ? entry.misses+1 : 0;
            } catch(InterruptedException e) {
                Thread.currentThread().interrupt();
                return entry.icon;
            } catch(ExecutionException e) {
                if(entry.misses++==0)
                    LOG.log(System.Logger.Level.WARNING,"Could not load a grave portrait. Will retry.",e.getCause());
            }
            entry.task=null;
            // Heads can become available shortly after a player joins.
            int seconds=entry.misses==0 ? 300 : (entry.misses<4 ? 8 : 60);
            entry.expires=now+TimeUnit.SECONDS.toNanos(seconds);
        }
        if(entry.task==null && (entry.expires==0 || now-entry.expires>=0))
            entry.task=worker.submit(()->load(map,player));
        return entry.icon;
    }

    private String load(BlueMapMap map,UUID player) throws IOException {
        byte[] bytes;
        // Hold this lock only during storage access. Ticks never wait on it.
        synchronized(storageLock) {
            if(closed) return null;
            var input=map.getAssetStorage().readAsset("playerheads/"+player+".png");
            if(input.isEmpty()) return null;
            try(var in=input.get()) { bytes=in.readNBytes(MAX_BYTES+1); }
        }
        if(closed || bytes.length==0 || bytes.length>MAX_BYTES) return null;
        return Headstone.icon(bytes);
    }

    void endPass() {
        cache.values().removeIf(entry -> {
            boolean expired=!entry.used;
            entry.used=false;
            if(expired && entry.task!=null) entry.task.cancel(false);
            return expired;
        });
    }

    @Override public void close() {
        closed=true;
        for(var e:cache.values()) if(e.task!=null) e.task.cancel(false);
        worker.shutdown();
        synchronized(storageLock) { /* finish current read before BlueMap unloads */ }
        cache.clear();
    }
}
