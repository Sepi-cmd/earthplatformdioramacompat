package dev.sepi.earthdiorama;

import dev.diorama.Facing;
import dev.diorama.data.ChunkSnapshot;
import io.earthplatform.minecraft.cubic.Cube;
import io.earthplatform.minecraft.cubic.CubeKey;
import io.earthplatform.minecraft.cubic.CubeWorld;
import io.earthplatform.minecraft.cubic.client.ClientCubeWorld;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import org.jetbrains.annotations.Nullable;
import sun.misc.Unsafe;

/** Builds Diorama's ChunkSnapshot directly from Earth Platform client cubes. */
final class EarthSnapshotFactory {
    private static final Unsafe UNSAFE;
    private static final long OFF_CHUNK_X, OFF_CHUNK_Z, OFF_MIN_SECTION_Y, OFF_MIXED, OFF_BODY, OFF_PACK,
            OFF_UNPACKED, OFF_PACKING, OFF_UNIFORM, OFF_HAS_SKY_LIGHT, OFF_BIOMES, OFF_SURFACE,
            OFF_BIOME_ZOOM_SEED, OFF_BLEND_RADIUS, OFF_FALLBACK_BIOME, OFF_TINTS, OFF_MAX_Y, OFF_FLOOR_Y,
            OFF_COPYCATS, OFF_FACING, OFF_BASE, OFF_VIEWS, OFF_OWN_TINTS, OFF_BLOCKS_TOKEN, OFF_BAKE_DATA,
            OFF_REPLACED;
    private static final Constructor<?> BODY_CTOR;
    private static final MethodHandle SECTIONS_PACKED;
    private static final Field RENDERER_LIGHT;
    private static final Method LIGHT_GET;

