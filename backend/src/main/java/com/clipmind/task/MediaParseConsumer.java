package com.clipmind.task;

import com.clipmind.ai.AiGateway;
import com.clipmind.domain.*;
import com.clipmind.rag.HybridRagService;
import com.clipmind.upload.*;
import java.io.InputStream;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReentrantLock;
import org.redisson.api.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

@Service
public class MediaParseConsumer {
  private final TaskRepository tasks;
  private final UploadState state;
  private final StorageService storage;
  private final AiGateway ai;
  private final HybridRagService rag;
  private final RedissonClient redisson;
  private final ConcurrentMap<String, ReentrantLock> localLocks = new ConcurrentHashMap<>();

  public MediaParseConsumer(
      TaskRepository tasks,
      UploadState state,
      StorageService storage,
      AiGateway ai,
      HybridRagService rag,
      @Nullable RedissonClient redisson) {
    this.tasks = tasks;
    this.state = state;
    this.storage = storage;
    this.ai = ai;
    this.rag = rag;
    this.redisson = redisson;
  }

  public void consume(MediaMessage message) {
    if (message == null || message.taskId() == null)
      throw new IllegalArgumentException("Malformed media message");
    String md5 = ChunkUploadService.md5(message.fileMd5()); // Step 1: decode and validate.
    RLock lock = redisson == null ? null : redisson.getLock("clipmind:lock:media:" + md5);
    ReentrantLock local =
        lock == null ? localLocks.computeIfAbsent(md5, k -> new ReentrantLock()) : null;
    boolean acquired = false;
    Path input = null;
    try {
      acquired =
          lock != null
              ? lock.tryLock(0, -1, TimeUnit.SECONDS)
              : local.tryLock(); // Step 2: -1 enables WatchDog (30s / renew every 10s).
      if (!acquired) throw new IllegalStateException("Media is being processed; retry delivery");
      MediaTask task = tasks.byId(message.taskId()).orElseThrow();
      if (!task.fileMd5.equals(md5))
        throw new IllegalArgumentException("Task hash does not match message");
      if (task.status == 3) return; // Step 3: second idempotency barrier under lock.
      if (task.fileUrl == null || task.status == 5)
        throw new IllegalStateException("Media upload is not verified");
      tasks.status(task.id, 2, null);
      state.cacheStatus(task.id, 2);
      input = Files.createTempFile("clipmind-media-", ".bin");
      try (InputStream stream = storage.open(task.fileUrl)) {
        Files.copy(stream, input, StandardCopyOption.REPLACE_EXISTING);
      }
      MediaResult result =
          ai.transcribeAndSummarize(input); // Step 4: FFmpeg + ASR + structured summary.
      rag.index(task.id, result.transcription());
      try {
        tasks.complete(task.id, result);
      } // Step 5: transaction commits both vertical tables and status.
      catch (DuplicateKeyException duplicate) {
        if (tasks.result(task.id).isEmpty()) throw duplicate;
        tasks.status(
            task.id, 3,
            null); // A replay raced with a committed result; database uniqueness is the final
                   // barrier.
      }
      state.cacheStatus(task.id, 3);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted acquiring lock", e);
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    } finally { // Step 6: unlock only when still owned by this thread; exceptions propagate to MQ
                // retry.
      if (input != null)
        try {
          Files.deleteIfExists(input);
        } catch (Exception ignored) {
        }
      if (lock != null && lock.isHeldByCurrentThread()) lock.unlock();
      if (local != null && acquired) local.unlock();
    }
  }
}
