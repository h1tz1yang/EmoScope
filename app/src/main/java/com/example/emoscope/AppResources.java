package com.example.emoscope;

import android.content.Context;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Fragment 恢复前即可取得。所有长期依赖仅使用 Application Context。 */
final class AppResources {
    private static AppResources instance;
    final ExecutorService database = Executors.newSingleThreadExecutor();
    final ExecutorService contextReads = Executors.newSingleThreadExecutor();
    final ScheduledThreadPoolExecutor retries = new ScheduledThreadPoolExecutor(1);
    final EmoDatabaseHelper helper;
    final AiSession ai;
    final boolean migrated;

    static synchronized AppResources get(Context context) {
        if (instance == null) instance = new AppResources(context.getApplicationContext());
        return instance;
    }

    private AppResources(Context app) {
        retries.setRemoveOnCancelPolicy(true);
        helper = new EmoDatabaseHelper(app);
        SecureStorage storage = new SecureStorage(app);
        // 旧版保存即授权，且可能保存过内置值。旧槽位绝不用于外发。
        migrated = storage.discardLegacyKey() && app.getSharedPreferences(Constants.PREFS_NAME, 0)
                .edit().remove("apikey").remove(Constants.KEY_AI_DATA_CONSENT).commit();
        ai = new AiSession(new AiSession.Store() {
            public boolean replace(String value) { return storage.put(Constants.KEY_API_KEY, value); }
            public boolean consent(boolean enabled) { return storage.saveConsent(enabled); }
            public boolean clear() { return storage.clear(); }
        }, storage.get(Constants.KEY_API_KEY, ""), storage.consent());
    }
}
