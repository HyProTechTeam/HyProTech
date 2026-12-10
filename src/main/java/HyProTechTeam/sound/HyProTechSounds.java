package HyProTechTeam.sound;

import HyProTechTeam.energy.EnergyNodeComponent;
import HyProTechTeam.machine.MachineComponent;
import com.hypixel.hytale.protocol.SoundCategory;
import com.hypixel.hytale.server.core.asset.common.CommonAsset;
import com.hypixel.hytale.server.core.asset.common.CommonAssetRegistry;
import com.hypixel.hytale.server.core.asset.common.OggVorbisInfoCache;
import com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent;
import com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEventLayer;
import com.hypixel.hytale.server.core.universe.world.SoundUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Resolves machine sound assets and schedules repeated positional playback. */
public final class HyProTechSounds {
    // The master switch currently disables registration and playback for every
    // sound.
    private static final boolean DISABLED = true;
    private static final boolean ONLY_WIND = false;
    public static final String EVENT_WIND_TURBINE = "HyProTech_Wind_Turbine";
    public static final String EVENT_SOLAR_PANEL = "HyProTech_Solar_Panel";
    public static final String EVENT_ELECTRIC_FURNACE = "HyProTech_Electric_Furnace";

    public static final String FILE_WIND_TURBINE = "Sounds/WindTurbine.ogg";
    public static final String FILE_SOLAR_PANEL = "Sounds/SolarPanel.ogg";
    public static final String FILE_ELECTRIC_FURNACE = "Sounds/ElectricFurnace.ogg";

    public static final long DEFAULT_LOOP_MS = 10000L;

    // Asset indexes, durations and registration warnings can be accessed by
    // multiple callers.
    private static final Map<String, Integer> SOUND_INDEX_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Long> LOOP_MS_CACHE = new ConcurrentHashMap<>();
    private static final Set<String> REGISTERED_EVENTS = ConcurrentHashMap.newKeySet();
    private static final Set<String> WARNED_EVENTS = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> OVERRIDE_LOOP_MS = buildLoopOverrides();

    private HyProTechSounds() {
    }

    /**
     * Resolves the enabled default events once the server's sound assets are
     * available.
     */
    public static void registerDefaultsIfMissing() {
        if (DISABLED) {
            return;
        }
        if (!assetsReady()) {
            return;
        }
        if (isEnabledEvent(EVENT_WIND_TURBINE)) {
            resolveSoundIndex(EVENT_WIND_TURBINE, FILE_WIND_TURBINE);
        }
        if (isEnabledEvent(EVENT_SOLAR_PANEL)) {
            resolveSoundIndex(EVENT_SOLAR_PANEL, FILE_SOLAR_PANEL);
        }
        if (isEnabledEvent(EVENT_ELECTRIC_FURNACE)) {
            resolveSoundIndex(EVENT_ELECTRIC_FURNACE, FILE_ELECTRIC_FURNACE);
        }
    }

    /** Requests an interruption by playing the event at zero volume. */
    public static void stopSound(World world, int x, int y, int z, String eventId, String soundFile) {
        if (DISABLED) {
            return;
        }
        if (!isEnabledEvent(eventId)) {
            return;
        }
        playSound(world, x, y, z, eventId, soundFile, 0f, 1f);
    }

    /** Updates the next playback deadline stored on a machine component. */
    public static void tickLoop(
            World world,
            int x,
            int y,
            int z,
            String eventId,
            String soundFile,
            long fallbackMs,
            boolean working,
            MachineComponent machine) {
        if (machine == null) {
            return;
        }
        long next = machine.getNextSoundMs();
        long updated = tickLoopInternal(world, x, y, z, eventId, soundFile, fallbackMs, working, next);
        if (updated != next) {
            machine.setNextSoundMs(updated);
        }
    }