    static {
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            UNSAFE = (Unsafe) f.get(null);
            OFF_CHUNK_X = offset("chunkX");
            OFF_CHUNK_Z = offset("chunkZ");
            OFF_MIN_SECTION_Y = offset("minSectionY");
            OFF_MIXED = offset("mixed");
            OFF_BODY = offset("body");
            OFF_PACK = offset("pack");
            OFF_UNPACKED = offset("unpacked");
            OFF_PACKING = offset("packing");
            OFF_UNIFORM = offset("uniform");
            OFF_HAS_SKY_LIGHT = offset("hasSkyLight");
            OFF_BIOMES = offset("biomes");
            OFF_SURFACE = offset("surface");
            OFF_BIOME_ZOOM_SEED = offset("biomeZoomSeed");
            OFF_BLEND_RADIUS = offset("blendRadius");
            OFF_FALLBACK_BIOME = offset("fallbackBiome");
            OFF_TINTS = offset("tints");
            OFF_MAX_Y = offset("maxY");
            OFF_FLOOR_Y = offset("floorY");
            OFF_COPYCATS = offset("copycats");
            OFF_FACING = offset("facing");
            OFF_BASE = offset("base");
            OFF_VIEWS = offset("views");
            OFF_OWN_TINTS = offset("ownTints");
            OFF_BLOCKS_TOKEN = offset("blocksToken");
            OFF_BAKE_DATA = offset("bakeData");
            OFF_REPLACED = offset("replaced");

            Class<?> body = Class.forName("dev.diorama.data.ChunkSnapshot$Body");
            BODY_CTOR = body.getDeclaredConstructor(ChunkSnapshot.Blocks[].class, DataLayer[].class,
                    DataLayer[].class, Class.forName("dev.diorama.data.ChunkSnapshot$Tints"));
            BODY_CTOR.setAccessible(true);

            Class<?> sections = Class.forName("dev.diorama.data.Sections");
            Method packed = sections.getDeclaredMethod("packed", PalettedContainer.class);
            packed.setAccessible(true);
            SECTIONS_PACKED = MethodHandles.lookup().unreflect(packed);

            Class<?> rendererClass = Class.forName("io.earthplatform.minecraft.cubic.client.CubeRenderer");
            RENDERER_LIGHT = rendererClass.getDeclaredField("light");
            RENDERER_LIGHT.setAccessible(true);
            Class<?> tableClass = Class.forName("io.earthplatform.minecraft.cubic.client.CubeLightTable");
            LIGHT_GET = tableClass.getDeclaredMethod("get", long.class);
            LIGHT_GET.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private EarthSnapshotFactory() {
    }

    private static long offset(String name) throws NoSuchFieldException {
        return UNSAFE.objectFieldOffset(ChunkSnapshot.class.getDeclaredField(name));
    }

    @SuppressWarnings("unchecked")
    static @Nullable ChunkSnapshot build(ClientLevel level, ClientCubeWorld world, int cx, int cz,
                                         int minSectionY, int sectionCount) {
        int[] tops = world.columnTops(cx, cz);
        if (tops == null || tops.length != 256) {
            return null;
        }
        int surface = 0;
        int lowest = Integer.MAX_VALUE;
        boolean any = false;
        for (int top : tops) {
            int height = top + 1;
            if (height > surface) {
                surface = height;
            }
            if (height < lowest) {
                lowest = height;
            }
            if (top > CubeWorld.MIN_Y - 1) {
                any = true;
            }
        }
        int maxY = (minSectionY + sectionCount) << 4;
        int minY = minSectionY << 4;
        if (!any || surface < minY || surface >= maxY) {
            return null;
        }
        // Require the column's top cube to be loaded, like Earth's own map compat does.
        if (world.cube(CubeKey.pack(cx, Math.floorDiv(surface - 1, 16), cz)) == null) {
            return null;
        }

        boolean hasSkyLight = level.dimensionType().hasSkyLight();
        BlockState[] uniform = new BlockState[sectionCount];
        PalettedContainer<BlockState>[] ownStates = new PalettedContainer[sectionCount];
        DataLayer[] blockLight = new DataLayer[sectionCount];
        DataLayer[] skyLight = new DataLayer[sectionCount];
        Object lightTable = null;
        try {
            lightTable = RENDERER_LIGHT.get(world.renderer());
        } catch (ReflectiveOperationException ignored) {
        }

        for (int i = 0; i < sectionCount; i++) {
            int cubeY = minSectionY + i;
            Cube cube = world.cube(CubeKey.pack(cx, cubeY, cz));
            if (cube != null && !cube.section.hasOnlyAir()) {
                PalettedContainer<BlockState> states = cube.section.getStates();
                BlockState first = states.get(0, 0, 0);
                if (states.maybeHas(s -> !s.equals(first))) {
                    ownStates[i] = states.copy();
                } else {
                    uniform[i] = first;
                }
                byte[] light = cachedLight(lightTable, cube.key);
                if (light != null) {
                    blockLight[i] = nibbleLayer(light, false);
                    skyLight[i] = nibbleLayer(light, true);
                }
            }
            if (skyLight[i] == null && hasSkyLight) {
                skyLight[i] = fallbackSkyLight(tops, cubeY << 4);
            }
        }

        boolean[] mixed = new boolean[sectionCount];
        ChunkSnapshot.Blocks[] blocks = new ChunkSnapshot.Blocks[sectionCount];
        for (int i = 0; i < sectionCount; i++) {
            if (ownStates[i] != null) {
                mixed[i] = true;
                blocks[i] = new EarthBlocks(ownStates[i]);
            }
        }

        PalettedContainerRO<Holder<Biome>>[][] biomes = new PalettedContainerRO[9][];
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                PalettedContainerRO<Holder<Biome>>[] column = new PalettedContainerRO[sectionCount];
                boolean anyBiome = false;
                for (int i = 0; i < sectionCount; i++) {
                    Cube cube = world.cube(CubeKey.pack(cx + dx, minSectionY + i, cz + dz));
                    if (cube != null) {
                        column[i] = cube.section.getBiomes();
                        anyBiome = true;
                    }
                }
                if (anyBiome) {
                    biomes[(dx + 1) * 3 + dz + 1] = column;
                }
            }
        }

        int[] surfaceArray = new int[256];
        for (int i = 0; i < 256; i++) {
            surfaceArray[i] = tops[i] + 1;
        }
        int floor = Math.max(minY, lowest);
        int floorY = floor > 320 ? minY : floor - 24;

