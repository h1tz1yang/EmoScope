package com.example.emoscope;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import java.io.StringReader;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Supplier;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.net.SocketTimeoutException;

import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * DeepSeek AI 调用客户端。
 * 负责 API Key 校验、请求构建、失败重试和响应解析；具体场景提示词由 AiPromptBuilder 生成。
 */
public class DeepSeekClient {

    public interface AiCallback {
        void onAiStarted();

        void onAiResponse(String replyText, String faceProbs, String spokenText,
                          String lightDesc, boolean isPositive);

        void onAiError(String errorMessage);
    }

    public interface SimpleAiCallback {
        void onStarted();

        void onResponse(String replyText);

        void onError(String errorMessage);
    }

    private final AiSession session;
    private final Call.Factory http;
    private final Executor reads, ui;
    private final ScheduledExecutorService retries;
    private final Supplier<String> memory;
    private final AiCallback callback;
    private final Runnable cancelHook = this::cancel;
    private Call active;
    private ScheduledFuture<?> pending;
    private long generation;
    private boolean busy;

    DeepSeekClient(Context context, AppResources resources, AiCallback callback) {
        this(resources.ai, new OkHttpClient.Builder()
                .connectTimeout(Constants.CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
                .readTimeout(Constants.READ_TIMEOUT_SEC, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .followRedirects(false).retryOnConnectionFailure(false).build(),
                resources.contextReads, resources.retries,
                androidx.core.content.ContextCompat.getMainExecutor(context),
                () -> recentMemory(resources.helper), callback);
    }

    DeepSeekClient(AiSession session, Call.Factory http, Executor reads,
                   ScheduledExecutorService retries, Executor ui, Supplier<String> memory,
                   AiCallback callback) {
        this.session = session;
        this.http = http;
        this.reads = reads;
        this.retries = retries;
        this.ui = ui;
        this.memory = memory;
        this.callback = callback;
    }

    public void call(String face, String text, String speed, String light) {
        // 手动记录和语音仅使用当前输入，不附带历史日记。
        submit(() -> AiPromptBuilder.voice(face, text, speed, light, ""), new SimpleAiCallback() {
            public void onStarted() { callback.onAiStarted(); }
            public void onResponse(String reply) {
                callback.onAiResponse(reply, face, text, light, isPositiveReply(reply));
            }
            public void onError(String error) { callback.onAiError(error); }
        });
    }

    void weekly(String report, SimpleAiCallback cb) {
        submit(() -> AiPromptBuilder.weeklyReport(report, memory.get(), ""), cb);
    }

    void face(String detail, String light, SimpleAiCallback cb) {
        submit(() -> AiPromptBuilder.faceCapture(detail, light, ""), cb);
    }

    void submit(Supplier<AiPromptBuilder.Prompt> prompt, SimpleAiCallback cb) {
        synchronized (session) {
            if (!session.configured()) {
                cb.onError("当前为本地模式，可在“我的空间”配置 API Key");
                return;
            }
            if (!session.allowed()) {
                cb.onError("当前为本地模式，可在“我的空间”授权 AI 数据外发");
                return;
            }
            if (!session.begin(cancelHook)) {
                cb.onError("AI 正在处理中，请稍后再试");
                return;
            }
            busy = true;
            long token = ++generation;
            cb.onStarted();
            reads.execute(() -> {
                if (!current(token)) return;
                try {
                    String json = payload(prompt.get(), Constants.DEEPSEEK_MODEL, false);
                    synchronized (session) {
                        if (!current(token)) return;
                        Request request = new Request.Builder().url(Constants.DEEPSEEK_API_URL)
                                .header("Authorization", "Bearer " + session.key())
                                .post(RequestBody.create(json, MediaType.get("application/json; charset=utf-8")))
                                .build();
                        execute(token, request, cb, 1);
                    }
                } catch (RuntimeException failure) {
                    finish(token, cb, null, "AI 请求准备失败，请重试");
                }
            });
        }
    }

    static String payload(AiPromptBuilder.Prompt prompt, String model, boolean thinking) {
        // 旧 chat/reasoner 名称不再依赖服务端别名。思考时温度及惩罚参数无效。
        if ("deepseek-reasoner".equals(model)) thinking = true;
        JsonObject body = new JsonObject();
        body.addProperty("model", "deepseek-v4-pro".equals(model) ? model : "deepseek-flash");
        JsonObject mode = new JsonObject();
        mode.addProperty("type", thinking ? "enabled" : "disabled");
        body.add("thinking", mode);
        body.addProperty("max_tokens", thinking ? 4096 : Constants.AI_MAX_TOKENS);
        if (!thinking) {
            body.addProperty("temperature", Constants.AI_TEMPERATURE);
            body.addProperty("frequency_penalty", Constants.AI_FREQUENCY_PENALTY);
        }
        JsonArray messages = new JsonArray();
        for (String role : new String[]{"system", "user"}) {
            JsonObject message = new JsonObject();
            message.addProperty("role", role);
            message.addProperty("content", role.equals("system") ? prompt.system : prompt.user);
            messages.add(message);
        }
        body.add("messages", messages);
        return body.toString();
    }

    private boolean current(long token) {
        synchronized (session) {
            return busy && generation == token && session.allowed();
        }
    }

    void cancel() {
        synchronized (session) {
            generation++;
            busy = false;
            session.end(cancelHook);
            if (active != null) active.cancel();
            if (pending != null) pending.cancel(false);
            active = null;
            pending = null;
        }
    }

    private void execute(long token, Request request, SimpleAiCallback cb, int attempt) {
        synchronized (session) {
            if (!current(token)) return;
            pending = null;
            active = http.newCall(request);
            active.enqueue(new Callback() {
                @Override public void onFailure(@NonNull Call call, @NonNull IOException failure) {
                    if (call.isCanceled()) finish(token, cb, null, "AI 请求已取消");
                    else retry(token, request, cb, attempt, networkErrorMessage(failure));
                }

                @Override public void onResponse(@NonNull Call call, @NonNull Response response) {
                    try (Response ignored = response) {
                        if (!current(token)) return;
                        int code = response.code();
                        if (code >= 500 && code < 600) {
                            retry(token, request, cb, attempt, httpErrorMessage(code));
                        } else if (!response.isSuccessful()) {
                            finish(token, cb, null, httpErrorMessage(code));
                        } else {
                            String raw = response.body() == null ? "" : response.body().string();
                            String reply;
                            try {
                                reply = parse(raw);
                            } catch (IOException | RuntimeException malformed) {
                                finish(token, cb, null, "AI 返回格式异常，请重试");
                                return;
                            }
                            if (reply.isEmpty()) finish(token, cb, null, "AI 返回内容为空，请重试");
                            else finish(token, cb, reply, null);
                        }
                    } catch (IOException failure) {
                        onFailure(call, failure);
                    }
                }
            });
        }
    }

    private static String parse(String raw) throws IOException {
        if (raw.trim().isEmpty()) return "";
        JsonReader reader = new JsonReader(new StringReader(raw));
        reader.setStrictness(Strictness.STRICT);
        JsonElement content = JsonParser.parseReader(reader).getAsJsonObject()
                .getAsJsonArray("choices").get(0).getAsJsonObject()
                .getAsJsonObject("message").get("content");
        if (!content.isJsonPrimitive() || !content.getAsJsonPrimitive().isString()
                || reader.peek() != com.google.gson.stream.JsonToken.END_DOCUMENT) {
            throw new IllegalArgumentException();
        }
        return content.getAsString().trim();
    }

    private void retry(long token, Request request, SimpleAiCallback cb, int attempt, String error) {
        synchronized (session) {
            if (!current(token)) return;
            if (attempt >= Constants.AI_MAX_RETRIES) {
                finish(token, cb, null, error);
                return;
            }
            active = null;
            pending = retries.schedule(() -> execute(token, request, cb, attempt + 1),
                    Constants.AI_RETRY_BASE_DELAY_MS << (attempt - 1), TimeUnit.MILLISECONDS);
        }
    }

    private void finish(long token, SimpleAiCallback cb, String reply, String error) {
        ui.execute(() -> {
            synchronized (session) {
                if (!current(token)) return;
                busy = false;
                active = null;
                session.end(cancelHook);
                if (error == null) cb.onResponse(reply);
                else cb.onError(error);
            }
        });
    }

    private boolean isPositiveReply(String aiReply) {
        return !(aiReply.contains("可以试试") && aiReply.contains("放松"))
                && !(aiReply.contains("压力较大") || aiReply.contains("需要关注"));
    }

    private String networkErrorMessage(IOException e) {
        if (e instanceof SocketTimeoutException || e instanceof java.io.InterruptedIOException) {
            return "AI 连接超时，请稍后重试";
        }
        return "AI 连接失败，请检查网络后重试";
    }

    private String httpErrorMessage(int code) {
        if (code == 401 || code == 403) {
            return "AI API Key 无效或权限不足，请在“我的”页重新配置";
        }
        if (code == 429) {
            return "AI 请求过于频繁或额度不足，请稍后再试";
        }
        if (code >= 500) {
            return "AI 服务暂时繁忙，请稍后重试";
        }
        return "AI 请求失败，请检查网络或 API Key";
    }

    private static String recentMemory(EmoDatabaseHelper helper) {
        SQLiteDatabase db = helper.getReadableDatabase();
        StringBuilder result = new StringBuilder();
        try (Cursor rows = db.rawQuery("SELECT " + Constants.COL_TIME + ", substr("
                + Constants.COL_DETAIL + ",1,180) FROM " + Constants.TABLE_RECORDS
                + " ORDER BY " + Constants.COL_ID + " DESC LIMIT 12", null)) {
            int count = 0;
            while (count < 3 && rows.moveToNext()) {
                if (rows.isNull(1) || !EmoDatabaseHelper.isWithinLastDays(rows.getString(0), 7)) continue;
                result.append(rows.getString(1)).append('\n');
                count++;
            }
        }
        return result.toString();
    }
}
