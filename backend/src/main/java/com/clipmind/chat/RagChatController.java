package com.clipmind.chat;

import com.clipmind.ratelimit.RateLimit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/chat")
public class RagChatController {
  private final ChatStreamService service;

  public RagChatController(ChatStreamService service) {
    this.service = service;
  }

  public record Question(String taskId, String question) {}

  @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  @RateLimit("chat")
  public SseEmitter get(
      @RequestParam String taskId,
      @RequestParam String question,
      @RequestHeader(value = "X-User-Id", defaultValue = "1") long user) {
    return open(user, taskId, question);
  }

  @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  @RateLimit("chat")
  public SseEmitter post(
      @RequestBody Question request,
      @RequestHeader(value = "X-User-Id", defaultValue = "1") long user) {
    return open(user, request.taskId(), request.question());
  }

  private SseEmitter open(long user, String task, String question) {
    if (task == null
        || task.isBlank()
        || question == null
        || question.isBlank()
        || question.length() > 2000) throw new IllegalArgumentException("Invalid question");
    SseEmitter emitter = new SseEmitter(180_000L);
    AtomicBoolean closed = new AtomicBoolean();
    emitter.onCompletion(() -> closed.set(true));
    emitter.onTimeout(
        () -> {
          closed.set(true);
          emitter.complete();
        });
    emitter.onError(e -> closed.set(true));
    service.stream(user, task, question, emitter, closed);
    return emitter;
  }
}
