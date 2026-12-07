package com.clipmind.rag;

import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class RecursiveTextSplitter {
  private final int max;
  private final int overlap;
  private static final String[] SEPARATORS = {"\n\n", "\n", "。", "，"};

  public RecursiveTextSplitter() {
    this(700, 100);
  }

  public RecursiveTextSplitter(int max, int overlap) {
    if (max < 2 || overlap < 0 || overlap >= max)
      throw new IllegalArgumentException("Invalid chunk bounds");
    this.max = max;
    this.overlap = overlap;
  }

  public List<String> split(String text) {
    if (text == null || text.isBlank()) return List.of();
    List<String> pieces = new ArrayList<>();
    divide(text, 0, pieces);
    List<String> chunks = new ArrayList<>();
    StringBuilder buffer = new StringBuilder();
    for (String piece : pieces) {
      if (buffer.length() + piece.length() > max && buffer.length() > 0) {
        chunks.add(buffer.toString());
        String tail = buffer.substring(Math.max(0, buffer.length() - overlap));
        buffer = new StringBuilder(tail);
      }
      if (buffer.length() + piece.length()
          > max) { // Hard bound even when a separator-free piece occupies a full window.
        int available = max - buffer.length();
        buffer.append(piece, 0, available);
        chunks.add(buffer.toString());
        buffer =
            new StringBuilder(buffer.substring(Math.max(0, buffer.length() - overlap)))
                .append(piece.substring(available));
      } else buffer.append(piece);
    }
    if (buffer.length() > 0) chunks.add(buffer.toString());
    return chunks;
  }

  private void divide(String text, int level, List<String> output) {
    int target = max - overlap;
    if (text.length() <= target) {
      output.add(text);
      return;
    }
    if (level == SEPARATORS.length) {
      for (int i = 0; i < text.length(); i += target)
        output.add(text.substring(i, Math.min(text.length(), i + target)));
      return;
    }
    String separator = SEPARATORS[level];
    int from = 0, index;
    while ((index = text.indexOf(separator, from)) >= 0) {
      divide(text.substring(from, index + separator.length()), level + 1, output);
      from = index + separator.length();
    }
    if (from < text.length()) divide(text.substring(from), level + 1, output);
  }
}
