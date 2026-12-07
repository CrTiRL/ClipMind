package com.clipmind.rag;

import com.clipmind.ai.RetryExecutor;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class RerankClient {
  private final boolean mock;
  private final RestClient http;
  private final String model;
  private final RetryExecutor retry;

  public RerankClient(
      @Value("${clipmind.ai.mode}") String mode,
      @Value("${clipmind.ai.base-url}") String url,
      @Value("${clipmind.ai.api-key}") String key,
      @Value("${clipmind.ai.rerank-model}") String model,
      RetryExecutor retry) {
    mock = !"real".equals(mode);
    http =
        com.clipmind.infra.HttpClients.builder(url)
            .defaultHeader("Authorization", "Bearer " + key)
            .build();
    this.model = model;
    this.retry = retry;
  }

  public List<ScoredChunk> rank(String query, List<ScoredChunk> candidates) {
    if (candidates.isEmpty()) return List.of();
    if (mock) {
      Set<String> queryTerms = new HashSet<>(Bm25Scorer.tokens(query));
      return candidates.stream()
          .map(
              c -> {
                Set<String> terms = new HashSet<>(Bm25Scorer.tokens(c.chunk().text()));
                long hits = queryTerms.stream().filter(terms::contains).count();
                return new ScoredChunk(c.chunk(), hits / (double) Math.max(1, queryTerms.size()));
              })
          .sorted(Comparator.comparingDouble(ScoredChunk::score).reversed())
          .toList();
    }
    return retry.call(
        () -> {
          JsonNode response =
              http.post()
                  .uri("/rerank")
                  .body(
                      Map.of(
                          "model",
                          model,
                          "query",
                          query,
                          "documents",
                          candidates.stream().map(c -> c.chunk().text()).toList(),
                          "top_n",
                          candidates.size()))
                  .retrieve()
                  .body(JsonNode.class);
          List<ScoredChunk> result = new ArrayList<>();
          for (JsonNode item : response.path("results")) {
            int index = item.path("index").asInt(-1);
            if (index >= 0 && index < candidates.size())
              result.add(
                  new ScoredChunk(
                      candidates.get(index).chunk(), item.path("relevance_score").asDouble()));
          }
          return result.stream()
              .sorted(Comparator.comparingDouble(ScoredChunk::score).reversed())
              .toList();
        });
  }
}
