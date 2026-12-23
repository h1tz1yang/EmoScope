package com.example.emoscope;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.ArrayDeque;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import okhttp3.*;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class DeepSeekClientTest implements DeepSeekClient.SimpleAiCallback {
    private static final String OK = "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}";
    private final AiSession session = new AiDataConsentPolicyTest.Memory().restart();
    private final ScheduledThreadPoolExecutor timer = new ScheduledThreadPoolExecutor(1);
    private final AtomicInteger reads = new AtomicInteger();
    private final ArrayDeque<Runnable> ui = new ArrayDeque<>();
    private int calls, starts, replies;
    private String error, result;
    private FakeCall last;
    private final DeepSeekClient client = create(Runnable::run, Runnable::run);

    private DeepSeekClient create(Executor read, Executor main) {
        return new DeepSeekClient(session, request -> {
            calls++;
            return last = new FakeCall(request);
        }, read, timer, main, () -> {
            reads.incrementAndGet();
            return "context";
        }, null);
    }

    private static class FakeCall implements Call {
        final Request request;
        boolean canceled;
        Callback callback;
        FakeCall(Request request) { this.request = request; }
        public void enqueue(Callback callback) { this.callback = callback; }
        public void cancel() { canceled = true; }
        public boolean isCanceled() { return canceled; }
        public boolean isExecuted() { return callback != null; }
        public Request request() { return request; }
        public Response execute() { throw new AssertionError(); }
        public okio.Timeout timeout() { return okio.Timeout.NONE; }
        public Call clone() { throw new AssertionError(); }
        void respond(int code, String body) throws IOException {
            callback.onResponse(this, new Response.Builder().request(request)
                    .protocol(Protocol.HTTP_1_1).code(code).message("test")
                    .body(ResponseBody.create(body, MediaType.get("application/json"))).build());
        }
    }

    public void onStarted() { starts++; }
    public void onResponse(String reply) { replies++; result = reply; }
    public void onError(String message) { error = message; }

    private void allow() {
        session.replace(AiDataConsentPolicyTest.synthetic());
        session.authorize(true);
    }

    private void start() { client.weekly("report", this); }
    private void advance() {
        Runnable task = timer.getQueue().iterator().next();
        timer.remove(task);
        task.run();
    }

    @After public void shutdown() { timer.shutdownNow(); }

    @Test public void localModeNeverReadsOrSends() {
        start();
        session.replace(AiDataConsentPolicyTest.synthetic());
        start();
        assertEquals(0, calls);
        assertEquals(0, reads.get());
        assertEquals(0, starts);
    }

    @Test public void authNeverFallsBack() throws Exception {
        allow();
        for (int code : new int[]{401, 403}) {
            start();
            last.respond(code, "private");
            assertTrue(error.contains("权限"));
            assertFalse(error.contains("private"));
            assertTrue(timer.getQueue().isEmpty());
        }
        assertEquals(2, calls);
    }

    @Test public void rateLimitAndOtherClientErrors() throws Exception {
        allow();
        start();
        last.respond(429, "");
        assertTrue(error.contains("频繁"));
        start();
        last.respond(400, "");
        assertTrue(error.contains("失败"));
        assertEquals(2, calls);
    }

    @Test public void malformedAndEmpty() throws Exception {
        allow();
        for (String raw : new String[]{"", "   ", OK.replace("ok", "  ")}) {
            start();
            last.respond(200, raw);
            assertTrue(error.contains("为空"));
        }
        for (String raw : new String[]{"invalid", "{}", "[]", "{", OK.replace("\"ok\"", "1")}) {
            start();
            last.respond(200, raw);
            assertTrue(error.contains("格式"));
        }
        assertEquals(0, replies);
    }

    @Test public void retryBoundAndDatabaseIndependent() throws Exception {
        allow();
        start();
        last.respond(503, "");
        ExecutorService database = Executors.newSingleThreadExecutor();
        try {
            assertTrue(database.submit(() -> true).get(500, TimeUnit.MILLISECONDS));
            assertEquals(1, calls);
            advance();
            last.respond(502, "");
            advance();
            last.respond(500, "");
            assertEquals(3, calls);
            assertTrue(error.contains("服务"));
            assertTrue(timer.getQueue().isEmpty());
        } finally { database.shutdownNow(); }
    }

    @Test public void timeoutAndDisconnect() {
        allow();
        for (IOException failure : new IOException[]{new SocketTimeoutException(), new IOException()}) {
            start();
            for (int i = 0; i < 3; i++) {
                last.callback.onFailure(last, failure);
                if (i < 2) advance();
            }
            assertTrue(error.contains(failure instanceof SocketTimeoutException ? "超时" : "网络"));
        }
    }

    @Test public void canceledCallNeverRetries() {
        allow();
        start();
        last.cancel();
        last.callback.onFailure(last, new IOException());
        assertTrue(error.contains("取消"));
        assertTrue(timer.getQueue().isEmpty());
    }

    @Test public void invalidateQueuedRetry() throws Exception {
        for (Runnable change : new Runnable[]{() -> session.authorize(false),
                () -> session.replace(""), () -> session.replace(AiDataConsentPolicyTest.synthetic()),
                session::clear, session::cancelActiveRequests}) {
            allow();
            start();
            last.respond(500, "");
            int before = calls;
            Future<?> task = (Future<?>) timer.getQueue().iterator().next();
            change.run();
            assertTrue(task.isCancelled());
            advance();
            assertEquals(before, calls);
        }
    }

    @Test public void lateResponsesAndDuplicateSubmission() throws Exception {
        allow();
        start();
        FakeCall old = last;
        start();
        assertEquals(1, calls);
        assertTrue(error.contains("处理"));
        session.authorize(false);
        assertTrue(old.canceled);
        session.authorize(true);
        start();
        old.respond(200, OK.replace("ok", "old"));
        assertEquals(0, replies);
        last.respond(200, OK);
        assertEquals("ok", result);
        assertEquals(1, replies);
    }

    @Test public void clearHistoryDropsOldReplyAndWritesButAllowsFreshRequest() throws Exception {
        allow();
        start();
        FakeCall old = last;
        session.enqueueWrite(ui::add, () -> fail("obsolete write"));
        session.cancelActiveRequests();
        assertTrue(old.canceled);
        assertTrue(session.configured());
        assertTrue(session.allowed());
        ui.remove().run();
        start();
        old.respond(200, OK);
        assertEquals(0, replies);
        last.respond(200, OK);
        assertEquals(1, replies);
        assertNull(error);
    }

    @Test public void queuedUiAndContextDiscarded() throws Exception {
        allow();
        create(ui::add, Runnable::run).weekly("report", this);
        session.clear();
        ui.remove().run();
        assertEquals(0, reads.get());
        allow();
        create(Runnable::run, ui::add).weekly("report", this);
        last.respond(200, OK);
        session.authorize(false);
        ui.remove().run();
        assertEquals(0, replies);
    }

    @Test public void concurrentAttemptsShareOneRequest() throws Exception {
        allow();
        ExecutorService workers = Executors.newFixedThreadPool(4);
        try {
            CountDownLatch go = new CountDownLatch(1);
            java.util.List<Future<?>> tasks = new java.util.ArrayList<>();
            for (int i = 0; i < 12; i++) {
                tasks.add(workers.submit(() -> {
                    go.await();
                    start();
                    return null;
                }));
            }
            go.countDown();
            for (Future<?> task : tasks) task.get(2, TimeUnit.SECONDS);
            assertEquals(1, starts);
            assertEquals(1, calls);
            assertEquals(1, reads.get());
        } finally { workers.shutdownNow(); }
    }

    @Test public void obsoleteWritesAreDroppedEvenAfterReauthorization() {
        allow();
        AtomicInteger writes = new AtomicInteger();
        session.enqueueWrite(ui::add, writes::incrementAndGet);
        session.authorize(false);
        session.authorize(true);
        ui.remove().run();
        assertEquals(0, writes.get());
        session.enqueueWrite(ui::add, writes::incrementAndGet);
        session.clear();
        ui.remove().run();
        assertEquals(0, writes.get());
    }

    @Test public void faceUsesOnlyCurrentInput() throws Exception {
        allow();
        client.face("sample", "light", this);
        last.respond(200, OK);
        assertEquals(0, reads.get());
        assertEquals("ok", result);
    }

    @Test public void modelCompatibility() {
        AiPromptBuilder.Prompt prompt = AiPromptBuilder.faceCapture("test", "", "");
        for (String model : new String[]{"deepseek-chat", "deepseek-flash", "deepseek-v4-pro", "deepseek-reasoner"}) {
            for (boolean think : new boolean[]{true, false}) {
                JsonObject body = JsonParser.parseString(DeepSeekClient.payload(prompt, model, think)).getAsJsonObject();
                boolean enabled = think || model.equals("deepseek-reasoner");
                assertEquals(enabled ? "enabled" : "disabled", body.getAsJsonObject("thinking").get("type").getAsString());
                assertEquals(!enabled, body.has("temperature"));
                assertEquals(!enabled, body.has("frequency_penalty"));
                assertEquals(model.endsWith("pro") ? model : "deepseek-flash", body.get("model").getAsString());
            }
        }
    }
}
