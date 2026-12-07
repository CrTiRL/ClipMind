package com.clipmind.ai;

import java.io.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

@Component
public class AudioExtractor {
  public Path extract(Path source) {
    try {
      Path output = Files.createTempFile("clipmind-audio-", ".wav");
      Path log = Files.createTempFile("clipmind-ffmpeg-", ".log");
      try {
        Process p =
            new ProcessBuilder(
                    "ffmpeg",
                    "-y",
                    "-i",
                    source.toString(),
                    "-vn",
                    "-ac",
                    "1",
                    "-ar",
                    "16000",
                    output.toString())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        if (!p.waitFor(5, TimeUnit.MINUTES)) {
          p.destroyForcibly();
          throw new IllegalStateException("Audio extraction timed out");
        }
        if (p.exitValue() != 0) throw new IllegalStateException("ffmpeg could not decode media");
        return output;
      } catch (Exception e) {
        Files.deleteIfExists(output);
        throw e;
      } finally {
        Files.deleteIfExists(log);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    } catch (IOException e) {
      throw new UncheckedIOException("Install ffmpeg for real ASR", e);
    }
  }
}
