package com.clipmind.rag;

import java.util.List;

public interface VectorStore {
  void replace(String taskId, List<DocumentChunk> chunks);

  List<DocumentChunk> documents(String taskId);

  List<ScoredChunk> search(String taskId, float[] vector, int limit);
}
