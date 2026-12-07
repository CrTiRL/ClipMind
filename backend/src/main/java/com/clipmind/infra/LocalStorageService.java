package com.clipmind.infra;

import com.clipmind.upload.StorageService;
import java.io.*;
import java.nio.file.*;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!prod")
public class LocalStorageService implements StorageService {
  private final Path root = Path.of("data", "objects").toAbsolutePath().normalize();

  private Path path(String key) {
    Path result = root.resolve(key).normalize();
    if (!result.startsWith(root)) throw new IllegalArgumentException("Invalid object key");
    return result;
  }

  public void putChunk(String md5, int number, byte[] bytes) {
    try {
      Path p = path("temp_chunks/" + md5 + "/" + number);
      Files.createDirectories(p.getParent());
      Files.write(p, bytes);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public String compose(String md5, int total) {
    String key = "media/" + md5;
    try {
      Path p = path(key);
      Files.createDirectories(p.getParent());
      try (OutputStream out = Files.newOutputStream(p)) {
        for (int i = 0; i < total; i++) Files.copy(path("temp_chunks/" + md5 + "/" + i), out);
      }
      return key;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public InputStream open(String key) {
    try {
      return Files.newInputStream(path(key));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
