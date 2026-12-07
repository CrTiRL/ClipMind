package com.clipmind.infra;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.clipmind.task.*;
import com.clipmind.upload.*;
import io.minio.*;
import java.time.Duration;
import java.util.*;
import org.apache.rocketmq.client.producer.*;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.*;
import org.springframework.data.redis.core.script.RedisScript;

class ProductionAdaptersTest {
  @Test
  void minioWritesCorrectTemporaryPath() throws Exception {
    var client = mock(MinioClient.class);
    var service = new MinioStorageService(client, "clipmind");
    byte[] data = {1, 2};
    service.putChunk("a".repeat(32), 2, data);
    var args = ArgumentCaptor.forClass(PutObjectArgs.class);
    verify(client).putObject(args.capture());
    assertEquals("clipmind", args.getValue().bucket());
    assertEquals("temp_chunks/" + "a".repeat(32) + "/2", args.getValue().object());
    assertEquals(2, args.getValue().objectSize());
  }

  @Test
  void minioComposeUsesOrderedChunkSources() throws Exception {
    var client = mock(MinioClient.class);
    var service = new MinioStorageService(client, "clipmind");
    assertEquals("media/hash", service.compose("hash", 3));
    var args = ArgumentCaptor.forClass(ComposeObjectArgs.class);
    verify(client).composeObject(args.capture());
    assertEquals(
        List.of("temp_chunks/hash/0", "temp_chunks/hash/1", "temp_chunks/hash/2"),
        args.getValue().sources().stream().map(ComposeSource::object).toList());
  }

  @Test
  void lifecycleCreatesBucketAndExpiresOnlyTempPrefix() throws Exception {
    var client = mock(MinioClient.class);
    new MinioStorageService(client, "clipmind").configureLifecycle();
    verify(client).makeBucket(any());
    var args = ArgumentCaptor.forClass(SetBucketLifecycleArgs.class);
    verify(client).setBucketLifecycle(args.capture());
    var rule = args.getValue().config().rules().get(0);
    assertEquals(1, rule.expiration().days());
    assertEquals("temp_chunks/", rule.filter().prefix());
  }

  @Test
  void redisReadsSetAndUsesCanonicalKey() {
    var redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    SetOperations<String, String> sets = mock(SetOperations.class);
    when(redis.opsForSet()).thenReturn(sets);
    when(sets.members("clipmind:upload:chunks:hash")).thenReturn(Set.of("0", "2"));
    assertEquals(Set.of(0, 2), new RedisUploadState(redis).chunks("hash"));
  }

  @Test
  void redisAcknowledgementAddsAndExpiresAtomically() {
    var redis = mock(StringRedisTemplate.class);
    new RedisUploadState(redis).addChunk("hash", 2);
    @SuppressWarnings("rawtypes")
    var script = ArgumentCaptor.forClass(RedisScript.class);
    verify(redis).execute(script.capture(), eq(List.of("clipmind:upload:chunks:hash")), eq("2"));
    String lua = script.getValue().getScriptAsString();
    assertTrue(lua.contains("SADD"));
    assertTrue(lua.contains("EXPIRE"));
    assertTrue(lua.contains("86400"));
  }

  @Test
  void redisMergeUsesSetNxAndTokenCheckedRelease() {
    var redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    ValueOperations<String, String> values = mock(ValueOperations.class);
    when(redis.opsForValue()).thenReturn(values);
    when(values.setIfAbsent("clipmind:merge:lock:hash", "owner", Duration.ofMinutes(5)))
        .thenReturn(true);
    var state = new RedisUploadState(redis);
    assertTrue(state.acquireMerge("hash", "owner"));
    state.releaseMerge("hash", "owner");
    verify(redis)
        .execute(any(RedisScript.class), eq(List.of("clipmind:merge:lock:hash")), eq("owner"));
  }

  @Test
  void mqSyncSendMustConfirmSendOk() {
    var template = mock(RocketMQTemplate.class);
    var message = new MediaMessage("task", "a".repeat(32));
    var result = new SendResult();
    result.setSendStatus(SendStatus.SEND_OK);
    when(template.syncSend(MediaTaskProducer.TOPIC, message, 3000)).thenReturn(result);
    new MediaTaskProducer(template).publish(message);
    verify(template).syncSend(MediaTaskProducer.TOPIC, message, 3000);
  }

  @Test
  void mqUncertainPersistenceIsNotAcknowledged() {
    var template = mock(RocketMQTemplate.class);
    var message = new MediaMessage("task", "a".repeat(32));
    var result = new SendResult();
    result.setSendStatus(SendStatus.FLUSH_DISK_TIMEOUT);
    when(template.syncSend(MediaTaskProducer.TOPIC, message, 3000)).thenReturn(result);
    assertThrows(
        IllegalStateException.class, () -> new MediaTaskProducer(template).publish(message));
  }
}
