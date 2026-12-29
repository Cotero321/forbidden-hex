package com.example.akaishi.forbidden.engine;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/**
 * 双轨引擎声明表的原子快照容器（纯公共代码，零客户端引用）：
 * <ul>
 *   <li>类初始化期即经 {@link StartupTable} 严格解码内置 JSON，保证离线门禁零降级；</li>
 *   <li>运行期热路径仅一次 {@code volatile} 读（零锁零分配）；</li>
 *   <li>{@code /reload} 或 S2C 同步在后台解码与校验全部通过后原子切换，失败绝不污染既有快照；</li>
 *   <li>停服 / 客户端断线时统一 {@link #resetToBuiltin()} 回退内置基线，防止跨存档/跨服串味。</li>
 * </ul>
 */
public final class ReloadableEngineTable<S> {
    public enum SyncMode { SERVER_ONLY, SERVER_AND_CLIENT }

    public enum Source { BUILTIN, DATAPACK, SYNCED }

    public record Meta(String id, String file, SyncMode syncMode, Source source,
                       int entryCount, String sha256, long revision) {
        public String shortHash() {
            return sha256.length() > 8 ? sha256.substring(0, 8) : sha256;
        }
    }

    private record State<S>(S value, byte[] overrideBytes, String hash, Source source, long revision) {}

    private final String id;
    private final String file;
    private final SyncMode syncMode;
    private final boolean openCount;
    private final S builtin;
    private final String builtinHash;
    private final BiFunction<byte[], Boolean, S> decoder;
    private final ToIntFunction<S> entryCounter;
    private final Consumer<S> onApply;
    private volatile State<S> state;

    ReloadableEngineTable(String id, String file, SyncMode syncMode, boolean openCount,
                          BiFunction<byte[], Boolean, S> decoder,
                          ToIntFunction<S> entryCounter,
                          Consumer<S> onApply) {
        this.id = Objects.requireNonNull(id, "id");
        this.file = Objects.requireNonNull(file, "file");
        this.syncMode = Objects.requireNonNull(syncMode, "syncMode");
        this.openCount = openCount;
        this.decoder = Objects.requireNonNull(decoder, "decoder");
        this.entryCounter = Objects.requireNonNull(entryCounter, "entryCounter");
        this.onApply = onApply == null ? ignored -> {} : onApply;

        String path = "/data/forbidden_hex/engine/" + file;
        try {
            byte[] bytes = StartupTable.readBuiltinBytes(file);
            this.builtinHash = sha256Hex(bytes);
            this.builtin = Objects.requireNonNull(decoder.apply(bytes, Boolean.TRUE), "builtin snapshot");
            this.state = new State<>(builtin, null, builtinHash, Source.BUILTIN, 0L);
        } catch (IOException | RuntimeException failure) {
            EngineDiagnostics.failure("gameplay", "startup", path, failure.getMessage(), failure);
            throw new IllegalStateException(path + ": " + failure.getMessage(), failure);
        }
    }

    public String id() { return id; }
    public String file() { return file; }
    public SyncMode syncMode() { return syncMode; }
    public boolean openCount() { return openCount; }
    public String builtinHash() { return builtinHash; }

    /** 热路径唯一读口：单次 volatile 读，零锁零分配。 */
    public S get() { return state.value(); }

    /** 返回内置基线快照（供离线自检与基线对照）。 */
    public S builtin() { return builtin; }

    public boolean isOverridden() {
        State<S> current = state;
        return current.source() != Source.BUILTIN && !current.hash().equals(builtinHash);
    }

    public Meta meta() {
        State<S> current = state;
        return new Meta(id, file, syncMode, current.source(),
                entryCounter.applyAsInt(current.value()), current.hash(), current.revision());
    }

    byte[] activeOverrideBytes() {
        State<S> current = state;
        return current.source() == Source.BUILTIN ? null : current.overrideBytes();
    }

    S decodeCandidate(byte[] utf8Json) {
        Objects.requireNonNull(utf8Json, "utf8Json");
        return Objects.requireNonNull(decoder.apply(utf8Json, Boolean.FALSE), "decoded snapshot");
    }

    synchronized void commitCandidate(Object candidate, byte[] utf8Json, String hash, Source nextSource) {
        @SuppressWarnings("unchecked")
        S typed = (S) candidate;
        State<S> prev = state;
        byte[] storedBytes = nextSource == Source.BUILTIN ? null : utf8Json.clone();
        state = new State<>(typed, storedBytes, hash, nextSource, prev.revision() + 1L);
        onApply.accept(typed);
    }

    /** 原子回退到内置基线（停服/退档清理调用；若已是内置则幂等跳过）。 */
    public synchronized void resetToBuiltin() {
        State<S> prev = state;
        if (prev.source() == Source.BUILTIN && prev.value() == builtin) {
            return;
        }
        state = new State<>(builtin, null, builtinHash, Source.BUILTIN, prev.revision() + 1L);
        onApply.accept(builtin);
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes);
            char[] hex = new char[digest.length * 2];
            final char[] digits = "0123456789abcdef".toCharArray();
            for (int i = 0; i < digest.length; i++) {
                int v = digest[i] & 0xFF;
                hex[i * 2] = digits[v >>> 4];
                hex[i * 2 + 1] = digits[v & 0x0F];
            }
            return new String(hex);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}
