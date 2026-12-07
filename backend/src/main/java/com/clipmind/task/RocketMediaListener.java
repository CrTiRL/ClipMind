package com.clipmind.task;

import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
@RocketMQMessageListener(
    topic = MediaTaskProducer.TOPIC,
    consumerGroup = "clipmind-media-parse-group",
    maxReconsumeTimes = 3)
public class RocketMediaListener implements RocketMQListener<MediaMessage> {
  private final MediaParseConsumer consumer;

  public RocketMediaListener(MediaParseConsumer consumer) {
    this.consumer = consumer;
  }

  public void onMessage(MediaMessage message) {
    consumer.consume(message);
  }
}
