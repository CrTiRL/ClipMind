package com.clipmind.rag;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.PostConstruct;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Milvus REST v2 adapter; scalar text and task metadata support sparse retrieval. */
@Component
@Profile("prod")
public class MilvusVectorStore implements VectorStore {
  private static final String COLLECTION = "clipmind_chunks";
  private final RestClient http;
  private final int dimension;

  public MilvusVectorStore(
      @Value("${clipmind.milvus.endpoint}") String url,
      @Value("${clipmind.milvus.token}") String token,
      @Value("${clipmind.milvus.dimension}") int dimension) {
    http =
        com.clipmind.infra.HttpClients.builder(url)
            .defaultHeader("Authorization", "Bearer " + token)
            .build();
    this.dimension = dimension;
  }

  private JsonNode call(String route, Map<String, Object> body) {
    JsonNode response =
        http.post().uri("/v2/vectordb/" + route).body(body).retrieve().body(JsonNode.class);
    if (response == null || response.path("code").asInt(-1) != 0)
      throw new IllegalStateException("Milvus operation failed: " + response);
    return response.path("data");
  }

  @PostConstruct
  public void initialize() {
    JsonNode has = call("collections/has", Map.of("collectionName", COLLECTION));
    if (!has.path("has").asBoolean())
      call(
          "collections/create",
          Map.of(
              "collectionName",
              COLLECTION,
              "dimension",
              dimension,
              "idType",
              "VarChar",
              "maxLength",
              128,
              "autoId",
              false,
              "metricType",
              "COSINE",
              "primaryFieldName",
              "id",
              "vectorFieldName",
              "vector",
              "enableDynamicField",
              true));
    call("collections/load", Map.of("collectionName", COLLECTION));
  }

  private String filter(String task) {
    if (!task.matches("[a-zA-Z0-9-]{1,64}")) throw new IllegalArgumentException("Invalid task ID");
    return "taskId == \"" + task + "\"";
  }

  public void replace(String id, List<DocumentChunk> chunks) {
    // The task remains PROCESSING until this rebuild completes; remove stale tail chunks on replay.
    call("entities/delete", Map.of("collectionName", COLLECTION, "filter", filter(id)));
    for (int from = 0; from < chunks.size(); from += 64) {
      List<Map<String, Object>> rows =
          chunks.subList(from, Math.min(chunks.size(), from + 64)).stream()
              .map(
                  c -> {
                    if (c.vector().length != dimension)
                      throw new IllegalArgumentException("Embedding dimension mismatch");
                    return Map.<String, Object>of(
                        "id",
                        c.id(),
                        "taskId",
                        id,
                        "position",
                        c.position(),
                        "text",
                        c.text(),
                        "vector",
                        c.vector());
                  })
              .toList();
      call("entities/upsert", Map.of("collectionName", COLLECTION, "data", rows));
    }
  }

  private DocumentChunk chunk(JsonNode node) {
    return new DocumentChunk(
        node.path("id").asText(),
        node.path("taskId").asText(),
        node.path("position").asInt(),
        node.path("text").asText(),
        new float[0]);
  }

  public List<DocumentChunk> documents(String id) {
    List<DocumentChunk> result = new ArrayList<>();
    for (int offset = 0; offset < 16384; offset += 1000) {
      JsonNode rows =
          call(
              "entities/query",
              Map.of(
                  "collectionName",
                  COLLECTION,
                  "filter",
                  filter(id),
                  "outputFields",
                  List.of("id", "taskId", "position", "text"),
                  "limit",
                  Math.min(1000, 16384 - offset),
                  "offset",
                  offset,
                  "consistencyLevel",
                  "Strong"));
      for (JsonNode row : rows) result.add(chunk(row));
      if (rows.size() < Math.min(1000, 16384 - offset)) break;
    }
    return result;
  }

  public List<ScoredChunk> search(String id, float[] vector, int limit) {
    JsonNode rows =
        call(
            "entities/search",
            Map.of(
                "collectionName",
                COLLECTION,
                "data",
                List.of(vector),
                "filter",
                filter(id),
                "limit",
                limit,
                "outputFields",
                List.of("id", "taskId", "position", "text"),
                "consistencyLevel",
                "Strong"));
    List<ScoredChunk> result = new ArrayList<>();
    for (JsonNode row : rows)
      result.add(new ScoredChunk(chunk(row), row.path("distance").asDouble()));
    return result;
  }
}
