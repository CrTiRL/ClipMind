package com.clipmind.ratelimit;

import java.lang.annotation.*;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimit {
  String value();

  int capacity() default 5;

  double perSecond() default 1;
}
