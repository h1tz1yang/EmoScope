package com.example.emoscope.history;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BackupImporterTest {
    private static final String LEGACY = "[{\"time\":\"2026\",\"type\":\"日记\",\"detail\":\"晴\"}]";
    private static class FakeStore implements BackupImporter.Store {
        final List<HistoryBackupFormatter.Record> rows = new ArrayList<>();
        int checkpoint;
        boolean committed, ended, fail;
        public void begin() { checkpoint = rows.size(); committed = ended = false; }
        public long insert(HistoryBackupFormatter.Record row) {
            if (fail && rows.size() > checkpoint) return -1;
            rows.add(row);
            return rows.size();
        }
        public void commit() { committed = true; }
        public void end() {
            ended = true;
            if (!committed) rows.subList(checkpoint, rows.size()).clear();
        }
    }
    @Test public void thrownInsertRollsBackWithoutExposingDetail() throws Exception {
        FakeStore db = new FakeStore() {
            @Override public long insert(HistoryBackupFormatter.Record row) {
                if (rows.size() > checkpoint) throw new IllegalStateException(row.detail);
                return super.insert(row);
            }
        };
        BackupImporter.restore(LEGACY, db);
        String two = LEGACY.substring(0, LEGACY.length() - 1) + "," + LEGACY.substring(1);
        try {
            BackupImporter.restore(two, db);
            fail();
        } catch (java.io.IOException error) {
            assertEquals("Insert failed: IllegalStateException", error.getMessage());
            assertNull(error.getCause());
            assertTrue(db.ended);
            assertFalse(db.committed);
            assertEquals(1, db.rows.size());
        }
    }

    @Test public void databaseAdaptersAvoidLoggingInsert() throws Exception {
        for (String name : new String[]{"EmoDatabaseHelper", "history/HistoryExportRepository"}) {
            java.nio.file.Path path = java.nio.file.Paths.get("src/main/java/com/example/emoscope/" + name + ".java");
            if (!java.nio.file.Files.exists(path)) path = java.nio.file.Paths.get("app").resolve(path);
            String source = new String(java.nio.file.Files.readAllBytes(path), java.nio.charset.StandardCharsets.UTF_8);
            assertFalse(source.contains(".insert("));
            assertTrue(source.contains(".insertOrThrow("));
        }
    }

    @Test public void legacyAndRepeatAppend() throws Exception {
        FakeStore db = new FakeStore();
        assertEquals(1, BackupImporter.restore(LEGACY, db));
        assertEquals(1, BackupImporter.restore(LEGACY, db));
        assertEquals(2, db.rows.size());
        assertEquals(1, db.rows.get(0).positive);
    }
    @Test public void rejectInvalidOrEmpty() {
        for (String bad : new String[]{"", "[]", "broken", "[{}]", LEGACY+"{}", "[null]"}) {
            FakeStore db = new FakeStore();
            try { BackupImporter.restore(bad, db); fail(); } catch (Exception expected) {
                assertTrue(db.rows.isEmpty());
                assertFalse(db.committed);
            }
        }
    }
    @Test public void roundTripAndFailedSecondInsert() throws Exception {
        FakeStore db = new FakeStore();
        BackupImporter.restore(LEGACY, db);
        db.rows.add(new HistoryBackupFormatter.Record("今天", "记录", "中文\n\"换行\"\\\t", 0));
        String json = HistoryBackupFormatter.buildJson(db.rows);
        FakeStore copy = new FakeStore();
        assertEquals(2, BackupImporter.restore(json, copy));
        assertEquals(json, HistoryBackupFormatter.buildJson(copy.rows));
        copy.fail = true;
        try { BackupImporter.restore(json, copy); fail(); } catch (java.io.IOException expected) {
            assertTrue(copy.ended);
            assertFalse(copy.committed);
            assertEquals(json, HistoryBackupFormatter.buildJson(copy.rows));
        }
    }
}
