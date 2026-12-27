package dev.sepi.earthdiorama;

import dev.diorama.data.ChunkSnapshot;
import dev.diorama.render.MapLevel;
import io.earthplatform.minecraft.cubic.Cube;
import io.earthplatform.minecraft.cubic.CubeKey;
import io.earthplatform.minecraft.cubic.Cubic;
import io.earthplatform.minecraft.cubic.client.ClientCubeWorld;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;

/** Client-thread bridge feeding Earth Platform cube columns into Diorama's MapLevel. */
public final class EarthDioramaBridge {
    private static final long DELAY_NANOS = 100_000_000L;
    private static final long TICK_BUDGET_NANOS = 5_000_000L;
    private static final int MAX_PER_TICK = 6;
    /** Horizontal radius in chunks around the player that gets live snapshots. */
    private static final int RADIUS = 16;

    private static final Map<Long, Long> DIRTY = new ConcurrentHashMap<>();
    private static ClientLevel dirtyLevel;
    private static int ticks;
    private static boolean reportedError;
    private static boolean staleGpuMarkChecked;

    private EarthDioramaBridge() {
    }

    /**
     * A game killed during first GPU bakes (for example while the old carrier-chunk bug froze the
     * map) leaves a starting marker that makes Diorama disable GPU baking permanently on this card.
     * Drop that stale marker before Diorama reads it, but leave live sessions and saved failures alone.
     */
    public static synchronized void clearStaleGpuMark() {
        if (staleGpuMarkChecked) {
            return;
        }
        staleGpuMarkChecked = true;
        try {
            Class<?> recordClass = Class.forName("dev.diorama.render.gpu.GpuBakeRecord");
            java.lang.reflect.Method load = recordClass.getDeclaredMethod("load");
            load.setAccessible(true);
            Object record = load.invoke(null);
            java.lang.reflect.Field starting = recordClass.getDeclaredField("starting");
            java.lang.reflect.Field process = recordClass.getDeclaredField("startingProcess");
            java.lang.reflect.Field startingMod = recordClass.getDeclaredField("startingMod");
            starting.setAccessible(true);
            process.setAccessible(true);
            startingMod.setAccessible(true);
            Object mark = starting.get(record);
            long pid = process.getLong(record);
            if (mark == null || pid == ProcessHandle.current().pid()
                    || ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) {
                return;
            }
            starting.set(record, null);
            startingMod.set(record, null);
            process.setLong(record, 0L);
            java.lang.reflect.Method save = recordClass.getDeclaredMethod("save");
            save.setAccessible(true);
            save.invoke(record);
            EarthDioramaCompatMod.LOGGER.info("Cleared stale Diorama GPU bake marker from process {}", pid);
        } catch (Throwable t) {
            EarthDioramaCompatMod.LOGGER.debug("Could not check Diorama GPU bake marker", t);
        }
    }

    public static void columnChanged(ClientLevel level, int cx, int cz) {
        if (!Cubic.isCubic(level.dimension())) {
            return;
        }
        if (dirtyLevel != level) {
            DIRTY.clear();
            dirtyLevel = level;
        }
        long key = ChunkSnapshot.key(cx, cz);
        long due = System.nanoTime() + DELAY_NANOS;
        DIRTY.merge(key, due, Math::min);
    }

    public static void leave() {
        DIRTY.clear();
        dirtyLevel = null;
        ticks = 0;
    }

    public static void tick(ClientLevel level, MapLevel map) {
        if (!Cubic.isCubic(level.dimension())) {
            return;
        }
        ClientCubeWorld world = ClientCubeWorld.current();
        if (world == null || !world.isOwnerThread() || world.client() != level) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        if (dirtyLevel != level) {
            DIRTY.clear();
            dirtyLevel = level;
        }
        int pcx = player.chunkPosition().x;
        int pcz = player.chunkPosition().z;

        if (++ticks % 20 == 0) {
            for (Cube cube : world.cubes()) {
                if (Math.abs(cube.x - pcx) > RADIUS || Math.abs(cube.z - pcz) > RADIUS) {
                    continue;
                }
                if (map.worldChunk(cube.x, cube.z) == null) {
                    DIRTY.putIfAbsent(ChunkSnapshot.key(cube.x, cube.z), 0L);
                }
            }
        }

        long now = System.nanoTime();
        long deadline = now + TICK_BUDGET_NANOS;
        int built = 0;
        Iterator<Map.Entry<Long, Long>> it = DIRTY.entrySet().iterator();
        while (it.hasNext() && built < MAX_PER_TICK && System.nanoTime() < deadline) {
            Map.Entry<Long, Long> entry = it.next();
            long key = entry.getKey();
            int cx = (int) (key >> 32);
            int cz = (int) key;
            if (Math.abs(cx - pcx) > RADIUS + 4 || Math.abs(cz - pcz) > RADIUS + 4) {
                it.remove();
                continue;
            }
            if (entry.getValue() > now) {
                continue;
            }
            it.remove();
            try {
                ChunkSnapshot snapshot = EarthSnapshotFactory.build(level, world, cx, cz, map.minY() >> 4,
                        (map.maxY() - map.minY()) >> 4);
                if (snapshot != null) {
                    map.put(snapshot, null, pcx, pcz);
                    built++;
                }
            } catch (Throwable t) {
                if (!reportedError) {
                    reportedError = true;
                    EarthDioramaCompatMod.LOGGER.error("Failed to snapshot Earth column {},{}", cx, cz, t);
                }
            }
        }
    }
}
