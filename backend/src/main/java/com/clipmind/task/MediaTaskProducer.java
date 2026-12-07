package com.clipmind.task;

import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
public class MediaTaskProducer implements TaskPublisher {
  public static final String TOPIC = "clipmind-media-parse-topic";
  private final RocketMQTemplate template;

  public MediaTaskProducer(RocketMQTemplate template) {
    this.template = template;
  }

  public void publish(MediaMessage message) {
    var result = template.syncSend(TOPIC, message, 3000);
    if (result.getSendStatus() != SendStatus.SEND_OK)
      throw new IllegalStateException("Broker did not confirm message persistence");
  }
}
