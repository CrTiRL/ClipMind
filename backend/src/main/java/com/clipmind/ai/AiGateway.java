package com.clipmind.ai;

import com.clipmind.domain.MediaResult;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public interface AiGateway {
  MediaResult transcribeAndSummarize(Path media);

  String answer(String question, String context, List<Map<String, String>> history);

  default String streamAnswer(
      String question,
      String context,
      List<Map<String, String>> history,
      java.util.function.Consumer<String> delta) {
    String answer = answer(question, context, history);
    int[] points = answer.codePoints().toArray();
    for (int i = 0; i < points.length; i += 16)
      delta.accept(new String(points, i, Math.min(16, points.length - i)));
    return answer;
  }
}
