package com.clipmind.rag;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class RetrievalAlgorithmsTest {
  DocumentChunk doc(String id, String text) {
    return new DocumentChunk(id, "task", 0, text, new float[0]);
  }

  @Test
  void splitterHandlesBlank() {
    assertTrue(new RecursiveTextSplitter().split("  ").isEmpty());
  }

  @Test
  void splitterKeepsShortInput() {
    assertEquals(List.of("完整的短段落。"), new RecursiveTextSplitter().split("完整的短段落。"));
  }

  @Test
  void splitterNeverExceedsConfiguredBoundAndRetainsOverlap() {
    String text = "甲乙丙丁戊己庚辛壬癸".repeat(300);
    var chunks = new RecursiveTextSplitter(700, 100).split(text);
    assertTrue(chunks.size() > 3);
    assertTrue(chunks.stream().allMatch(c -> c.length() <= 700));
    for (int i = 1; i < chunks.size(); i++)
      assertTrue(
          chunks.get(i).startsWith(chunks.get(i - 1).substring(chunks.get(i - 1).length() - 100)));
  }

  @Test
  void recursiveSeparatorsPreserveAllSourceText() {
    String text = ("第一段介绍分片上传。第二段介绍字幕，保留标点。\n第三段解释检索。\n\n").repeat(60);
    List<String> chunks = new RecursiveTextSplitter(700, 100).split(text);
    StringBuilder restored = new StringBuilder(chunks.get(0));
    for (int i = 1; i < chunks.size(); i++) restored.append(chunks.get(i).substring(100));
    assertEquals(text, restored.toString());
  }

  @Test
  void rejectsImpossibleOverlap() {
    assertThrows(IllegalArgumentException.class, () -> new RecursiveTextSplitter(100, 100));
  }

  @Test
  void bm25RanksRelevantChineseAndEnglishFirst() {
    var docs = List.of(doc("1", "音频转写使用语音识别 ASR"), doc("2", "文件上传使用分片和断点续传"));
    var ranked = new Bm25Scorer().rank("ASR 语音识别", docs, 5);
    assertEquals("1", ranked.get(0).chunk().id());
  }

  @Test
  void bm25RejectsUnrelatedDocuments() {
    assertTrue(new Bm25Scorer().rank("quantum", List.of(doc("1", "file upload")), 10).isEmpty());
  }

  @Test
  void bm25HandlesEmptyCorpus() {
    assertTrue(new Bm25Scorer().rank("test", List.of(), 10).isEmpty());
  }

  @Test
  void rrfRewardsConsensusAndDeduplicates() {
    var a = new ScoredChunk(doc("a", "a"), 0.9);
    var b = new ScoredChunk(doc("b", "b"), 0.1);
    var c = new ScoredChunk(doc("c", "c"), 100);
    var result = new RrfFusion().fuse(List.of(a, b, b), List.of(c, b), 10);
    assertEquals(3, result.size());
    assertEquals("b", result.get(0).chunk().id());
    assertEquals(2.0 / 62, result.get(0).score(), 0.000001);
  }

  @Test
  void rrfUsesRankInsteadOfIncomparableRawScores() {
    var a = new ScoredChunk(doc("a", ""), 0.001);
    var b = new ScoredChunk(doc("b", ""), 999);
    var result = new RrfFusion().fuse(List.of(a, b), List.of(), 1);
    assertEquals("a", result.get(0).chunk().id());
    assertEquals(1.0 / 61, result.get(0).score());
  }

  @Test
  void vectorStoreIsolatesTasks() {
    var store = new MemoryVectorStore();
    store.replace("a", List.of(new DocumentChunk("1", "a", 0, "a", new float[] {1, 0})));
    store.replace("b", List.of(new DocumentChunk("2", "b", 0, "b", new float[] {0, 1})));
    assertEquals("1", store.search("a", new float[] {1, 0}, 1).get(0).chunk().id());
  }
}
