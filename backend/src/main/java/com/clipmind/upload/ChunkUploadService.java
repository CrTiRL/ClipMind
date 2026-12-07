package com.clipmind.upload;

import com.clipmind.domain.*;
import java.io.*;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

@Service
public class ChunkUploadService {
  public static final int CHUNK_SIZE = 5 * 1024 * 1024;
  private static final java.util.concurrent.ScheduledThreadPoolExecutor RENEWER =
      new java.util.concurrent.ScheduledThreadPoolExecutor(
          1,
          r -> {
            Thread t = new Thread(r, "clipmind-merge-renewer");
            t.setDaemon(true);
            return t;
          });

  static {
    RENEWER.setRemoveOnCancelPolicy(true);
  }

  private final TaskRepository tasks;
  private final UploadState state;
  private final StorageService storage;

  public ChunkUploadService(TaskRepository tasks, UploadState state, StorageService storage) {
    this.tasks = tasks;
    this.state = state;
    this.storage = storage;
  }

  public record Check(boolean instant, String taskId, Set<Integer> uploaded) {}

  public static String md5(String value) {
    if (value == null || !value.matches("[a-fA-F0-9]{32}"))
      throw new IllegalArgumentException("MD5 must contain 32 hex characters");
    return value.toLowerCase(Locale.ROOT);
  }

  public Check check(String hash) {
    String md5 = md5(hash);
    Optional<MediaTask> task = tasks.byMd5(md5);
    boolean instant = task.filter(t -> t.status != 5 && t.fileUrl != null).isPresent();
    return new Check(instant, task.map(t -> t.id).orElse(null), state.chunks(md5));
  }

  public void chunk(String hash, int number, String chunkMd5, byte[] data) {
    String md5 = md5(hash);
    if (number < 0 || number >= 10000 || data.length == 0 || data.length > CHUNK_SIZE)
      throw new IllegalArgumentException("Invalid chunk number or size");
    if (!DigestUtils.md5DigestAsHex(data).equals(md5(chunkMd5)))
      throw new IllegalArgumentException("Chunk MD5 mismatch");
    storage.putChunk(
        md5, number,
        data); // Commit object first: an acknowledged Redis member always has durable bytes.
    state.addChunk(md5, number);
  }

  public MediaTask merge(String hash, int total, String fileName, long userId) {
    String md5 = md5(hash);
    if (total < 1
        || total > 10000
        || fileName == null
        || fileName.isBlank()
        || fileName.length() > 255) throw new IllegalArgumentException("Invalid merge metadata");
    String token = UUID.randomUUID().toString();
    if (!state.acquireMerge(md5, token))
      throw new ConflictException("Merge already running; retry check");
    java.util.concurrent.atomic.AtomicBoolean leaseLost =
        new java.util.concurrent.atomic.AtomicBoolean();
    var heartbeat =
        RENEWER.scheduleAtFixedRate(
            () -> {
              try {
                if (!state.renewMerge(md5, token)) leaseLost.set(true);
              } catch (RuntimeException e) {
                leaseLost.set(true);
              }
            },
            30,
            30,
            java.util.concurrent.TimeUnit.SECONDS);
    MediaTask task = null;
    try {
      task = tasks.byMd5(md5).orElse(null);
      if (task != null && task.fileUrl != null && task.status != 5) return task;
      Set<Integer> uploaded = state.chunks(md5);
      if (uploaded.size() != total
          || !java.util.stream.IntStream.range(0, total).allMatch(uploaded::contains))
        throw new IllegalArgumentException("Chunks incomplete");
      if (task == null) {
        task = new MediaTask(UUID.randomUUID().toString(), userId, md5, fileName, null, 0);
        try {
          tasks.insert(task);
        } catch (DuplicateKeyException e) {
          return tasks.byMd5(md5).orElseThrow(() -> e);
        }
      }
      String object = storage.compose(md5, total);
      try (InputStream input = storage.open(object)) {
        if (!DigestUtils.md5DigestAsHex(input).equals(md5))
          throw new IllegalArgumentException("Merged file MD5 mismatch");
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      task.fileUrl = object;
      if (leaseLost.get() || !state.renewMerge(md5, token))
        throw new ConflictException("Merge lease lost; retry check");
      // Persist the verified object URL along with status (SQL adapter updates this field).
      tasks.updateUpload(task.id, object);
      return tasks.byId(task.id).orElseThrow();
    } catch (RuntimeException e) {
      if (task != null) tasks.status(task.id, 5, "Merge failed: " + e.getMessage());
      throw e; // Leave chunks intact for retry and lifecycle cleanup.
    } finally {
      heartbeat.cancel(false);
      state.releaseMerge(md5, token);
    }
  }

  public static class ConflictException extends RuntimeException {
    public ConflictException(String message) {
      super(message);
    }
  }
}
