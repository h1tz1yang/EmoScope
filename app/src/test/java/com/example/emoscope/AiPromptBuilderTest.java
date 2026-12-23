package com.example.emoscope;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AiPromptBuilderTest {

    @Test
    public void buildsVoicePromptWithSpeechAndContext() {
        AiPromptBuilder.Prompt prompt = AiPromptBuilder.voice(
                "平静 60% | 疲惫 20%",
                "今天压力有点大",
                "语速偏快，音量偏高",
                "光线柔和",
                "最近连续记录 2 天");

        assertTrue(prompt.system.contains("温和的情绪陪伴者"));
        assertTrue(prompt.user.contains("语音倾诉"));
        assertTrue(prompt.user.contains("今天压力有点大"));
        assertTrue(prompt.user.contains("平静 60%"));
        assertTrue(prompt.user.contains("最近连续记录 2 天"));
    }

    @Test
    public void buildsWeeklyPromptWithReportAndRecentDetails() {
        AiPromptBuilder.Prompt prompt = AiPromptBuilder.weeklyReport(
                "记录总数：5 条\n积极占比：60%",
                "手动记录：开心\n面容分析：情绪评分 80",
                "近期记忆");

        assertTrue(prompt.user.contains("周报"));
        assertTrue(prompt.user.contains("记录总数：5 条"));
        assertTrue(prompt.user.contains("面容分析"));
        assertTrue(prompt.user.contains("近期记忆"));
    }

    @Test
    public void buildsFacePromptWithoutRawImageData() {
        AiPromptBuilder.Prompt prompt = AiPromptBuilder.faceCapture(
                "面容快照 | 情绪评分 80 | ①开心 60% ②平静 25% ③惊讶 15%",
                "光线较亮",
                "近期记忆");

        assertTrue(prompt.user.contains("面容分析结果"));
        assertTrue(prompt.user.contains("情绪评分 80"));
        assertTrue(prompt.user.contains("不要暗示你看到了照片或图像"));
        assertFalse(prompt.user.contains("data:image"));
        assertFalse(prompt.user.contains("base64"));
    }
}
