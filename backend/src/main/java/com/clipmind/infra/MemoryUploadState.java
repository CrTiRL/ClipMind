package com.clipmind.infra;

import com.clipmind.upload.UploadState;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!prod")
public class MemoryUploadState implements UploadState {
  private record Lease(String token, long expires) {}

  private final Map<String, Set<Integer>> chunks = new ConcurrentHashMap<>();
  private final Map<String, Long> expires = new ConcurrentHashMap<>();
  private final Map<String, Lease> locks = new ConcurrentHashMap<>();
  private final Map<String, Integer> statuses = new ConcurrentHashMap<>();

  public Set<Integer> chunks(String md5) {
    if (expires.getOrDefault(md5, 0L) < System.currentTimeMillis()) {
      chunks.remove(md5);
      expires.remove(md5);
    }
    return Set.copyOf(chunks.getOrDefault(md5, Set.of()));
  }

  public void addChunk(String md5, int number) {
    chunks.computeIfAbsent(md5, k -> ConcurrentHashMap.newKeySet()).add(number);
    expires.put(md5, System.currentTimeMillis() + 86_400_000);
  }

  private synchronized boolean acquire(String key, String token) {
    Lease old = locks.get(key);
    if (old != null && old.expires > System.currentTimeMillis()) return false;
    locks.put(key, new Lease(token, System.currentTimeMillis() + 300_000));
    return true;
  }

  private synchronized void release(String key, String token) {
    Lease old = locks.get(key);
    if (old != null && old.token.equals(token)) locks.remove(key);
  }

  public boolean acquireMerge(String md5, String token) {
    return acquire("merge:" + md5, token);
  }

  public synchronized boolean renewMerge(String md5, String token) {
    String key = "merge:" + md5;
    Lease old = locks.get(key);
    if (old == null || !old.token.equals(token) || old.expires <= System.currentTimeMillis())
      return false;
    locks.put(key, new Lease(token, System.currentTimeMillis() + 300_000));
    return true;
  }

  public void releaseMerge(String md5, String token) {
    release("merge:" + md5, token);
  }

  public void cacheStatus(String id, int status) {
    statuses.put(id, status);
  }

  public Integer cachedStatus(String id) {
    return statuses.get(id);
  }

  public boolean claimAnalysis(String md5, String token) {
    return acquire("analysis:" + md5, token);
  }

  public void releaseAnalysis(String md5, String token) {
    release("analysis:" + md5, token);
  }
}
