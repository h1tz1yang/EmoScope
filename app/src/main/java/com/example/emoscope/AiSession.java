package com.example.emoscope;

/** 进程内唯一的授权状态。请求、换钥、撤回共用同一把锁。 */
public final class AiSession {
    interface Store {
        boolean replace(String value);
        boolean consent(boolean enabled);
        boolean clear();
    }

    private final Store store;
    private String key;
    private boolean consent;
    private long epoch;
    private Runnable cancellation;

    AiSession(Store store, String key, boolean consent) {
        this.store = store;
        this.key = AiDataConsentPolicy.hasApiKey(key) ? key : "";
        this.consent = AiDataConsentPolicy.canSendToExternalAi(this.key, consent);
    }

    public synchronized boolean configured() { return !key.isEmpty(); }
    public synchronized boolean allowed() { return consent; }
    synchronized String key() { return key; }
    synchronized void enqueueWrite(java.util.concurrent.Executor database, Runnable write) {
        if (!consent) return;
        long expected = epoch;
        database.execute(() -> {
            synchronized (AiSession.this) {
                if (!consent || expected != epoch) return;
            }
            write.run();
        });
    }

    synchronized boolean begin(Runnable cancel) {
        if (!consent || cancellation != null) return false;
        cancellation = cancel;
        return true;
    }

    synchronized void end(Runnable cancel) {
        if (cancellation == cancel) cancellation = null;
    }

    /** 清空历史时同时作废已排队的写入，保留现有授权和密钥。 */
    public synchronized void cancelActiveRequests() {
        invalidate();
    }

    private void invalidate() {
        epoch++;
        if (cancellation != null) cancellation.run();
        cancellation = null;
    }

    public synchronized boolean replace(String value) {
        if (!"".equals(value) && !AiDataConsentPolicy.hasApiKey(value)) return false;
        invalidate();
        if (value.isEmpty()) consent = false;
        if (!store.replace(value)) return false;
        key = value;
        consent = false;
        return true;
    }

    public synchronized boolean authorize(boolean enabled) {
        if (enabled && !configured()) return false;
        invalidate();
        if (!enabled) consent = false;
        if (!store.consent(enabled)) return false;
        consent = enabled;
        return true;
    }

    synchronized boolean clear() {
        invalidate();
        consent = false;
        if (!store.clear()) return false;
        key = "";
        return true;
    }
}
