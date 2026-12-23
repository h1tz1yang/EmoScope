package com.example.emoscope;

/** Builds consistent, non-diagnostic prompts for external AI feedback. */
public final class AiPromptBuilder {

    private static final int MAX_CONTEXT_CHARS = 1800;

    private AiPromptBuilder() {
    }

    public static Prompt voice(String faceProbs, String spokenText, String voiceFeatures,
                               String lightDesc, String recentMemory) {
        return new Prompt(baseSystem("语音倾诉"),
                "【场景】语音倾诉\n"
                        + "【用户原话】" + clean(spokenText) + "\n"
                        + "【语音线索】" + clean(voiceFeatures) + "\n"
                        + "【面容线索】" + clean(faceProbs) + "\n"
                        + "【环境线索】" + clean(lightDesc) + "\n"
                        + "【近期记忆】\n" + trimContext(recentMemory) + "\n"
                        + "请给出一句共情、两句以内的温和反馈。");
    }

    public static Prompt weeklyReport(String localReport, String recentDetails, String recentMemory) {
        return new Prompt(baseSystem("周报回顾"),
                "【场景】周报回顾\n"
                        + "【本地周报】\n" + trimContext(localReport) + "\n"
                        + "【本周记录摘录】\n" + trimContext(recentDetails) + "\n"
                        + "【近期记忆】\n" + trimContext(recentMemory) + "\n"
                        + "请补充一段更有陪伴感的周报反馈：先肯定，再指出一个可观察到的趋势，最后给一个轻量建议。");
    }

    public static Prompt faceCapture(String faceResult, String lightDesc, String recentMemory) {
        return new Prompt(baseSystem("面容分析结果"),
                "【场景】面容分析结果\n"
                        + "【面容分析结果】" + clean(faceResult) + "\n"
                        + "【环境线索】" + clean(lightDesc) + "\n"
                        + "【近期记忆】\n" + trimContext(recentMemory) + "\n"
                        + "请只基于这些文字化线索反馈，不要暗示你看到了照片或图像。");
    }

    private static String baseSystem(String scene) {
        return "你是心镜里的温和的情绪陪伴者，当前场景是：" + scene + "。"
                + "你不是诊断师，也不提供医疗建议。"
                + "请用中文回应，避免使用抑郁、焦虑症、障碍等诊断词。"
                + "表达要克制、具体、柔软，不说教，不夸大。"
                + "总字数控制在120字以内。";
    }

    private static String clean(String value) {
        if (value == null || value.trim().isEmpty()) return "暂无";
        return value.trim();
    }

    private static String trimContext(String value) {
        String cleaned = clean(value);
        if (cleaned.length() <= MAX_CONTEXT_CHARS) return cleaned;
        return cleaned.substring(0, MAX_CONTEXT_CHARS) + "...";
    }

    public static final class Prompt {
        public final String system;
        public final String user;

        public Prompt(String system, String user) {
            this.system = system;
            this.user = user;
        }
    }
}
