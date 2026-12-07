package com.clipmind.task;

import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
@RocketMQMessageListener(
    topic = "%DLQ%clipmind-media-parse-group",
    consumerGroup = "clipmind-media-dlq-group")
public class RocketDlqListener implements RocketMQListener<MediaMessage> {
  private final MediaDlqConsumer dlq;

  public RocketDlqListener(MediaDlqConsumer dlq) {
    this.dlq = dlq;
  }

  public void onMessage(MediaMessage message) {
    dlq.consume(message);
  }
}
