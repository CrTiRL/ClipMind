package com.clipmind.task;

import com.clipmind.domain.TaskRepository;
import com.clipmind.upload.UploadState;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.time.Instant;
import java.util.Map;
import org.slf4j.*;
import org.springframework.stereotype.Service;

@Service
public class MediaDlqConsumer {
  private static final Logger log = LoggerFactory.getLogger(MediaDlqConsumer.class);
  private final TaskRepository tasks;
  private final UploadState state;
  private final ObjectMapper json;

  public MediaDlqConsumer(TaskRepository tasks, UploadState state, ObjectMapper json) {
    this.tasks = tasks;
    this.state = state;
    this.json = json;
  }

  public synchronized void consume(MediaMessage message) {
    log.error(
        "Media task exhausted MQ retries: taskId={}, md5={}", message.taskId(), message.fileMd5());
    try {
      Path logFile = Path.of("logs", "media-dlq.jsonl");
      Files.createDirectories(logFile.getParent());
      Files.writeString(
          logFile,
          json.writeValueAsString(
                  Map.of(
                      "time",
                      Instant.now().toString(),
                      "taskId",
                      message.taskId(),
                      "fileMd5",
                      message.fileMd5(),
                      "error",
                      "Retries exhausted"))
              + System.lineSeparator(),
          StandardOpenOption.CREATE,
          StandardOpenOption.APPEND);
    } catch (Exception e) {
      throw new IllegalStateException("Unable to persist disaster recovery log", e);
    }
    tasks
        .byId(message.taskId())
        .ifPresent(
            task -> {
              if (task.status != 3) {
                tasks.status(task.id, 4, "处理失败，消息重试已耗尽");
                state.cacheStatus(task.id, 4);
              }
            });
  }
}