    /** Updates the next playback deadline stored on an energy node. */
    public static void tickLoop(
            World world,
            int x,
            int y,
            int z,
            String eventId,
            String soundFile,
            long fallbackMs,
            boolean working,
            EnergyNodeComponent node) {
        if (node == null) {
            return;
        }
        long next = node.getNextSoundMs();
        long updated = tickLoopInternal(world, x, y, z, eventId, soundFile, fallbackMs, working, next);
        if (updated != next) {
            node.setNextSoundMs(updated);
        }
    }

    /**
     * Plays when work starts or the previous loop expires; resets the deadline when
     * idle.
     */
    private static long tickLoopInternal(
            World world,
            int x,
            int y,
            int z,
            String eventId,
            String soundFile,
            long fallbackMs,
            boolean working,
            long nextSoundMs) {
        if (DISABLED) {
            return 0L;
        }
        if (!isEnabledEvent(eventId)) {
            return 0L;
        }
        if (!working) {
            if (nextSoundMs > 0L) {
                // Try to interrupt any currently playing instance.
                playSound(world, x, y, z, eventId, soundFile, 0f, 1f);
            }
            return 0L;
        }
        // Keep the existing deadline while the current sound is still within its loop
        // interval.
        long now = System.currentTimeMillis();
        if (nextSoundMs > 0L && now < nextSoundMs) {
            return nextSoundMs;
        }
        playSound(world, x, y, z, eventId, soundFile, 1f, 1f);
        long loopMs = resolveLoopMs(soundFile, fallbackMs);
        return now + loopMs;
    }

    /**
     * Resolves the event and schedules 3D playback at the block center on the world
     * thread.
     */
    private static void playSound(
            World world,
            int x,
            int y,
            int z,
            String eventId,
            String soundFile,
            float volume,
            float pitch) {
        if (DISABLED) {
            return;
        }
        if (!isEnabledEvent(eventId)) {
            return;
        }
        if (world == null || eventId == null || eventId.isEmpty()) {
            return;
        }
        int index = resolveSoundIndex(eventId, soundFile);
        if (index <= 0) {
            return;
        }
        world.execute(() -> {
            if (world.getEntityStore() == null) {
                return;
            }
            SoundUtil.playSoundEvent3d(
                    index,
                    SoundCategory.SFX,
                    x + 0.5,
                    y + 0.5,
                    z + 0.5,
                    volume,
                    pitch,
                    world.getEntityStore().getStore());
        });
    }

    /**
     * Reuses valid indexes, attempting fallback registration when the event is
     * missing.
     */
    private static int resolveSoundIndex(String eventId, String soundFile) {
        Integer cached = SOUND_INDEX_CACHE.get(eventId);
        if (cached != null && cached > 0) {
            return cached;
        }
        int index = SoundEvent.getAssetMap().getIndex(eventId);
        if (index <= 0 && soundFile != null && !soundFile.isEmpty() && assetsReady()) {
            registerFallbackSoundEvent(eventId, soundFile);
            index = SoundEvent.getAssetMap().getIndex(eventId);
        }
        if (index > 0) {
            SOUND_INDEX_CACHE.put(eventId, index);
        } else {
            warnMissingEvent(eventId, soundFile, index);
        }
        return index;
    }

    /**
     * Uses a known base-game event as a readiness check for the sound asset map.
     */
    private static boolean assetsReady() {
        int baseIndex = SoundEvent.getAssetMap().getIndex("SFX_Cactus_Large_Hit");
        return baseIndex > 0;
    }

    /** Logs each missing event at most once. */
    private static void warnMissingEvent(String eventId, String soundFile, int index) {
        if (eventId == null || eventId.isEmpty()) {
            return;
        }
        if (!WARNED_EVENTS.add(eventId)) {
            return;
        }
        System.out.println("[HyProTech] Missing sound event '" + eventId
                + "' (index=" + index + ", file=" + soundFile
                + ", assetsReady=" + assetsReady() + ")");
    }

