package com.clipmind.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;

class MockAiGatewayTest {
  private final MockAiGateway gateway = new MockAiGateway();

  @Test
  void demonstrationHasConsistentTimelineAndSearchableTechnicalSegments() {
    var result = gateway.transcribeAndSummarize(Path.of("demo.mp4"));
    assertEquals(8, result.segments().size());
    assertEquals(120, result.segments().get(7).end());
    double previous = 0;
    for (var segment : result.segments()) {
      assertEquals(previous, segment.start());
      assertTrue(segment.text().length() >= 100);
      previous = segment.end();
    }
    assertEquals(5, ((List<?>) result.summary().get("chapters")).size());
    assertEquals(6, ((List<?>) result.summary().get("keyPoints")).size());
    assertEquals(8, ((List<?>) result.summary().get("timeline")).size());
    assertTrue(result.transcription().contains("[00:30 — 00:45]"));
    assertTrue(result.transcription().contains("WatchDog"));
    assertTrue(result.transcription().contains("Rerank"));
  }

  @Test
  void answerSelectsRelevantEvidenceAndKeepsCitationNumbers() {
    String answer = gateway.answer("WatchDog 如何续期？",
        "[2] [00:30 — 00:45] WatchDog 持锁线程正常时自动续期，适合耗时不确定的解析任务。\n"
            + "[4] [01:15 — 01:30] BM25 补足精确关键词匹配，RRF 负责排名融合。", List.of());
    assertTrue(answer.contains("离线演示模式"));
    assertTrue(answer.contains("1. WatchDog"));
    assertTrue(answer.contains("[2]"));
    assertFalse(answer.contains("BM25"));
    assertFalse(answer.contains("[4]"));
  }

  @Test
  void shortFollowUpUsesHistoryWithoutAddingUnsupportedDetails() {
    String answer = gateway.answer("为什么？",
        "[1] WatchDog 自动续期适合耗时不确定的解析任务。", List.of(Map.of("question", "WatchDog")));
    assertTrue(answer.contains("[1]"));
    assertFalse(answer.contains("30 秒"));
    assertTrue(gateway.answer("量子计算", "[1] WatchDog 自动续期适合耗时不确定的解析任务。", List.of())
        .contains("尚不能支持"));
    assertTrue(gateway.answer("问题", "", List.of()).contains("证据不足"));
  }
}
