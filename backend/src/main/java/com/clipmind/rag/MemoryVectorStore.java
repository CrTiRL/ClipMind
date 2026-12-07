package com.clipmind.rag;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!prod")
public class MemoryVectorStore implements VectorStore {
  private final Map<String, List<DocumentChunk>> data = new ConcurrentHashMap<>();

  public void replace(String id, List<DocumentChunk> chunks) {
    data.put(id, List.copyOf(chunks));
  }

  public List<DocumentChunk> documents(String id) {
    return data.getOrDefault(id, List.of());
  }

  public List<ScoredChunk> search(String id, float[] vector, int limit) {
    return documents(id).stream()
        .map(
            d -> {
              double score = 0;
              for (int i = 0; i < Math.min(vector.length, d.vector().length); i++)
                score += vector[i] * d.vector()[i];
              return new ScoredChunk(d, score);
            })
        .sorted(Comparator.comparingDouble(ScoredChunk::score).reversed())
        .limit(limit)
        .toList();
  }
}
