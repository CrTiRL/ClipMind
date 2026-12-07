package com.clipmind.ratelimit;

import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
public class RedisTokenBucketRateLimiter implements TokenBucketRateLimiter {
  private final StringRedisTemplate redis;
  private final DefaultRedisScript<Long> script = new DefaultRedisScript<>();

  public RedisTokenBucketRateLimiter(StringRedisTemplate redis) {
    this.redis = redis;
    script.setLocation(new ClassPathResource("lua/token_bucket.lua"));
    script.setResultType(Long.class);
  }

  public boolean allow(String key, int capacity, double rate) {
    return Long.valueOf(1)
        .equals(
            redis.execute(
                script,
                List.of("clipmind:rate:" + key),
                String.valueOf(capacity),
                String.valueOf(rate)));
  }
}
