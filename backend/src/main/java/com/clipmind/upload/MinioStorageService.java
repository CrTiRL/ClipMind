package com.clipmind.upload;

import io.minio.*;
import io.minio.messages.*;
import jakarta.annotation.PostConstruct;
import java.io.*;
import java.util.*;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("prod")
public class MinioStorageService implements StorageService {
  private final MinioClient client;
  private final String bucket;

  public MinioStorageService(MinioClient client, @Value("${clipmind.minio.bucket}") String bucket) {
    this.client = client;
    this.bucket = bucket;
  }

  @PostConstruct
  public void configureLifecycle() throws Exception {
    if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build()))
      client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
    LifecycleRule rule =
        new LifecycleRule(
            Status.ENABLED,
            null,
            new Expiration((java.time.ZonedDateTime) null, 1, null),
            new RuleFilter("temp_chunks/"),
            "clipmind-temp-24h",
            null,
            null,
            null);
    client.setBucketLifecycle(
        SetBucketLifecycleArgs.builder()
            .bucket(bucket)
            .config(new LifecycleConfiguration(List.of(rule)))
            .build());
  }

  public void putChunk(String md5, int number, byte[] bytes) {
    try {
      client.putObject(
          PutObjectArgs.builder().bucket(bucket).object("temp_chunks/" + md5 + "/" + number).stream(
                  new ByteArrayInputStream(bytes), bytes.length, -1)
              .build());
    } catch (Exception e) {
      throw new IllegalStateException("Chunk storage failed", e);
    }
  }

  public String compose(String md5, int total) {
    String key = "media/" + md5;
    try {
      client.composeObject(
          ComposeObjectArgs.builder()
              .bucket(bucket)
              .object(key)
              .sources(
                  IntStream.range(0, total)
                      .mapToObj(
                          i ->
                              ComposeSource.builder()
                                  .bucket(bucket)
                                  .object("temp_chunks/" + md5 + "/" + i)
                                  .build())
                      .toList())
              .build());
      return key;
    } catch (Exception e) {
      throw new IllegalStateException("Composition failed", e);
    }
  }

  public InputStream open(String key) {
    try {
      return client.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build());
    } catch (Exception e) {
      throw new IllegalStateException("Object read failed", e);
    }
  }
}
