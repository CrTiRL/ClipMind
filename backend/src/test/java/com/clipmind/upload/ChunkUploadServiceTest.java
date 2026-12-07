package com.clipmind.upload;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.clipmind.domain.*;
import com.clipmind.infra.*;
import java.io.ByteArrayInputStream;
import java.util.*;
import org.junit.jupiter.api.*;
import org.mockito.*;
import org.springframework.util.DigestUtils;

class ChunkUploadServiceTest {
  final byte[] bytes = "hello ClipMind".getBytes(java.nio.charset.StandardCharsets.UTF_8);
  final String md5 = DigestUtils.md5DigestAsHex(bytes);
  MemoryTaskRepository tasks;
  UploadState state;
  StorageService storage;
  ChunkUploadService service;

  @BeforeEach
  void setup() {
    tasks = new MemoryTaskRepository();
    state = spy(new MemoryUploadState());
    storage = mock(StorageService.class);
    service = new ChunkUploadService(tasks, state, storage);
  }

  void ready() {
    state.addChunk(md5, 0);
    when(storage.compose(md5, 1)).thenReturn("media/" + md5);
    when(storage.open("media/" + md5)).thenAnswer(i -> new ByteArrayInputStream(bytes));
  }

  @Test
  void newCheckHasNoInstantOrChunks() {
    var check = service.check(md5);
    assertFalse(check.instant());
    assertTrue(check.uploaded().isEmpty());
    assertNull(check.taskId());
  }

  @Test
  void checkReturnsResumeDifferenceInput() {
    state.addChunk(md5, 2);
    assertEquals(Set.of(2), service.check(md5).uploaded());
  }

  @Test
  void chunkObjectMustBeWrittenBeforeRedis() {
    service.chunk(md5, 0, md5, bytes);
    InOrder order = inOrder(storage, state);
    order.verify(storage).putChunk(md5, 0, bytes);
    order.verify(state).addChunk(md5, 0);
  }

  @Test
  void corruptedChunkNeverWrites() {
    assertThrows(
        IllegalArgumentException.class, () -> service.chunk(md5, 0, "0".repeat(32), bytes));
    verifyNoInteractions(storage);
    assertTrue(state.chunks(md5).isEmpty());
  }

  @Test
  void storageFailureNeverAcknowledgesChunk() {
    doThrow(new IllegalStateException()).when(storage).putChunk(anyString(), anyInt(), any());
    assertThrows(IllegalStateException.class, () -> service.chunk(md5, 0, md5, bytes));
    assertTrue(state.chunks(md5).isEmpty());
  }

  @Test
  void rejectsTraversalHashes() {
    assertThrows(IllegalArgumentException.class, () -> service.check("../secret"));
  }

  @Test
  void rejectsNegativeChunk() {
    assertThrows(IllegalArgumentException.class, () -> service.chunk(md5, -1, md5, bytes));
  }

  @Test
  void rejectsEmptyChunk() {
    assertThrows(IllegalArgumentException.class, () -> service.chunk(md5, 0, md5, new byte[0]));
  }

  @Test
  void mergeVerifiesAndBecomesInstant() {
    ready();
    var task = service.merge(md5, 1, "demo.mp4", 1);
    assertEquals(0, task.status);
    assertEquals("media/" + md5, task.fileUrl);
    assertTrue(service.check(md5).instant());
  }

  @Test
  void repeatedMergeDoesNotComposeAgain() {
    ready();
    var first = service.merge(md5, 1, "demo.mp4", 1);
    var second = service.merge(md5, 1, "demo.mp4", 1);
    assertEquals(first.id, second.id);
    verify(storage, times(1)).compose(md5, 1);
  }

  @Test
  void incompleteSetCannotMerge() {
    state.addChunk(md5, 1);
    assertThrows(IllegalArgumentException.class, () -> service.merge(md5, 1, "demo.mp4", 1));
    verifyNoInteractions(storage);
  }

  @Test
  void mergeLockPreventsConcurrentCompose() {
    state.acquireMerge(md5, "other");
    assertThrows(
        ChunkUploadService.ConflictException.class, () -> service.merge(md5, 1, "demo.mp4", 1));
    verifyNoInteractions(storage);
  }

  @Test
  void mergeMd5FailureKeepsChunksAndSupportsRetry() {
    ready();
    when(storage.open("media/" + md5)).thenReturn(new ByteArrayInputStream(new byte[] {1}));
    assertThrows(IllegalArgumentException.class, () -> service.merge(md5, 1, "demo.mp4", 1));
    assertEquals(5, tasks.byMd5(md5).orElseThrow().status);
    assertFalse(service.check(md5).instant());
    assertEquals(Set.of(0), state.chunks(md5));
    when(storage.open("media/" + md5)).thenAnswer(i -> new ByteArrayInputStream(bytes));
    assertEquals(0, service.merge(md5, 1, "demo.mp4", 1).status);
  }

  @Test
  void mergeCompositionFailureReleasesOwnedLock() {
    ready();
    when(storage.compose(md5, 1)).thenThrow(new IllegalStateException());
    assertThrows(IllegalStateException.class, () -> service.merge(md5, 1, "a.mp4", 1));
    verify(state).releaseMerge(eq(md5), anyString());
    assertTrue(state.acquireMerge(md5, "new"));
  }

  @Test
  void lockCannotBeReleasedByAnotherOwner() {
    assertTrue(state.acquireMerge(md5, "first"));
    state.releaseMerge(md5, "second");
    assertFalse(state.acquireMerge(md5, "third"));
  }

  @Test
  void mergesUppercaseHashCanonically() {
    ready();
    assertEquals(md5, service.merge(md5.toUpperCase(Locale.ROOT), 1, "a.mp4", 1).fileMd5);
  }

  @Test
  void leaseLossCannotPublishAnUnfencedObject() {
    ready();
    doReturn(false).when(state).renewMerge(eq(md5), anyString());
    assertThrows(
        ChunkUploadService.ConflictException.class, () -> service.merge(md5, 1, "a.mp4", 1));
    assertEquals(5, tasks.byMd5(md5).orElseThrow().status);
  }

  @Test
  void onlyCurrentOwnerCanRenew() {
    state.acquireMerge(md5, "first");
    assertFalse(state.renewMerge(md5, "other"));
    assertTrue(state.renewMerge(md5, "first"));
  }
}
