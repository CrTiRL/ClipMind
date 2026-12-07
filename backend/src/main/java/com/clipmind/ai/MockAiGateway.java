package com.clipmind.ai;

import com.clipmind.domain.MediaResult;
import java.nio.file.Path;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "clipmind.ai.mode", havingValue = "mock", matchIfMissing = true)
public class MockAiGateway implements AiGateway {
  public MediaResult transcribeAndSummarize(Path media) {
    String text =
        "【演示数据】欢迎使用灵析"
            + " ClipMind。这段演示介绍如何理解音视频内容。首先通过分片上传保存媒体文件，再由异步任务提取音频并识别文字。系统按照时间轴生成章节摘要和关键点，并建立检索索引。用户可以根据逐字稿提问，答案引用原文内容。请切换真实"
            + " AI 模式以分析上传文件的实际内容。";
    return new MediaResult(
        text,
        List.of(
            new MediaResult.Segment(0, 12, text.substring(0, 50)),
            new MediaResult.Segment(12, 30, text.substring(50))),
        Map.of(
            "title",
            "灵析演示：从媒体到知识",
            "chapters",
            List.of(
                Map.of("time", "00:00", "title", "上传与异步处理", "summary", "分片上传后执行音频提取和转写。"),
                Map.of("time", "00:12", "title", "总结与问答", "summary", "建立章节总结与检索索引。")),
            "keyPoints",
            List.of("当前使用可离线运行的 Mock 演示数据", "生产模式支持真实 ASR、总结与检索问答"),
            "timeline",
            List.of(
                Map.of("time", "00:00", "event", "媒体导入"),
                Map.of("time", "00:12", "event", "知识问答"))));
  }

  public String answer(String question, String context, List<Map<String, String>> history) {
    return "【演示回答】根据检索到的逐字稿：" + context + "\n当前为 Mock 模式；真实模式会根据问题与最近的对话生成回答。";
  }
}
