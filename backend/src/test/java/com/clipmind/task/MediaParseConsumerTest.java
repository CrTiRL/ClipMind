package com.clipmind.task;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.clipmind.ai.AiGateway;
import com.clipmind.domain.*;
import com.clipmind.rag.HybridRagService;
import com.clipmind.upload.*;
import java.io.ByteArrayInputStream;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.redisson.api.*;
import org.springframework.dao.DuplicateKeyException;

class MediaParseConsumerTest {
  TaskRepository tasks;
  UploadState state;
  StorageService storage;
  AiGateway ai;
  HybridRagService rag;
  RedissonClient redisson;
  RLock lock;
  MediaParseConsumer consumer;
  final String md5 = "a".repeat(32);
  MediaTask task;
  MediaResult result;

  @BeforeEach
  void setup() throws Exception {
    tasks = mock(TaskRepository.class);
    state = mock(UploadState.class);
    storage = mock(StorageService.class);
    ai = mock(AiGateway.class);
    rag = mock(HybridRagService.class);
    redisson = mock(RedissonClient.class);
    lock = mock(RLock.class);
    task = new MediaTask("task-1", 1, md5, "a.mp4", "media/" + md5, 1);
    result = new MediaResult("转写原文", List.of(), Map.of());
    when(redisson.getLock("clipmind:lock:media:" + md5)).thenReturn(lock);
    when(lock.tryLock(0, -1, TimeUnit.SECONDS)).thenReturn(true);
    when(lock.isHeldByCurrentThread()).thenReturn(true);
    when(tasks.byId(task.id)).thenReturn(Optional.of(task));
    when(storage.open(task.fileUrl)).thenReturn(new ByteArrayInputStream(new byte[] {1}));
    when(ai.transcribeAndSummarize(any())).thenReturn(result);
    consumer = new MediaParseConsumer(tasks, state, storage, ai, rag, redisson);
  }

  void run() {
    consumer.consume(new MediaMessage(task.id, md5));
  }

  @Test
  void usesWatchdogAndUnlocksAfterIndexAndCommit() throws Exception {
    run();
    var order = inOrder(lock, tasks, rag, state);
    order.verify(lock).tryLock(0, -1, TimeUnit.SECONDS);
    order.verify(tasks).byId(task.id);
    order.verify(tasks).status(task.id, 2, null);
    order.verify(state).cacheStatus(task.id, 2);
    order.verify(rag).index(task.id, result.transcription());
    order.verify(tasks).complete(task.id, result);
    order.verify(state).cacheStatus(task.id, 3);
    order.verify(lock).isHeldByCurrentThread();
    order.verify(lock).unlock();
  }

  @Test
  void completedDeliveryIsIdempotent() {
    task.status = 3;
    run();
    verifyNoInteractions(ai, rag, storage);
    verify(tasks, never()).complete(any(), any());
    verify(lock).unlock();
  }

  @Test
  void busyLockThrowsForMqRetry() throws Exception {
    when(lock.tryLock(0, -1, TimeUnit.SECONDS)).thenReturn(false);
    when(lock.isHeldByCurrentThread()).thenReturn(false);
    assertThrows(IllegalStateException.class, this::run);
    verifyNoInteractions(ai);
    verify(lock, never()).unlock();
  }

  @Test
  void externalFailurePropagatesAndReleasesLock() {
    when(ai.transcribeAndSummarize(any())).thenThrow(new IllegalStateException("ASR failed"));
    assertThrows(IllegalStateException.class, this::run);
    verify(lock).unlock();
    verify(tasks, never()).complete(any(), any());
  }

  @Test
  void doesNotUnlockAfterOwnershipLost() {
    when(lock.isHeldByCurrentThread()).thenReturn(false);
    run();
    verify(lock, never()).unlock();
  }

  @Test
  void duplicateResultPhysicalConstraintRecoversCommittedData() {
    doThrow(new DuplicateKeyException("task_id")).when(tasks).complete(task.id, result);
    when(tasks.result(task.id)).thenReturn(Optional.of(result));
    run();
    verify(tasks).status(task.id, 3, null);
    verify(state).cacheStatus(task.id, 3);
  }

  @Test
  void duplicateWithoutCommittedResultStillRetries() {
    doThrow(new DuplicateKeyException("task_id")).when(tasks).complete(task.id, result);
    when(tasks.result(task.id)).thenReturn(Optional.empty());
    assertThrows(DuplicateKeyException.class, this::run);
    verify(lock).unlock();
  }

  @Test
  void messageHashCannotProcessAnotherTask() {
    task.fileMd5 = "b".repeat(32);
    assertThrows(IllegalArgumentException.class, this::run);
    verifyNoInteractions(ai);
    verify(lock).unlock();
  }

  @Test
  void interruptedLockRestoresInterruptFlag() throws Exception {
    when(lock.tryLock(0, -1, TimeUnit.SECONDS)).thenThrow(new InterruptedException());
    when(lock.isHeldByCurrentThread()).thenReturn(false);
    try {
      assertThrows(IllegalStateException.class, this::run);
      assertTrue(Thread.currentThread().isInterrupted());
    } finally {
      Thread.interrupted();
    }
  }
}
