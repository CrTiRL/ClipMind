package com.clipmind.ratelimit;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!prod")
public class LocalTokenBucketRateLimiter implements TokenBucketRateLimiter {
  private record Bucket(double tokens, long time) {}

  private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

  public synchronized boolean allow(String key, int capacity, double rate) {
    long now = System.nanoTime();
    Bucket old = buckets.getOrDefault(key, new Bucket(capacity, now));
    double available = Math.min(capacity, old.tokens + Math.max(0, now - old.time) / 1e9 * rate);
    boolean allowed = available >= 1;
    buckets.put(key, new Bucket(allowed ? available - 1 : available, now));
    return allowed;
  }
}