    /**
     * Attempts to create a single-layer event from the supplied file if no asset
     * exists.
     */
    private static void registerFallbackSoundEvent(String eventId, String soundFile) {
        if (!REGISTERED_EVENTS.add(eventId)) {
            return;
        }
        try {
            // TODO(0.7.5): 0.7.5 added a third float to this constructor; 0 keeps the old
            // behaviour.
            SoundEventLayer layer = new SoundEventLayer(
                    1f,
                    0f,
                    0f,
                    false,
                    100,
                    1f,
                    SoundEventLayer.RandomSettings.DEFAULT,
                    new String[] { soundFile },
                    0);
            // TODO(0.7.5): 0.7.5 keeps four floats here (was six); mapped by intent.
            SoundEvent event = new SoundEvent(
                    eventId,
                    1f,
                    1f,
                    1f,
                    1f,
                    1,
                    false,
                    new SoundEventLayer[] { layer });
            SoundEvent.getAssetStore().loadAssets("HyProTech", Collections.singletonList(event));
        } catch (Exception ignored) {
            // Fall back to silent if asset registration fails.
        }
    }

    /**
     * Selects an explicit loop duration, cached Ogg duration, or caller-provided
     * fallback.
     */
    private static long resolveLoopMs(String soundFile, long fallbackMs) {
        if (soundFile == null || soundFile.isEmpty()) {
            return fallbackMs;
        }
        Long override = OVERRIDE_LOOP_MS.get(soundFile);
        if (override != null && override > 0L) {
            return override;
        }
        return LOOP_MS_CACHE.computeIfAbsent(soundFile, file -> {
            try {
                OggVorbisInfoCache.OggVorbisInfo info = OggVorbisInfoCache.get(file);
                if (info != null && info.sampleRate > 0) {
                    byte[] bytes = readSoundBytes(file);
                    long totalSamples = readLastOggGranulePos(bytes);
                    if (totalSamples > 0L) {
                        long ms = (totalSamples * 1000L) / info.sampleRate;
                        return Math.max(250L, ms);
                    }
                }
            } catch (Exception ignored) {
                // InvalidOggFileException or missing asset -> fall back safely.
            }
            return fallbackMs;
        });
    }

    /**
     * Reads raw bytes from CommonAssetRegistry first, falling back to bundled mod
     * resources.
     */
    private static byte[] readSoundBytes(String soundFile) {
        try {
            CommonAsset asset = CommonAssetRegistry.getByName(soundFile);
            if (asset != null) {
                return asset.getBlob().join();
            }
        } catch (Exception ignored) {
        }
        String resourcePath = soundFile.startsWith("/") ? soundFile : "/" + soundFile;
        try (InputStream in = HyProTechSounds.class.getResourceAsStream(resourcePath)) {
            if (in != null) {
                return in.readAllBytes();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Reads the granule position (total sample count) from the final OggS page. */
    private static long readLastOggGranulePos(byte[] data) {
        if (data == null || data.length < 14) {
            return 0L;
        }
        for (int i = data.length - 14; i >= 0; i--) {
            if (data[i] == 'O' && data[i + 1] == 'g'
                    && data[i + 2] == 'g' && data[i + 3] == 'S') {
                long granulePos = 0L;
                for (int b = 0; b < 8; b++) {
                    granulePos |= ((long) (data[i + 6 + b] & 0xFF)) << (b * 8);
                }
                if (granulePos > 0L) {
                    return granulePos;
                }
            }
        }
        return 0L;
    }

    /** Defines explicit loop intervals for the bundled machine sounds. */
    private static Map<String, Long> buildLoopOverrides() {
        Map<String, Long> overrides = new HashMap<>();
        overrides.put(FILE_ELECTRIC_FURNACE, 49500L);
        overrides.put(FILE_SOLAR_PANEL, 10000L);
        overrides.put(FILE_WIND_TURBINE, 9000L);
        return overrides;
    }

    /** Applies the optional wind-only filter after rejecting an empty event ID. */
    private static boolean isEnabledEvent(String eventId) {
        if (eventId == null || eventId.isEmpty()) {
            return false;
        }
        if (!ONLY_WIND) {
            return true;
        }
        return EVENT_WIND_TURBINE.equals(eventId);
    }
}