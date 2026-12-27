package dev.kestrel.graves;

import com.flowpowered.math.vector.Vector3d;
import de.bluecolored.bluemap.api.BlueMapAPI;
import de.bluecolored.bluemap.api.markers.MarkerSet;
import de.bluecolored.bluemap.api.markers.POIMarker;
import eu.pb4.graves.GravesApi;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import java.util.*;

public final class GraveMap implements ModInitializer {
    private static final String KEY = "kestrel-active-graves";
    private static final System.Logger LOG = System.getLogger("KestrelGraveMap");
    private record Pin(long id, String owner, int x, int y, int z) {
        POIMarker marker() {
            String label = owner + " · Grave #" + id;
            var pin = new POIMarker(label, new Vector3d(x + 0.5, y + 1.0, z + 0.5));
            pin.setDetail("<strong>" + label + "</strong><br>X " + x + " &nbsp; Y " + y + " &nbsp; Z " + z);
            return pin;
        }
    }

    private record Layer(Map<Long, Pin> pins, MarkerSet set) {}
    private final Map<String, Layer> layers = new HashMap<>();
    private int delay;
    private boolean ready;
    private boolean disabled;
    private Set<String> missing = Set.of();

    @Override public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> tick());
        LOG.log(System.Logger.Level.INFO, "[Kestrel Grave Map] Waiting for BlueMap. Active graves will be visible to all map viewers.");
    }

    private void tick() {
        if (disabled || --delay > 0) return;
        delay = 40;
        try {
            var api = BlueMapAPI.getInstance().orElse(null);
            if (api == null) {
                layers.clear();
                ready = false;
                return;
            }
            sync(api);
            if (!ready) {
                LOG.log(System.Logger.Level.INFO, "[Kestrel Grave Map] Active graves layer ready.");
                ready = true;
            }
        } catch (LinkageError incompatible) {
            disabled = true;
            LOG.log(System.Logger.Level.ERROR, "[Kestrel Grave Map] Incompatible API, stopping marker updates.", incompatible);
        } catch (RuntimeException transientFailure) {
            delay = 600;
            LOG.log(System.Logger.Level.WARNING, "[Kestrel Grave Map] Could not sync. Retrying in 600 ticks.", transientFailure);
        }
    }

    // Only read grave objects on the server thread. Publish complete, immutable snapshots.
    private void sync(BlueMapAPI api) {
        var dimensions = new HashMap<String, Map<Long, Pin>>();
        for (var grave : GravesApi.getAllGraves()) {
            if (grave.isRemoved() || grave.isEmpty()) continue;
            var loc = grave.getLocation();
            if (loc == null) continue;
            String name = grave.getProfile().name();
            if (name == null || name.isBlank()) name = "Player";
            name = name.replaceAll("[^a-zA-Z0-9_ .-]", "_");
            var pin = new Pin(grave.getId(), name, loc.x(), loc.y(), loc.z());
            dimensions.computeIfAbsent(loc.world().toString(), k -> new HashMap<>()).put(pin.id(), pin);
        }
        var perMap = new HashMap<String, Map<Long, Pin>>();
        var unmapped = new TreeSet<String>();
        dimensions.forEach((dimension, pins) -> {
            var world = api.getWorld(dimension).orElse(null);
            if (world == null || world.getMaps().isEmpty()) {
                unmapped.add(dimension);
                return;
            }
            for (var map : world.getMaps())
                perMap.computeIfAbsent(map.getId(), k -> new HashMap<>()).putAll(pins);
        });
        if (!unmapped.equals(missing)) {
            missing = Set.copyOf(unmapped);
            if (!missing.isEmpty()) LOG.log(System.Logger.Level.WARNING,
                "[Kestrel Grave Map] No BlueMap map for " + unmapped);
        }

        Set<String> active = new HashSet<>();
        for (var map : api.getMaps()) {
            String id = map.getId();
            active.add(id);
            var pins = perMap.getOrDefault(id, Map.of());
            var prev = layers.get(id);
            var sets = map.getMarkerSets();
            if (prev != null && prev.pins().equals(pins) && prev.set() == sets.get(KEY)) continue;
            MarkerSet set = new MarkerSet("Active graves", true, false);
            pins.forEach((key, pin) -> set.getMarkers().put("grave-" + key, pin.marker()));
            sets.put(KEY, set);
            layers.put(id, new Layer(Map.copyOf(pins), set));
        }
        layers.keySet().retainAll(active);
    }
}
