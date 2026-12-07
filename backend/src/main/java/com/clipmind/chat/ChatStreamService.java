package com.clipmind.chat;

import com.clipmind.rag.HybridRagService;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class ChatStreamService {
  private final HybridRagService rag;
  private final ChatMemoryService memory;

  public ChatStreamService(HybridRagService rag, ChatMemoryService memory) {
    this.rag = rag;
    this.memory = memory;
  }

  @Async("applicationTaskExecutor")
  public void stream(
      long user, String task, String question, SseEmitter emitter, AtomicBoolean closed) {
    try {
      if (closed.get()) return;
      HybridRagService.Answer answer =
          rag.streamAnswer(
              task,
              question,
              memory.history(user, task),
              sources -> send(emitter, closed, "sources", sources),
              text -> send(emitter, closed, "delta", Map.of("text", text)));
      if (closed.get()) return;
      memory.append(user, task, question, answer.text());
      emitter.send(SseEmitter.event().name("done").data(Map.of("ok", true)));
      emitter.complete();
    } catch (Exception e) {
      if (!closed.get()) {
        try {
          emitter.send(SseEmitter.event().name("error").data(Map.of("error", "回答暂不可用，请重试")));
          emitter.complete();
        } catch (Exception failure) {
          emitter.completeWithError(failure);
        }
      }
    }
  }

  private void send(SseEmitter emitter, AtomicBoolean closed, String event, Object data) {
    if (closed.get()) throw new IllegalStateException("Client disconnected");
    try {
      emitter.send(SseEmitter.event().name(event).data(data));
    } catch (java.io.IOException e) {
      closed.set(true);
      throw new java.io.UncheckedIOException(e);
    }
  }
}
