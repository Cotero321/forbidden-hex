package com.example.akaishi.forbidden.boss.agaitolos;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public final class AgaitolosSaveProtection {
    static final String TAG = "AgaitolosProtectedHealth";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<MinecraftServer, SecretKeySpec> KEYS = new WeakHashMap<>();

    public static synchronized void clearServerState() {
        KEYS.clear();
    }
    private static final byte VERSION = 2;
    private static final int KEY_BYTES = 32;
    private static final int NONCE_BYTES = 12;
    private static final int AUTH_TAG_BITS = 128;
    private static final int LEGACY_STATE_BYTES = Float.BYTES + Long.BYTES + Short.BYTES;
    private static final int STATE_BYTES = Long.BYTES + LEGACY_STATE_BYTES + 2 * Byte.BYTES + Short.BYTES;
    private static final int ENVELOPE_BYTES = 1 + NONCE_BYTES + STATE_BYTES + AUTH_TAG_BITS / Byte.SIZE;

    private AgaitolosSaveProtection() { }

    static void seal(AgaitolosEntity boss, CompoundTag tag) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        try {
            State previous = readSnapshot(boss, level);
            long revision = Math.addExact(Math.max(boss.protectedSaveRevision,
                    previous == null ? 0 : previous.revision()), 1);
            byte[] nonce = randomBytes(NONCE_BYTES);
            Cipher cipher = cipher(Cipher.ENCRYPT_MODE, key(level.getServer()), nonce, boss.getUUID(), VERSION);
            float health = boss.getHealth();
            ByteBuffer state = ByteBuffer.allocate(STATE_BYTES);
            state.putLong(revision).putFloat(health).putLong(boss.lastHurtGameTime)
                    .putShort((short) (health > 0 ? 0 : Math.min(boss.deathTime, AgaitolosEntity.DEATH_TICKS)))
                    .put((byte) boss.getPhase().combatOrdinal()).put((byte) (boss.initialRespawnDone ? 1 : 0))
                    .putShort((short) Math.max(0, Math.min(boss.respawnTicks, AgaitolosPhaseMachine.RESPAWN_DURATION_TICKS)));
            byte[] envelope = ByteBuffer.allocate(ENVELOPE_BYTES)
                    .put(VERSION).put(nonce).put(cipher.doFinal(state.array())).array();
            // Commit the independent checkpoint first. A stale or interrupted entity save can then recover it.
            writeSnapshot(snapshotPath(level, boss.getUUID()), envelope);
            boss.protectedSaveRevision = revision;
            tag.putByteArray(TAG, envelope);
            tag.remove("Health");
            tag.remove("DeathTime");
            tag.remove(AgaitolosNbtCodec.LAST_HIT);
        } catch (IOException | GeneralSecurityException exception) {
            LOGGER.error("Could not encrypt Agaitolos health for {}; retained health for this save",
                    boss.getUUID(), exception);
        }
    }

    /** Returns false only for a save with the legacy plaintext format. */
    static boolean restore(AgaitolosEntity boss, CompoundTag tag) {
        if (!(boss.level() instanceof ServerLevel level)) return false;
        State snapshot = readSnapshot(boss, level);
        if (!tag.contains(TAG) && snapshot == null) return false;
        try {
            State state = decode(boss, level, tag.getByteArray(TAG));
            if (snapshot != null && snapshot.revision() >= state.revision()) state = snapshot;
            apply(boss, state);
        } catch (IOException | GeneralSecurityException exception) {
            LOGGER.warn("Agaitolos health verification failed for {}; checkpoint available: {}",
                    boss.getUUID(), snapshot != null, exception);
            if (snapshot != null) apply(boss, snapshot);
            else {
                boss.setEncounterHealth(boss.getMaxHealth());
                boss.lastHurtGameTime = boss.level().getGameTime();
                boss.deathTime = 0;
            }
        }
        return true;
    }

    private record State(long revision, float health, long lastHit, short deathTime,
                         int phase, boolean initialRespawnDone, int respawnTicks) { }

    private static void apply(AgaitolosEntity boss, State state) {
        boss.protectedSaveRevision = state.revision();
        boss.setEncounterHealth(state.health());
        boss.lastHurtGameTime = AgaitolosNbtCodec.clampLastHit(boss, state.lastHit());
        boss.deathTime = state.health() == 0 ? state.deathTime() : 0;
        if (state.phase() >= 1) {
            boss.setPhase(AgaitolosPhase.byCombatOrdinal(state.phase()));
            boss.initialRespawnDone = state.initialRespawnDone();
            boss.respawnTicks = state.respawnTicks();
            boss.setRespawning(boss.respawnTicks > 0);
        }
        if (state.health() == 0) {
            boss.initialRespawnDone = true;
            boss.respawnTicks = 0;
            boss.setRespawning(false);
        }
    }

    private static State decode(AgaitolosEntity boss, ServerLevel level, byte[] envelope)
            throws IOException, GeneralSecurityException {
        if (envelope.length < 1) throw new GeneralSecurityException("Missing health envelope");
        byte version = envelope[0];
        int size = version == 1 ? 1 + NONCE_BYTES + LEGACY_STATE_BYTES + AUTH_TAG_BITS / Byte.SIZE : ENVELOPE_BYTES;
        if ((version != 1 && version != VERSION) || envelope.length != size) {
            throw new GeneralSecurityException("Invalid health envelope version or length");
        }
        byte[] nonce = java.util.Arrays.copyOfRange(envelope, 1, 1 + NONCE_BYTES);
        Cipher cipher = cipher(Cipher.DECRYPT_MODE, key(level.getServer()), nonce, boss.getUUID(), version);
        ByteBuffer data = ByteBuffer.wrap(cipher.doFinal(envelope, 1 + NONCE_BYTES,
                envelope.length - 1 - NONCE_BYTES));
        long revision = version == 1 ? 0 : data.getLong();
        float health = data.getFloat();
        long lastHit = data.getLong();
        short deathTime = data.getShort();
        State state = version == 1 ? new State(revision, health, lastHit, deathTime, -1, false, 0)
                : new State(revision, health, lastHit, deathTime, data.get(), data.get() != 0, data.getShort());
        if (state.revision() < 0 || !Float.isFinite(state.health()) || state.health() < 0
                || state.health() > boss.getMaxHealth() || state.deathTime() < 0
                || state.deathTime() > AgaitolosEntity.DEATH_TICKS
                || (version == VERSION && (state.phase() < 1 || state.phase() > 3
                || state.respawnTicks() < 0 || state.respawnTicks() > AgaitolosPhaseMachine.RESPAWN_DURATION_TICKS))) {
            throw new GeneralSecurityException("Invalid health state");
        }
        return state;
    }

    private static State readSnapshot(AgaitolosEntity boss, ServerLevel level) {
        Path path = snapshotPath(level, boss.getUUID());
        if (Files.notExists(path)) return null;
        try {
            if (Files.size(path) != ENVELOPE_BYTES) throw new IOException("Invalid checkpoint length");
            return decode(boss, level, Files.readAllBytes(path));
        } catch (IOException | GeneralSecurityException exception) {
            LOGGER.warn("Could not read Agaitolos health checkpoint for {}", boss.getUUID(), exception);
            return null;
        }
    }

    private static Path snapshotPath(ServerLevel level, UUID queen) {
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve("data")
                .resolve("forbidden_hex_queen_health").resolve(queen + ".bin");
    }

    private static void writeSnapshot(Path path, byte[] envelope) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(path.getParent(), ".queen-health-", ".tmp");
        try {
            Files.write(temporary, envelope);
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static Cipher cipher(int mode, SecretKeySpec key, byte[] nonce, UUID queen, byte version) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(AUTH_TAG_BITS, nonce));
        cipher.updateAAD(ByteBuffer.allocate(1 + 2 * Long.BYTES)
                .put(version).putLong(queen.getMostSignificantBits()).putLong(queen.getLeastSignificantBits()).array());
        return cipher;
    }

    private static synchronized SecretKeySpec key(MinecraftServer server) throws IOException {
        SecretKeySpec cached = KEYS.get(server);
        if (cached != null) return cached;
        Path path = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("forbidden_hex_queen_health.key");
        if (Files.notExists(path)) createKey(path);
        byte[] bytes = Files.readAllBytes(path);
        if (bytes.length != KEY_BYTES) throw new IOException("Invalid Agaitolos world key length");
        SecretKeySpec key = new SecretKeySpec(bytes, "AES");
        KEYS.put(server, key);
        return key;
    }

    private static void createKey(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(path.getParent(), ".queen-health-", ".key");
        try {
            Files.write(temporary, randomBytes(KEY_BYTES));
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, path);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static byte[] randomBytes(int size) {
        byte[] bytes = new byte[size];
        RANDOM.nextBytes(bytes);
        return bytes;
    }
}
