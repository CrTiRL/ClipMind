package com.clipmind.task;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.clipmind.domain.*;
import com.clipmind.infra.*;
import org.junit.jupiter.api.*;

class MediaTaskServiceTest {
  MemoryTaskRepository tasks;
  MemoryUploadState state;
  TaskPublisher publisher;
  TaskAdmission admission;
  MediaTaskService service;
  MediaTask task;

  @BeforeEach
  void setup() {
    tasks = new MemoryTaskRepository();
    state = new MemoryUploadState();
    publisher = mock(TaskPublisher.class);
    admission = mock(TaskAdmission.class);
    service = new MediaTaskService(tasks, state, publisher, admission);
    task = new MediaTask("task", 1, "a".repeat(32), "test.mp4", "media/a", 0);
    tasks.insert(task);
  }

  @Test
  void submitsGlobalTaskIdImmediatelyAfterPublishing() {
    assertEquals("task", service.analyze(task.fileMd5));
    verify(publisher).publish(new MediaMessage(task.id, task.fileMd5));
    assertEquals(1, task.status);
    assertEquals(1, state.cachedStatus(task.id));
  }

  @Test
  void duplicateSubmissionDoesNotConsumeRateTokenOrPublish() {
    service.analyze(task.fileMd5);
    service.analyze(task.fileMd5);
    verify(admission, times(1)).check();
    verify(publisher, times(1)).publish(any());
  }

  @Test
  void publishFailureRollsBackQueueClaimForRetry() {
    doThrow(new IllegalStateException()).when(publisher).publish(any());
    assertThrows(IllegalStateException.class, () -> service.analyze(task.fileMd5));
    assertEquals(0, task.status);
    assertTrue(state.claimAnalysis(task.fileMd5, "new"));
  }

  @Test
  void rejectsMergeFailedTask() {
    task.status = 5;
    assertThrows(IllegalArgumentException.class, () -> service.analyze(task.fileMd5));
    verifyNoInteractions(publisher, admission);
  }

  @Test
  void statusReflectsDurableFailureEvenWithOldCache() {
    state.cacheStatus(task.id, 2);
    tasks.status(task.id, 4, "failed");
    var response = service.status(task.id);
    assertEquals(4, response.get("status"));
    assertEquals("failed", response.get("error"));
  }

  @Test
  void statusForMissingTaskIsNotFound() {
    assertThrows(java.util.NoSuchElementException.class, () -> service.status("missing"));
  }

  @Test
  void rateLimitFailureDoesNotQueueTask() {
    doThrow(new com.clipmind.ratelimit.RateLimitAspect.RateLimitException())
        .when(admission)
        .check();
    assertThrows(
        com.clipmind.ratelimit.RateLimitAspect.RateLimitException.class,
        () -> service.analyze(task.fileMd5));
    assertEquals(0, task.status);
    verifyNoInteractions(publisher);
  }
}
