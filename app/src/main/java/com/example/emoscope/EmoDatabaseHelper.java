package com.example.emoscope;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.text.SimpleDateFormat;
import java.text.ParseException;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * EmoScope 数据库助手 — 管理情绪记录表的创建、版本迁移与统一写入。
 * 从 MainActivity 内部类提取为独立类，供 MainActivity、ReminderReceiver 和 Fragment 共用。
 */
public class EmoDatabaseHelper extends SQLiteOpenHelper {

    private static final SimpleDateFormat SDF_DB = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
    private static final SimpleDateFormat SDF_DAY = new SimpleDateFormat("MM-dd", Locale.getDefault());
    private static final SimpleDateFormat SDF_LEGACY_DAY = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
    private static final SimpleDateFormat SDF_LEGACY_DB = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

    public EmoDatabaseHelper(Context ctx) {
        super(ctx, Constants.DB_NAME, null, Constants.DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + Constants.TABLE_RECORDS + " ("
                + Constants.COL_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + Constants.COL_TIME + " TEXT, "
                + Constants.COL_TYPE + " TEXT, "
                + Constants.COL_DETAIL + " TEXT, "
                + Constants.COL_POSITIVE + " INTEGER)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        // 保留数据的迁移策略：仅在表结构变化时执行 ALTER TABLE
        // 当前 DB_VERSION=1，无需迁移。升级版本号后在此添加具体迁移逻辑。
        // 示例：
        // if (oldV < 2) {
        //     db.execSQL("ALTER TABLE " + Constants.TABLE_RECORDS
        //             + " ADD COLUMN " + Constants.COL_TAG + " TEXT DEFAULT ''");
        // }
        // 不要在无迁移策略时直接 DROP TABLE — 会导致用户数据全部丢失。
    }

    /**
     * 统一写入记录方法。所有 Fragment 和 Activity 共用此入口。
     * 调用方应在后台线程执行。方法内部保证异常安全和数据库正确关闭。
     */
    public boolean saveRecord(String type, String detail, boolean positive) {
        try {
            SQLiteDatabase db = getWritableDatabase();
            ContentValues values = new ContentValues();
            synchronized (SDF_DB) {
                values.put(Constants.COL_TIME, SDF_DB.format(new Date()));
            }
            values.put(Constants.COL_TYPE, type);
            values.put(Constants.COL_DETAIL, detail);
            values.put(Constants.COL_POSITIVE, positive ? 1 : 0);
            return db.insertOrThrow(Constants.TABLE_RECORDS, null, values) != -1;
        } catch (RuntimeException e) {
            // SQLException 也属于 RuntimeException。异常消息可能包含记录正文。
            android.util.Log.e(Constants.TAG, "saveRecord failed: " + e.getClass().getSimpleName());
            return false;
        }
        // 不关闭 db — SQLiteOpenHelper 管理单例连接生命周期
    }

    public static String dayPrefix(Date date) {
        synchronized (SDF_DAY) {
            return SDF_DAY.format(date);
        }
    }

    public static String legacyDayPrefix(Date date) {
        synchronized (SDF_LEGACY_DAY) {
            return SDF_LEGACY_DAY.format(date);
        }
    }

    public static String[] dayLikeArgs(Date date) {
        return new String[]{dayPrefix(date) + "%", legacyDayPrefix(date) + "%"};
    }

    public static boolean isWithinLastDays(String storedTime, int days) {
        Date parsed = parseStoredTime(storedTime);
        if (parsed == null) return false;
        Calendar min = Calendar.getInstance();
        min.add(Calendar.DAY_OF_YEAR, -days);
        return !parsed.before(min.getTime());
    }

    public static boolean isAtOrAfter(String storedTime, Date start) {
        Date parsed = parseStoredTime(storedTime);
        return parsed != null && !parsed.before(start);
    }

    public static boolean isSameDay(String storedTime, Date date) {
        if (storedTime == null) return false;
        return storedTime.startsWith(dayPrefix(date))
                || storedTime.startsWith(legacyDayPrefix(date));
    }

    private static Date parseStoredTime(String storedTime) {
        if (storedTime == null || storedTime.trim().isEmpty()) return null;
        synchronized (SDF_LEGACY_DB) {
            try {
                if (storedTime.length() >= 16 && storedTime.charAt(4) == '-') {
                    return SDF_LEGACY_DB.parse(storedTime);
                }
            } catch (ParseException ignored) {
            }
        }
        synchronized (SDF_DB) {
            try {
                Date date = SDF_DB.parse(storedTime);
                if (date == null) return null;
                Calendar parsed = Calendar.getInstance();
                Calendar now = Calendar.getInstance();
                parsed.setTime(date);
                parsed.set(Calendar.YEAR, now.get(Calendar.YEAR));
                if (parsed.after(now)) parsed.add(Calendar.YEAR, -1);
                return parsed.getTime();
            } catch (ParseException ignored) {
                return null;
            }
        }
    }

    /**
     * 清理超过指定天数的旧记录，防止数据库无限增长。
     * @param maxDays 保留的最大天数（例如 180 天）
     * @return 删除的记录条数
     */
    public int deleteRecordsOlderThan(int maxDays) {
        try {
            Calendar cutoff = Calendar.getInstance();
            cutoff.add(Calendar.DAY_OF_YEAR, -maxDays);
            String legacyCutoff, currentCutoff;
            synchronized (SDF_LEGACY_DB) { legacyCutoff = SDF_LEGACY_DB.format(cutoff.getTime()); }
            synchronized (SDF_DB) { currentCutoff = SDF_DB.format(cutoff.getTime()); }
            SQLiteDatabase db = getWritableDatabase();
            return db.delete(Constants.TABLE_RECORDS,
                    "(" + Constants.COL_TIME + " < ? AND " + Constants.COL_TIME + " LIKE '____-__-__%')"
                    + " OR (" + Constants.COL_TIME + " < ? AND " + Constants.COL_TIME + " LIKE '__-__ __:__')",
                    new String[]{legacyCutoff, currentCutoff});
        } catch (Exception e) {
            android.util.Log.e(Constants.TAG, "deleteRecordsOlderThan failed", e);
            return 0;
        }
    }

    /** Delete all locally stored emotion records. */
    public boolean clearAllRecords() {
        try {
            SQLiteDatabase db = getWritableDatabase();
            db.delete(Constants.TABLE_RECORDS, null, null);
            return true;
        } catch (Exception e) {
            return false;
        }
        // 不关闭 db — SQLiteOpenHelper 管理单例连接生命周期
    }
}
