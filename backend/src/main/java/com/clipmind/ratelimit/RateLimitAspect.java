package com.clipmind.ratelimit;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.*;

@Aspect
@Component
public class RateLimitAspect {
  private final TokenBucketRateLimiter limiter;

  public RateLimitAspect(TokenBucketRateLimiter limiter) {
    this.limiter = limiter;
  }

  @Around("@annotation(rule)")
  public Object apply(ProceedingJoinPoint point, RateLimit rule) throws Throwable {
    String user = "system";
    if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a) {
      user = a.getRequest().getHeader("X-User-Id");
      if (user == null) user = "1";
    }
    if (!limiter.allow(rule.value() + ":" + user, rule.capacity(), rule.perSecond()))
      throw new RateLimitException();
    return point.proceed();
  }

  public static class RateLimitException extends RuntimeException {
    public RateLimitException() {
      super("请求过于频繁，请稍后重试");
    }
  }
}
