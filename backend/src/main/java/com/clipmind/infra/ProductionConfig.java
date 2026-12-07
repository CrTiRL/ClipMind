package com.clipmind.infra;

import io.minio.MinioClient;
import org.mybatis.spring.annotation.MapperScan;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;

@Configuration
@Profile("prod")
@MapperScan("com.clipmind.infra")
public class ProductionConfig {
  @Bean(destroyMethod = "shutdown")
  RedissonClient redissonClient(
      @Value("${spring.data.redis.host}") String host,
      @Value("${spring.data.redis.port}") int port) {
    Config config = new Config();
    config.setLockWatchdogTimeout(30_000);
    config.useSingleServer().setAddress("redis://" + host + ":" + port);
    return Redisson.create(config);
  }

  @Bean
  MinioClient minioClient(
      @Value("${clipmind.minio.endpoint}") String endpoint,
      @Value("${clipmind.minio.access-key}") String key,
      @Value("${clipmind.minio.secret-key}") String secret) {
    return MinioClient.builder().endpoint(endpoint).credentials(key, secret).build();
  }
}
