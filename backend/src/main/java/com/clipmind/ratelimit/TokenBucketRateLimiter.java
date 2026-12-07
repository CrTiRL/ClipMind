package com.clipmind.ratelimit;

public interface TokenBucketRateLimiter {
  boolean allow(String key, int capacity, double perSecond);
}
