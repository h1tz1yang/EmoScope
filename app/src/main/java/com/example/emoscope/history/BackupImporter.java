package com.example.emoscope.history;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;

/** Restore appends every row, including duplicates, after explicit confirmation. */
final class BackupImporter {
    interface Store {
        void begin();
        long insert(HistoryBackupFormatter.Record row);
        void commit();
        void end();
    }

    static int restore(String content, Store store) throws IOException {
        JsonReader reader = new JsonReader(new StringReader(content));
        reader.setStrictness(Strictness.STRICT);
        JsonArray rows = JsonParser.parseReader(reader).getAsJsonArray();
        if (reader.peek() != JsonToken.END_DOCUMENT || rows.size() == 0) {
            throw new IOException("Invalid or empty backup");
        }
        store.begin();
        try {
            for (JsonElement element : rows) {
                JsonObject row = element.getAsJsonObject();
                if (row.has("positive") && !row.get("positive").isJsonPrimitive()) {
                    throw new IOException("Invalid flag");
                }
                String flag = row.has("positive") ? row.get("positive").getAsString() : "1";
                if (!flag.equals("0") && !flag.equals("1")) throw new IOException("Invalid flag");
                HistoryBackupFormatter.Record record = new HistoryBackupFormatter.Record(
                        string(row, "time"), string(row, "type"), string(row, "detail"),
                        Integer.parseInt(flag));
                try {
                    if (store.insert(record) == -1) throw new IOException("Insert failed");
                } catch (RuntimeException error) {
                    // SQLite 异常消息可能包含正文，不传递原始异常链。
                    throw new IOException("Insert failed: " + error.getClass().getSimpleName());
                }
            }
            store.commit();
        } finally {
            store.end();
        }
        return rows.size();
    }

    private static String string(JsonObject row, String key) throws IOException {
        JsonElement value = row.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IOException("Invalid backup field");
        }
        return value.getAsString();
    }
}