        Object body;
        try {
            body = BODY_CTOR.newInstance(blocks, blockLight, skyLight, null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }

        ChunkSnapshot snapshot;
        try {
            snapshot = (ChunkSnapshot) UNSAFE.allocateInstance(ChunkSnapshot.class);
        } catch (InstantiationException e) {
            throw new IllegalStateException(e);
        }
        UNSAFE.putInt(snapshot, OFF_CHUNK_X, cx);
        UNSAFE.putInt(snapshot, OFF_CHUNK_Z, cz);
        UNSAFE.putInt(snapshot, OFF_MIN_SECTION_Y, minSectionY);
        UNSAFE.putObject(snapshot, OFF_MIXED, mixed);
        UNSAFE.putObject(snapshot, OFF_BODY, body);
        UNSAFE.putObject(snapshot, OFF_PACK, null);
        UNSAFE.putObject(snapshot, OFF_UNPACKED, null);
        UNSAFE.putObject(snapshot, OFF_PACKING, new AtomicBoolean(false));
        UNSAFE.putObject(snapshot, OFF_UNIFORM, uniform);
        UNSAFE.putBoolean(snapshot, OFF_HAS_SKY_LIGHT, hasSkyLight);
        UNSAFE.putObject(snapshot, OFF_BIOMES, biomes);
        UNSAFE.putObject(snapshot, OFF_SURFACE, surfaceArray);
        UNSAFE.putLong(snapshot, OFF_BIOME_ZOOM_SEED, zoomSeed(level));
        UNSAFE.putInt(snapshot, OFF_BLEND_RADIUS,
                Minecraft.getInstance().options.biomeBlendRadius().get());
        UNSAFE.putObject(snapshot, OFF_FALLBACK_BIOME,
                level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));
        UNSAFE.putObject(snapshot, OFF_TINTS, null);
        UNSAFE.putInt(snapshot, OFF_MAX_Y, surface);
        UNSAFE.putInt(snapshot, OFF_FLOOR_Y, floorY);
        UNSAFE.putObject(snapshot, OFF_COPYCATS, null);
        UNSAFE.putObject(snapshot, OFF_FACING, Facing.NORTH);
        UNSAFE.putObject(snapshot, OFF_BASE, null);
        UNSAFE.putObject(snapshot, OFF_VIEWS, new ChunkSnapshot[4]);
        UNSAFE.putObject(snapshot, OFF_OWN_TINTS, null);
        UNSAFE.putObject(snapshot, OFF_BLOCKS_TOKEN, new Object());
        UNSAFE.putObject(snapshot, OFF_BAKE_DATA, new AtomicReference<>());
        UNSAFE.putObject(snapshot, OFF_REPLACED, null);
        return snapshot;
    }

    private static @Nullable byte[] cachedLight(@Nullable Object table, long key) {
        if (table == null) {
            return null;
        }
        try {
            return (byte[]) LIGHT_GET.invoke(table, key);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static DataLayer nibbleLayer(byte[] light, boolean sky) {
        byte[] data = new byte[2048];
        for (int i = 0; i < 4096; i++) {
            int v = light[i] & 0xFF;
            int value = sky ? v >>> 4 : v & 15;
            data[i >> 1] |= (byte) (value << ((i & 1) << 2));
        }
        return new DataLayer(data);
    }

    /** Light from the sky above the column top, dark below it. Used until Earth's light table is ready. */
    private static DataLayer fallbackSkyLight(int[] tops, int cubeMinY) {
        byte[] data = new byte[2048];
        boolean any = false;
        for (int y = 0; y < 16; y++) {
            int wy = cubeMinY + y;
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (wy > tops[(z << 4) | x]) {
                        int i = (y << 8) | (z << 4) | x;
                        data[i >> 1] |= (byte) (15 << ((i & 1) << 2));
                        any = true;
                    }
                }
            }
        }
        return any ? new DataLayer(data) : null;
    }

    private static long zoomSeed(ClientLevel level) {
        try {
            Field f = level.getBiomeManager().getClass().getDeclaredField("biomeZoomSeed");
            f.setAccessible(true);
            return f.getLong(level.getBiomeManager());
        } catch (Throwable ignored) {
            try {
                Field f = Class.forName("net.minecraft.world.level.biome.BiomeManager")
                        .getDeclaredField("biomeZoomSeed");
                f.setAccessible(true);
                return f.getLong(level.getBiomeManager());
            } catch (Throwable ignored2) {
                return 0L;
            }
        }
    }

    static final class EarthBlocks implements ChunkSnapshot.Blocks {
        private final PalettedContainer<BlockState> states;

        EarthBlocks(PalettedContainer<BlockState> states) {
            this.states = states;
        }

        @Override
        public BlockState get(int x, int y, int z) {
            return this.states.get(x, y, z);
        }

        @Override
        public boolean maybeHas(java.util.function.Predicate<BlockState> predicate) {
            return this.states.maybeHas(predicate);
        }

        @Override
        public ChunkSnapshot.@Nullable Packed packed() {
            try {
                return (ChunkSnapshot.Packed) SECTIONS_PACKED.invokeExact(this.states);
            } catch (Throwable t) {
                return null;
            }
        }
    }
}
