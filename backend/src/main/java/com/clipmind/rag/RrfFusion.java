package com.clipmind.rag;

import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class RrfFusion {
  public List<ScoredChunk> fuse(List<ScoredChunk> dense, List<ScoredChunk> sparse, int limit) {
    Map<String, DocumentChunk> documents = new LinkedHashMap<>();
    Map<String, Double> scores = new HashMap<>();
    for (List<ScoredChunk> list : List.of(dense, sparse)) {
      Set<String> seen = new HashSet<>();
      int rank = 0;
      for (ScoredChunk item : list) {
        if (!seen.add(item.chunk().id())) continue;
        rank++;
        documents.put(item.chunk().id(), item.chunk());
        scores.merge(item.chunk().id(), 1.0 / (60 + rank), Double::sum);
      }
    }
    return documents.values().stream()
        .map(d -> new ScoredChunk(d, scores.get(d.id())))
        .sorted(Comparator.comparingDouble(ScoredChunk::score).reversed())
        .limit(limit)
        .toList();
  }
}
