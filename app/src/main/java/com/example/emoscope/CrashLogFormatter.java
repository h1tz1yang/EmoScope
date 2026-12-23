package com.example.emoscope;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Only diagnostic metadata. Throwable messages can contain record text or SQL. */
final class CrashLogFormatter {
    private CrashLogFormatter() {}

    static String format(Date now, String thread, Throwable error) {
        StringBuilder log = new StringBuilder("Time: ")
                .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(now))
                .append("\nThread: ").append(thread.replace('\n', ' ').replace('\r', ' ')).append('\n');
        // Bound cause traversal even for cyclic exceptions. Never stringify the throwable.
        for (int depth = 0; error != null && depth < 16; depth++, error = error.getCause()) {
            if (depth > 0) log.append("Caused by: ");
            log.append(error.getClass().getName()).append('\n');
            for (StackTraceElement frame : error.getStackTrace()) {
                log.append("    at ").append(frame).append('\n');
            }
        }
        return log.toString();
    }
}
