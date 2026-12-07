package com.clipmind.task;

import com.clipmind.ratelimit.RateLimit;
import org.springframework.stereotype.Service;

@Service
public class TaskAdmission {
  @RateLimit(value = "analyze", capacity = 5, perSecond = 1)
  public void check() {}
}
