package com.clipmind.rag;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.clipmind.ai.*;
import com.clipmind.domain.*;
import com.clipmind.infra.MemoryTaskRepository;
import java.util.*;
import org.junit.jupiter.api.*;

class HybridRagServiceTest {
  MemoryTaskRepository tasks;
  MemoryVectorStore vectors;
  AiGateway ai;
  HybridRagService service;

  @BeforeEach
  void setup() {
    tasks = new MemoryTaskRepository();
    tasks.insert(new MediaTask("task", 1, "a".repeat(32), "a.mp4", "media/a", 3));
    vectors = new MemoryVectorStore();
    ai = mock(AiGateway.class);
    var embedding =
        new BgeEmbeddingClient("mock", "http://localhost", "", "bge", new RetryExecutor());
    var rerank = new RerankClient("mock", "http://localhost", "", "bge", new RetryExecutor());
    service =
        new HybridRagService(
            new RecursiveTextSplitter(),
            embedding,
            vectors,
            new Bm25Scorer(),
            new RrfFusion(),
            rerank,
            ai,
            tasks);
    service.index("task", "分片上传支持断点续传。语音识别将音频转写为文字，并生成章节总结。");
  }

  @Test
  void relatedQuestionHasCitationsAndCallsModel() {
    when(ai.answer(any(), any(), any())).thenReturn("上传支持断点续传 [1]");
    var answer = service.answer("task", "分片上传", List.of());
    assertFalse(answer.sources().isEmpty());
    assertTrue(answer.text().contains("[1]"));
    verify(ai).answer(eq("分片上传"), contains("[1]"), eq(List.of()));
  }

  @Test
  void unrelatedQuestionRefusesWithoutModelCall() {
    var answer = service.answer("task", "quantum entanglement", List.of());
    assertTrue(answer.sources().isEmpty());
    assertTrue(answer.text().contains("没有足够依据"));
    verifyNoInteractions(ai);
  }

  @Test
  void repeatedIndexUsesStableIds() {
    var first = vectors.documents("task").get(0).id();
    service.index("task", "新的转写文本");
    assertEquals(first, vectors.documents("task").get(0).id());
    assertEquals(1, vectors.documents("task").size());
  }

  @Test
  void unfinishedTaskCannotBeQueried() {
    tasks.status("task", 2, null);
    assertThrows(IllegalArgumentException.class, () -> service.answer("task", "上传", List.of()));
  }

  @Test
  void oversizedQuestionRejected() {
    assertThrows(
        IllegalArgumentException.class, () -> service.answer("task", "a".repeat(2001), List.of()));
  }
}
