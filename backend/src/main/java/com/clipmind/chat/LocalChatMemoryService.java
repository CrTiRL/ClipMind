package com.clipmind.chat;

import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!prod")
public class LocalChatMemoryService implements ChatMemoryService {
  private final Map<String, Deque<Map<String, String>>> sessions = new HashMap<>();
  private final Map<String, Long> expiry = new HashMap<>();

  public synchronized List<Map<String, String>> history(long user, String task) {
    String key = user + ":" + task;
    if (expiry.getOrDefault(key, 0L) < System.currentTimeMillis()) sessions.remove(key);
    return List.copyOf(sessions.getOrDefault(key, new ArrayDeque<>()));
  }

  public synchronized void append(long user, String task, String question, String answer) {
    history(user, task);
    String key = user + ":" + task;
    Deque<Map<String, String>> turns = sessions.computeIfAbsent(key, k -> new ArrayDeque<>());
    turns.add(Map.of("question", question, "answer", answer));
    while (turns.size() > 10) turns.removeFirst();
    expiry.put(key, System.currentTimeMillis() + 86_400_000);
  }
}
