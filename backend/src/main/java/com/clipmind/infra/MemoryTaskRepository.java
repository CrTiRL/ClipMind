package com.clipmind.infra;

import com.clipmind.domain.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

@Repository
@Profile("!prod")
public class MemoryTaskRepository implements TaskRepository {
  private final Map<String, MediaTask> tasks = new ConcurrentHashMap<>();
  private final Map<String, MediaResult> results = new ConcurrentHashMap<>();

  public Optional<MediaTask> byMd5(String md5) {
    return tasks.values().stream().filter(t -> t.fileMd5.equals(md5)).findFirst();
  }

  public Optional<MediaTask> byId(String id) {
    return Optional.ofNullable(tasks.get(id));
  }

  public synchronized void insert(MediaTask task) {
    if (byMd5(task.fileMd5).isPresent()) throw new DuplicateKeyException("file_md5 already exists");
    tasks.put(task.id, task);
  }

  public synchronized void status(String id, int status, String error) {
    MediaTask task = byId(id).orElseThrow();
    task.status = status;
    task.errorMsg = error;
    task.updateTime = LocalDateTime.now();
  }

  public synchronized void updateUpload(String id, String object) {
    byId(id).orElseThrow().fileUrl = object;
    status(id, 0, null);
  }

  public synchronized boolean transition(String id, int expected, int next) {
    MediaTask task = byId(id).orElseThrow();
    if (task.status != expected) return false;
    status(id, next, null);
    return true;
  }

  public synchronized void complete(String id, MediaResult result) {
    results.put(id, result);
    status(id, 3, null);
  }

  public Optional<MediaResult> result(String id) {
    return Optional.ofNullable(results.get(id));
  }
}
