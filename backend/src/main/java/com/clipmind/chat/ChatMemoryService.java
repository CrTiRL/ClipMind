package com.clipmind.chat;

import java.util.List;
import java.util.Map;

public interface ChatMemoryService {
  List<Map<String, String>> history(long userId, String taskId);

  void append(long userId, String taskId, String question, String answer);
}
