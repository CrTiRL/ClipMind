package com.clipmind.task;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
@Profile("!prod")
public class LocalTaskPublisher implements TaskPublisher {
  private final ApplicationEventPublisher events;
  private final MediaParseConsumer consumer;
  private final MediaDlqConsumer dlq;

  public LocalTaskPublisher(
      ApplicationEventPublisher events, MediaParseConsumer consumer, MediaDlqConsumer dlq) {
    this.events = events;
    this.consumer = consumer;
    this.dlq = dlq;
  }

  public void publish(MediaMessage message) {
    events.publishEvent(message);
  }

  @Async
  @EventListener
  public void receive(MediaMessage message) {
    for (int attempt = 0; attempt < 4; attempt++) {
      try {
        consumer.consume(message);
        return;
      } catch (RuntimeException e) {
        if (attempt == 3) {
          dlq.consume(message);
          return;
        }
      }
    }
  }
}
