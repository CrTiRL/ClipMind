package com.clipmind.chat;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.clipmind.rag.HybridRagService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.*;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class ChatMemoryAndStreamTest {
  @Test
  void localMemoryKeepsTenCompleteTurnsAndSeparatesUsers() {
    var memory = new LocalChatMemoryService();
    for (int i = 0; i < 12; i++) memory.append(1, "task", "q" + i, "a" + i);
    assertEquals(10, memory.history(1, "task").size());
    assertEquals("q2", memory.history(1, "task").get(0).get("question"));
    assertTrue(memory.history(2, "task").isEmpty());
    assertTrue(memory.history(1, "other").isEmpty());
  }

  @Test
  void redisMemoryUsesAtomicTrimAndTtl() {
    var redis = mock(StringRedisTemplate.class);
    var service = new RedisChatMemoryService(redis, new ObjectMapper());
    service.append(7, "task", "question", "answer");
    @SuppressWarnings("rawtypes")
    ArgumentCaptor<RedisScript> script = ArgumentCaptor.forClass(RedisScript.class);
    verify(redis)
        .execute(script.capture(), eq(List.of("clipmind:chat:history:7:task")), anyString());
    String lua = script.getValue().getScriptAsString();
    assertTrue(lua.contains("LTRIM"));
    assertTrue(lua.contains("-10,-1"));
    assertTrue(lua.contains("86400"));
  }

  @Test
  void redisMemoryReadsTenTurnsAndDeserializes() {
    var redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    ListOperations<String, String> list = mock(ListOperations.class);
    when(redis.opsForList()).thenReturn(list);
    when(list.range("clipmind:chat:history:1:task", -10, -1))
        .thenReturn(List.of("{\"question\":\"q\",\"answer\":\"a\"}"));
    assertEquals(
        "a",
        new RedisChatMemoryService(redis, new ObjectMapper())
            .history(1, "task")
            .get(0)
            .get("answer"));
  }

  @Test
  void streamSendsSourcesDeltasDoneThenRemembersCompletedAnswer() throws Exception {
    var rag = mock(HybridRagService.class);
    var memory = mock(ChatMemoryService.class);
    var emitter = mock(SseEmitter.class);
    when(memory.history(1, "t")).thenReturn(List.of());
    doAnswer(
            invocation -> {
              java.util.function.Consumer<List<Map<String, Object>>> sources =
                  invocation.getArgument(3);
              java.util.function.Consumer<String> delta = invocation.getArgument(4);
              sources.accept(List.of());
              delta.accept("答案包含原文依据😀");
              return new HybridRagService.Answer("答案包含原文依据😀", List.of());
            })
        .when(rag)
        .streamAnswer(eq("t"), eq("q"), eq(List.of()), any(), any());
    new ChatStreamService(rag, memory).stream(1, "t", "q", emitter, new AtomicBoolean());
    verify(emitter, times(3)).send(any(SseEmitter.SseEventBuilder.class));
    verify(memory).append(1, "t", "q", "答案包含原文依据😀");
    verify(emitter).complete();
  }

  @Test
  void disconnectedStreamDoesNotWritePartialMemory() {
    var rag = mock(HybridRagService.class);
    var memory = mock(ChatMemoryService.class);
    var emitter = mock(SseEmitter.class);
    new ChatStreamService(rag, memory).stream(1, "t", "q", emitter, new AtomicBoolean(true));
    verify(memory, never()).append(anyLong(), any(), any(), any());
    verifyNoInteractions(emitter, rag);
  }

  @Test
  void streamFailureSendsErrorWithoutRememberingIt() throws Exception {
    var rag = mock(HybridRagService.class);
    var memory = mock(ChatMemoryService.class);
    var emitter = mock(SseEmitter.class);
    when(rag.streamAnswer(any(), any(), any(), any(), any()))
        .thenThrow(new IllegalStateException());
    new ChatStreamService(rag, memory).stream(1, "t", "q", emitter, new AtomicBoolean());
    verify(emitter).send(any(SseEmitter.SseEventBuilder.class));
    verify(emitter).complete();
    verify(memory, never()).append(anyLong(), any(), any(), any());
  }
}
