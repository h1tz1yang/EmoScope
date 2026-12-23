package com.example.emoscope;

import java.util.Date;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrashLogFormatterTest {
    @Test public void keepsFramesWithoutMessagesOrSuppressedData() {
        Throwable error = new IllegalStateException("diary", new Exception("SQL"));
        error.addSuppressed(new Exception("secret"));
        String log = CrashLogFormatter.format(new Date(), "main", error);
        assertTrue(log.startsWith("Time: "));
        assertTrue(log.contains("Thread: main\njava.lang.IllegalStateException"));
        assertTrue(log.contains("CrashLogFormatterTest.java:"));
        assertTrue(log.contains("Caused by: java.lang.Exception"));
        assertFalse(log.contains("diary") || log.contains("SQL") || log.contains("secret"));
    }

    @Test public void boundsCyclesAndPreventsExtraThreadLines() {
        Exception first = new Exception();
        first.initCause(new Exception(first));
        String log = CrashLogFormatter.format(new Date(), "worker\nextra", first);
        assertTrue(log.contains("Thread: worker extra\n"));
        assertEquals(15, log.split("Caused by: ", -1).length - 1);
    }
}
