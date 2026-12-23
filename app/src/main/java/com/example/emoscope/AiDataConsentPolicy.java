package com.example.emoscope;

/** Defines when user content may be sent to an external AI service. */
public final class AiDataConsentPolicy {
    private AiDataConsentPolicy() {
    }

    public static boolean hasApiKey(String key) {
        // 仅检查本地格式，实际有效性由服务端鉴权决定。
        return key != null && key.matches("sk-[A-Za-z0-9_-]{16,}");
    }

    public static boolean canSendToExternalAi(String key, boolean consent) {
        return consent && hasApiKey(key);
    }
}
