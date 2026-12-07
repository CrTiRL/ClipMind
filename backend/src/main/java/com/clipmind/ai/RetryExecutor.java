package com.clipmind.ai;

import java.util.concurrent.Callable;
import org.springframework.stereotype.Component;

@Component
public class RetryExecutor {
  @FunctionalInterface
  public interface Sleeper {
    void sleep(long millis) throws InterruptedException;
  }

  private final Sleeper sleeper;

  public RetryExecutor() {
    this(Thread::sleep);
  }

  public RetryExecutor(Sleeper sleeper) {
    this.sleeper = sleeper;
  }

  /** Initial attempt plus at most three retries, waiting 1, 2, 4 seconds. */
  public <T> T call(Callable<T> action) {
    for (int attempt = 0; ; attempt++) {
      try {
        return action.call();
      } catch (Exception e) {
        if (e instanceof NonRetryableException) throw (NonRetryableException) e;
        if (e instanceof InterruptedException) {
          Thread.currentThread().interrupt();
          throw new IllegalStateException("Interrupted", e);
        }
        if (attempt == 3) throw new IllegalStateException("External API retries exhausted", e);
        try {
          sleeper.sleep(1000L << attempt);
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
          throw new IllegalStateException("Interrupted", interrupted);
        }
      }
    }
  }

  public static class NonRetryableException extends RuntimeException {
    public NonRetryableException(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
