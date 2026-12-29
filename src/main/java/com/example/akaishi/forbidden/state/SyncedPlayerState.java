package com.example.akaishi.forbidden.state;

import java.util.Arrays;

/**
 * 每个玩家实例的每个子状态各持一份，不随 NBT 和克隆复制。
 * 多次变更合并到最新版本。提交期间再次变化时，只确认实际编码的版本。
 */
public abstract class SyncedPlayerState implements ForbiddenSubState {
    private long revision = 1;
    private long forcedRevision = 1;
    private long processedRevision;
    private long lastSyncTick = -1L;
    private byte[] lastPayload;
    private boolean closed;

    public final void markDirty() {
        if (!closed) revision++;
    }

    public final boolean syncDirty() {
        return !closed && revision != processedRevision;
    }

    public final long lastSyncTick() {
        return lastSyncTick;
    }

    public final void requestSnapshot() {
        closed = false;
        forcedRevision = ++revision;
    }

    public final void closeSync() {
        closed = true;
        processedRevision = revision;
        lastSyncTick = -1L;
        lastPayload = null;
    }

    final boolean due(long now, int interval) {
        return syncDirty() && (forcedRevision > processedRevision || now - lastSyncTick >= interval);
    }

    /** 直接调用公开发送入口时，未就绪或失败也要保留这次请求。 */
    final long requestVersion() {
        if (closed) return -1;
        if (!syncDirty()) requestSnapshot();
        return revision;
    }

    /** 词条等非载荷字段也可能打脏。相同内容已送达，不占用下一个发送间隔。 */
    final boolean alreadySent(long version, byte[] payload) {
        if (forcedRevision > processedRevision || !Arrays.equals(lastPayload, payload)) return false;
        processedRevision = version;
        return true;
    }

    final void submitted(long version, long gameTime, byte[] payload) {
        if (closed || version < processedRevision) return;
        processedRevision = version;
        lastSyncTick = gameTime;
        lastPayload = payload;
    }

    public final void markSynced(long gameTime) {
        submitted(revision, gameTime, null);
    }
}
