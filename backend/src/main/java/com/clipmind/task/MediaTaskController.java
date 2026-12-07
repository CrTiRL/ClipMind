package com.clipmind.task;

import com.clipmind.domain.MediaResult;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tasks")
public class MediaTaskController {
  private final MediaTaskService service;

  public MediaTaskController(MediaTaskService service) {
    this.service = service;
  }

  public record Analyze(String fileMd5) {}

  @PostMapping("/analyze")
  public Map<String, String> analyze(@RequestBody Analyze body) {
    return Map.of("taskId", service.analyze(body.fileMd5()));
  }

  @GetMapping("/{taskId}/status")
  public Map<String, Object> status(@PathVariable String taskId) {
    return service.status(taskId);
  }

  @GetMapping("/{taskId}/result")
  public MediaResult result(@PathVariable String taskId) {
    return service.result(taskId);
  }
}
