package com.clipmind.ratelimit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.clipmind.web.GlobalExceptionHandler;
import java.util.List;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;

class RateLimitTest {
  @Test
  void redisAllowsOnlyLuaOne() {
    var redis = mock(StringRedisTemplate.class);
    when(redis.execute(
            any(RedisScript.class), eq(List.of("clipmind:rate:analyze:1")), eq("5"), eq("1.0")))
        .thenReturn(1L, 0L);
    var limiter = new RedisTokenBucketRateLimiter(redis);
    assertTrue(limiter.allow("analyze:1", 5, 1));
    assertFalse(limiter.allow("analyze:1", 5, 1));
  }

  @Test
  void redisNullDoesNotFailOpen() {
    assertFalse(new RedisTokenBucketRateLimiter(mock(StringRedisTemplate.class)).allow("u", 5, 1));
  }

  @Test
  void localBucketHonorsCapacityAndUserIsolation() {
    var limiter = new LocalTokenBucketRateLimiter();
    assertTrue(limiter.allow("one", 2, 0));
    assertTrue(limiter.allow("one", 2, 0));
    assertFalse(limiter.allow("one", 2, 0));
    assertTrue(limiter.allow("two", 2, 0));
  }

  @Test
  void aspectAllowsAdmittedRequest() throws Throwable {
    var limiter = mock(TokenBucketRateLimiter.class);
    when(limiter.allow("test:system", 5, 1)).thenReturn(true);
    var point = mock(ProceedingJoinPoint.class);
    when(point.proceed()).thenReturn("ok");
    var annotation = Fixture.class.getMethod("limited").getAnnotation(RateLimit.class);
    assertEquals("ok", new RateLimitAspect(limiter).apply(point, annotation));
  }

  @Test
  void aspectRejectsBeforeMethodExecution() throws Throwable {
    var limiter = mock(TokenBucketRateLimiter.class);
    var point = mock(ProceedingJoinPoint.class);
    var annotation = Fixture.class.getMethod("limited").getAnnotation(RateLimit.class);
    assertThrows(
        RateLimitAspect.RateLimitException.class,
        () -> new RateLimitAspect(limiter).apply(point, annotation));
    verify(point, never()).proceed();
  }

  @Test
  void handlerMapsLimitToHttp429() throws Exception {
    MockMvcBuilders.standaloneSetup(new Fixture())
        .setControllerAdvice(new GlobalExceptionHandler())
        .build()
        .perform(get("/limited"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string("Retry-After", "1"))
        .andExpect(jsonPath("$.error").exists());
  }

  @RestController
  static class Fixture {
    @GetMapping("/limited")
    @RateLimit("test")
    public String limited() {
      throw new RateLimitAspect.RateLimitException();
    }
  }
}
