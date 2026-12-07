package com.clipmind.rag;

import com.clipmind.ai.AiGateway;
import com.clipmind.domain.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class HybridRagService {
  private final RecursiveTextSplitter splitter;
  private final BgeEmbeddingClient embeddings;
  private final VectorStore vectors;
  private final Bm25Scorer bm25;
  private final RrfFusion rrf;
  private final RerankClient reranker;
  private final AiGateway ai;
  private final TaskRepository tasks;

  public HybridRagService(
      RecursiveTextSplitter splitter,
      BgeEmbeddingClient embeddings,
      VectorStore vectors,
      Bm25Scorer bm25,
      RrfFusion rrf,
      RerankClient reranker,
      AiGateway ai,
      TaskRepository tasks) {
    this.splitter = splitter;
    this.embeddings = embeddings;
    this.vectors = vectors;
    this.bm25 = bm25;
    this.rrf = rrf;
    this.reranker = reranker;
    this.ai = ai;
    this.tasks = tasks;
  }

  public void index(String taskId, String text) {
    List<String> pieces = splitter.split(text);
    List<DocumentChunk> chunks = new ArrayList<>();
    for (int i = 0; i < pieces.size(); i++) {
      String piece = pieces.get(i);
      String id =
          UUID.nameUUIDFromBytes((taskId + ":" + i).getBytes(StandardCharsets.UTF_8)).toString();
      chunks.add(new DocumentChunk(id, taskId, i, piece, embeddings.embed(piece)));
    }
    vectors.replace(taskId, chunks);
  }

  public record Answer(String text, List<Map<String, Object>> sources) {}

  private record Evidence(String context, List<Map<String, Object>> sources) {}

  public Answer answer(String taskId, String query, List<Map<String, String>> history) {
    Evidence evidence = retrieve(taskId, query, history);
    return new Answer(
        evidence.sources().isEmpty() ? REFUSAL : ai.answer(query, evidence.context(), history),
        evidence.sources());
  }

  private static final String REFUSAL = "当前逐字稿中没有足够依据回答这个问题，请换一个与音视频内容相关的问题。";

  public Answer streamAnswer(
      String taskId,
      String query,
      List<Map<String, String>> history,
      java.util.function.Consumer<List<Map<String, Object>>> sources,
      java.util.function.Consumer<String> delta) {
    Evidence evidence = retrieve(taskId, query, history);
    sources.accept(evidence.sources());
    if (evidence.sources().isEmpty()) {
      delta.accept(REFUSAL);
      return new Answer(REFUSAL, List.of());
    }
    return new Answer(
        ai.streamAnswer(query, evidence.context(), history, delta), evidence.sources());
  }

  private Evidence retrieve(String taskId, String query, List<Map<String, String>> history) {
    if (query == null || query.isBlank() || query.length() > 2000)
      throw new IllegalArgumentException("Question must contain 1-2000 characters");
    MediaTask task = tasks.byId(taskId).orElseThrow();
    if (task.status != 3) throw new IllegalArgumentException("Analysis is not complete");
    List<DocumentChunk> docs = vectors.documents(taskId);
    // Demo indices are ephemeral; rebuild from the durable transcript after a restart when
    // available.
    if (docs.isEmpty()) {
      index(taskId, tasks.result(taskId).orElseThrow().transcription());
      docs = vectors.documents(taskId);
    }
    String search = query;
    if (query.length() < 15 && !history.isEmpty())
      search = history.get(history.size() - 1).getOrDefault("question", "") + " " + query;
    List<ScoredChunk> fused =
        rrf.fuse(
            vectors.search(taskId, embeddings.embed(search), 20), bm25.rank(search, docs, 20), 20);
    List<ScoredChunk> ranked =
        reranker.rank(search, fused).stream().filter(c -> c.score() >= 0.25).limit(5).toList();
    if (ranked.isEmpty()) return new Evidence("", List.of());
    StringBuilder context = new StringBuilder();
    List<Map<String, Object>> sources = new ArrayList<>();
    for (int i = 0; i < ranked.size(); i++) {
      ScoredChunk hit = ranked.get(i);
      context.append("[").append(i + 1).append("] ").append(hit.chunk().text()).append('\n');
      sources.add(
          Map.of(
              "citation",
              i + 1,
              "position",
              hit.chunk().position(),
              "text",
              hit.chunk().text(),
              "score",
              hit.score()));
    }
    return new Evidence(context.toString(), sources);
  }
}
