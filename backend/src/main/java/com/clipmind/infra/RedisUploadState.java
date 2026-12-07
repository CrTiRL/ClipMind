package com.clipmind.infra;

import com.clipmind.upload.UploadState;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
public class RedisUploadState implements UploadState {
  private final StringRedisTemplate redis;
  private static final DefaultRedisScript<Long> RELEASE =
      new DefaultRedisScript<>(
          "if redis.call('GET',KEYS[1])==ARGV[1] then return redis.call('DEL',KEYS[1]) else return"
              + " 0 end",
          Long.class);

  public RedisUploadState(StringRedisTemplate redis) {
    this.redis = redis;
  }

  private String key(String md5) {
    return "clipmind:upload:chunks:" + md5;
  }

  public Set<Integer> chunks(String md5) {
    Set<String> set = redis.opsForSet().members(key(md5));
    return set == null ? Set.of() : set.stream().map(Integer::valueOf).collect(Collectors.toSet());
  }

  public void addChunk(String md5, int number) {
    redis.execute(
        new DefaultRedisScript<>(
            "redis.call('SADD',KEYS[1],ARGV[1]); redis.call('EXPIRE',KEYS[1],86400); return 1",
            Long.class),
        List.of(key(md5)),
        String.valueOf(number));
  }

  public boolean acquireMerge(String md5, String token) {
    return Boolean.TRUE.equals(
        redis
            .opsForValue()
            .setIfAbsent("clipmind:merge:lock:" + md5, token, Duration.ofMinutes(5)));
  }

  public boolean renewMerge(String md5, String token) {
    return Long.valueOf(1)
        .equals(
            redis.execute(
                new DefaultRedisScript<>(
                    "if redis.call('GET',KEYS[1])==ARGV[1] then return"
                        + " redis.call('EXPIRE',KEYS[1],300) else return 0 end",
                    Long.class),
                List.of("clipmind:merge:lock:" + md5),
                token));
  }

  public void releaseMerge(String md5, String token) {
    redis.execute(RELEASE, List.of("clipmind:merge:lock:" + md5), token);
  }

  public void cacheStatus(String id, int status) {
    redis
        .opsForValue()
        .set("clipmind:task:status:" + id, String.valueOf(status), Duration.ofHours(24));
  }

  public Integer cachedStatus(String id) {
    String value = redis.opsForValue().get("clipmind:task:status:" + id);
    return value == null ? null : Integer.valueOf(value);
  }

  public boolean claimAnalysis(String md5, String token) {
    return Boolean.TRUE.equals(
        redis
            .opsForValue()
            .setIfAbsent("clipmind:analysis:claim:" + md5, token, Duration.ofMinutes(5)));
  }

  public void releaseAnalysis(String md5, String token) {
    redis.execute(RELEASE, List.of("clipmind:analysis:claim:" + md5), token);
  }
}
