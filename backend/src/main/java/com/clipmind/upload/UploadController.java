package com.clipmind.upload;

import com.clipmind.domain.MediaTask;
import java.io.IOException;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/upload")
public class UploadController {
  private final ChunkUploadService service;

  public UploadController(ChunkUploadService service) {
    this.service = service;
  }

  @GetMapping("/check")
  public ChunkUploadService.Check check(@RequestParam String md5) {
    return service.check(md5);
  }

  @PostMapping("/chunk")
  public Map<String, Boolean> chunk(
      @RequestParam String md5,
      @RequestParam int chunkNumber,
      @RequestParam String chunkMd5,
      @RequestParam MultipartFile file)
      throws IOException {
    service.chunk(md5, chunkNumber, chunkMd5, file.getBytes());
    return Map.of("uploaded", true);
  }

  public record MergeRequest(String md5, int total, String fileName) {}

  @PostMapping("/merge")
  public MediaTask merge(
      @RequestBody MergeRequest body,
      @RequestHeader(value = "X-User-Id", defaultValue = "1") long userId) {
    return service.merge(body.md5(), body.total(), body.fileName(), userId);
  }
}
