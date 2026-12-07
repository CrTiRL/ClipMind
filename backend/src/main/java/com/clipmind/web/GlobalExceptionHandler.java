package com.clipmind.web;

import com.clipmind.ratelimit.RateLimitAspect.RateLimitException;
import com.clipmind.upload.ChunkUploadService.ConflictException;
import java.util.*;
import org.slf4j.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
public class GlobalExceptionHandler {
  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(RateLimitException.class)
  ResponseEntity<?> rate(RateLimitException e) {
    return ResponseEntity.status(429)
        .header("Retry-After", "1")
        .body(Map.of("error", e.getMessage()));
  }

  @ExceptionHandler(ConflictException.class)
  ResponseEntity<?> conflict(ConflictException e) {
    return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<?> invalid(IllegalArgumentException e) {
    return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
  }

  @ExceptionHandler(NoSuchElementException.class)
  ResponseEntity<?> missing(NoSuchElementException e) {
    return ResponseEntity.status(404).body(Map.of("error", "Task or result not found"));
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<?> failure(Exception e) {
    log.error("Request failed", e);
    return ResponseEntity.internalServerError().body(Map.of("error", "服务暂不可用，请稍后重试"));
  }
}
