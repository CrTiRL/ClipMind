package com.clipmind.rag;

import com.clipmind.ai.RetryExecutor;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class BgeEmbeddingClient {
  private final boolean mock;
  private final RestClient http;
  private final String model;
  private final RetryExecutor retry;

  public BgeEmbeddingClient(
      @Value("${clipmind.ai.mode}") String mode,
      @Value("${clipmind.ai.base-url}") String url,
      @Value("${clipmind.ai.api-key}") String key,
      @Value("${clipmind.ai.embedding-model}") String model,
      RetryExecutor retry) {
    mock = !"real".equals(mode);
    http =
        com.clipmind.infra.HttpClients.builder(url)
            .defaultHeader("Authorization", "Bearer " + key)
            .build();
    this.model = model;
    this.retry = retry;
  }

  public float[] embed(String text) {
    if (mock) {
      float[] vector = new float[1024];
      for (String term : Bm25Scorer.tokens(text))
        vector[Math.floorMod(term.hashCode(), vector.length)]++;
      double norm = 0;
      for (float value : vector) norm += value * value;
      norm = Math.sqrt(norm);
      if (norm > 0) for (int i = 0; i < vector.length; i++) vector[i] /= (float) norm;
      return vector;
    }
    return retry.call(
        () -> {
          JsonNode response =
              http.post()
                  .uri("/embeddings")
                  .body(Map.of("model", model, "input", List.of(text), "encoding_format", "float"))
                  .retrieve()
                  .body(JsonNode.class);
          JsonNode data = response.path("data").path(0).path("embedding");
          if (!data.isArray() || data.isEmpty())
            throw new IllegalStateException("Empty embedding response");
          float[] vector = new float[data.size()];
          for (int i = 0; i < vector.length; i++) vector[i] = (float) data.get(i).asDouble();
          return vector;
        });
  }
}
