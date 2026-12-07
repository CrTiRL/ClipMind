package com.clipmind.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class RetryExecutorTest {
  @Test
  void retriesWithOneTwoFourSecondBackoff() {
    List<Long> waits = new ArrayList<>();
    AtomicInteger calls = new AtomicInteger();
    String result =
        new RetryExecutor(waits::add)
            .call(
                () -> {
                  if (calls.incrementAndGet() < 4) throw new IllegalStateException();
                  return "ok";
                });
    assertEquals("ok", result);
    assertEquals(List.of(1000L, 2000L, 4000L), waits);
    assertEquals(4, calls.get());
  }

  @Test
  void stopsAfterThreeRetries() {
    AtomicInteger calls = new AtomicInteger();
    assertThrows(
        IllegalStateException.class,
        () ->
            new RetryExecutor(millis -> {})
                .call(
                    () -> {
                      calls.incrementAndGet();
                      throw new IllegalStateException();
                    }));
    assertEquals(4, calls.get());
  }

  @Test
  void successfulCallDoesNotSleep() {
    assertEquals(
        "ok",
        new RetryExecutor(
                millis -> {
                  throw new AssertionError();
                })
            .call(() -> "ok"));
  }

  @Test
  void interruptionRestoresFlagAndDoesNotRetry() {
    try {
      assertThrows(
          IllegalStateException.class,
          () ->
              new RetryExecutor()
                  .call(
                      () -> {
                        throw new InterruptedException();
                      }));
      assertTrue(Thread.currentThread().isInterrupted());
    } finally {
      Thread.interrupted();
    }
  }
}
