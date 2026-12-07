package com.clipmind.chat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
@Profile("prod")
public class RedisChatMemoryService implements ChatMemoryService {
  private final StringRedisTemplate redis;
  private final ObjectMapper json;
  private static final DefaultRedisScript<Long> APPEND =
      new DefaultRedisScript<>(
          "redis.call('RPUSH',KEYS[1],ARGV[1]); redis.call('LTRIM',KEYS[1],-10,-1);"
              + " redis.call('EXPIRE',KEYS[1],86400); return 1",
          Long.class);

  public RedisChatMemoryService(StringRedisTemplate redis, ObjectMapper json) {
    this.redis = redis;
    this.json = json;
  }

  private String key(long user, String task) {
    return "clipmind:chat:history:" + user + ":" + task;
  }

  public List<Map<String, String>> history(long user, String task) {
    List<String> rows = redis.opsForList().range(key(user, task), -10, -1);
    if (rows == null) return List.of();
    return rows.stream()
        .map(
            row -> {
              try {
                return json.readValue(row, new TypeReference<Map<String, String>>() {});
              } catch (Exception e) {
                throw new IllegalStateException("Invalid chat memory", e);
              }
            })
        .toList();
  }

  public void append(long user, String task, String question, String answer) {
    try {
      redis.execute(
          APPEND,
          List.of(key(user, task)),
          json.writeValueAsString(Map.of("question", question, "answer", answer)));
    } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
