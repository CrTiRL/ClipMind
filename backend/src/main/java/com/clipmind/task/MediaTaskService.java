package com.clipmind.task;

import com.clipmind.domain.*;
import com.clipmind.upload.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class MediaTaskService {
  private final TaskRepository tasks;
  private final UploadState state;
  private final TaskPublisher publisher;
  private final TaskAdmission admission;

  public MediaTaskService(
      TaskRepository tasks, UploadState state, TaskPublisher publisher, TaskAdmission admission) {
    this.tasks = tasks;
    this.state = state;
    this.publisher = publisher;
    this.admission = admission;
  }

  public String analyze(String hash) {
    String md5 = ChunkUploadService.md5(hash);
    MediaTask task = tasks.byMd5(md5).orElseThrow();
    Integer cached = state.cachedStatus(task.id);
    if (cached == null || cached.intValue() != task.status) state.cacheStatus(task.id, task.status);
    if (task.status == 1 || task.status == 2 || task.status == 3)
      return task.id; // Database is the durable source of truth when cache lags.
    if (task.fileUrl == null || task.status == 5)
      throw new IllegalArgumentException("Upload is not verified");
    String token = UUID.randomUUID().toString();
    if (!state.claimAnalysis(md5, token)) return task.id;
    int previous = task.status;
    try {
      admission.check(); // Deduplication precedes token consumption.
      if (!tasks.transition(task.id, previous, 1)) return task.id;
      try {
        publisher.publish(new MediaMessage(task.id, md5));
      } catch (RuntimeException e) {
        tasks.transition(task.id, 1, previous);
        state.cacheStatus(task.id, previous);
        throw e;
      }
      state.cacheStatus(task.id, tasks.byId(task.id).orElseThrow().status);
      return task.id;
    } finally {
      state.releaseAnalysis(md5, token);
    }
  }

  public Map<String, Object> status(String id) {
    MediaTask task = tasks.byId(id).orElseThrow();
    return Map.of(
        "taskId",
        task.id,
        "status",
        task.status,
        "error",
        task.errorMsg == null ? "" : task.errorMsg,
        "fileName",
        task.fileName);
  }

  public MediaResult result(String id) {
    return tasks.result(id).orElseThrow();
  }
}
