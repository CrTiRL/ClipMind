package com.clipmind.infra;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.clipmind.ai.*;
import com.clipmind.rag.*;
import com.fasterxml.jackson.databind.*;
import com.sun.net.httpserver.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class HttpAdaptersTest {
  HttpServer server;
  String url;
  ObjectMapper json = new ObjectMapper();
  List<JsonNode> bodies;
  List<String> routes;
  @TempDir Path temp;

  @BeforeEach
  void start() throws Exception {
    bodies = Collections.synchronizedList(new ArrayList<>());
    routes = Collections.synchronizedList(new ArrayList<>());
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    url = "http://127.0.0.1:" + server.getAddress().getPort();
  }

  void handler(java.util.function.Function<String, String> respond) {
    server.createContext(
        "/",
        exchange -> {
          String path = exchange.getRequestURI().getPath();
          routes.add(path);
          byte[] request = exchange.getRequestBody().readAllBytes();
          if (exchange.getRequestHeaders().getFirst("Content-Type").contains("application/json"))
            bodies.add(json.readTree(request));
          byte[] bytes = respond.apply(path).getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });
    server.start();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void realBgeClientUsesOpenAiEmbeddingProtocol() {
    handler(path -> "{\"data\":[{\"embedding\":[0.1,0.2,0.3]}]}");
    var client =
        new BgeEmbeddingClient(
            "real", url, "fixture-key", "BAAI/bge-m3", new RetryExecutor(millis -> {}));
    assertArrayEquals(new float[] {0.1f, 0.2f, 0.3f}, client.embed("音频转写"));
    assertEquals(List.of("/embeddings"), routes);
    assertEquals("BAAI/bge-m3", bodies.get(0).path("model").asText());
    assertEquals("音频转写", bodies.get(0).path("input").path(0).asText());
  }

  @Test
  void realRerankMapsResponseIndicesToOriginalChunks() {
    handler(
        path ->
            "{\"results\":[{\"index\":1,\"relevance_score\":0.9},{\"index\":0,\"relevance_score\":0.1}]}");
    var client =
        new RerankClient("real", url, "fixture-key", "rerank", new RetryExecutor(millis -> {}));
    var a = new ScoredChunk(new DocumentChunk("a", "task", 0, "a", new float[0]), 5);
    var b = new ScoredChunk(new DocumentChunk("b", "task", 1, "b", new float[0]), 1);
    var result = client.rank("q", List.of(a, b));
    assertEquals("b", result.get(0).chunk().id());
    assertEquals(0.9, result.get(0).score());
    assertEquals("/rerank", routes.get(0));
  }

  @Test
  void milvusInitializesRebuildsAndFiltersRetrieval() {
    handler(
        path -> {
          if (path.endsWith("/has")) return "{\"code\":0,\"data\":{\"has\":false}}";
          if (path.endsWith("/query"))
            return "{\"code\":0,\"data\":[{\"id\":\"chunk\",\"taskId\":\"task-1\",\"position\":0,\"text\":\"原文\"}]}";
          if (path.endsWith("/search"))
            return "{\"code\":0,\"data\":[{\"id\":\"chunk\",\"taskId\":\"task-1\",\"position\":0,\"text\":\"原文\",\"distance\":0.8}]}";
          return "{\"code\":0,\"data\":{}}";
        });
    var store = new MilvusVectorStore(url, "", 3);
    store.initialize();
    store.replace(
        "task-1", List.of(new DocumentChunk("chunk", "task-1", 0, "原文", new float[] {1, 0, 0})));
    assertEquals("原文", store.documents("task-1").get(0).text());
    assertEquals(0.8, store.search("task-1", new float[] {1, 0, 0}, 5).get(0).score());
    assertTrue(routes.contains("/v2/vectordb/entities/delete"));
    assertTrue(routes.contains("/v2/vectordb/entities/upsert"));
    assertEquals("taskId == \"task-1\"", bodies.get(bodies.size() - 1).path("filter").asText());
    assertEquals("Strong", bodies.get(bodies.size() - 1).path("consistencyLevel").asText());
  }

  @Test
  void milvusRejectsQueryInjection() {
    handler(path -> "{\"code\":0,\"data\":[]}");
    var store = new MilvusVectorStore(url, "", 3);
    assertThrows(IllegalArgumentException.class, () -> store.documents("task\" or true"));
    assertTrue(routes.isEmpty());
  }

  @Test
  void milvusErrorCodeDoesNotMasqueradeAsEmptyEvidence() {
    handler(path -> "{\"code\":1100,\"message\":\"invalid vector\"}");
    assertThrows(
        IllegalStateException.class,
        () -> new MilvusVectorStore(url, "", 3).search("task", new float[] {1, 0, 0}, 5));
  }

  @Test
  void realGatewayExtractsAsrAndParsesStructuredSummary() throws Exception {
    handler(
        path -> {
          if (path.endsWith("/audio/transcriptions"))
            return "{\"text\":\"转写文本\",\"segments\":[{\"start\":0,\"end\":2,\"text\":\"转写文本\"}]}";
          return "{\"id\":\"fixture\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"fixture\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"{\\\"title\\\":\\\"标题\\\",\\\"chapters\\\":[],\\\"keyPoints\\\":[],\\\"timeline\\\":[]}\"},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":1,\"completion_tokens\":1,\"total_tokens\":2}}";
        });
    AudioExtractor extractor = mock(AudioExtractor.class);
    Path audio = Files.write(temp.resolve("fixture.wav"), new byte[] {1, 2});
    Path media = temp.resolve("media.bin");
    when(extractor.extract(media)).thenReturn(audio);
    var gateway =
        new OpenAiCompatibleGateway(
            url, "fixture-key", "chat", "asr", extractor, new RetryExecutor(millis -> {}), json);
    var result = gateway.transcribeAndSummarize(media);
    assertEquals("转写文本", result.transcription());
    assertEquals("标题", result.summary().get("title"));
    assertEquals(1, result.segments().size());
    assertFalse(Files.exists(audio));
    assertEquals(List.of("/audio/transcriptions", "/chat/completions"), routes);
  }

  @Test
  void realGatewayStreamsProviderTokens() throws Exception {
    server.createContext(
        "/chat/completions",
        exchange -> {
          bodies.add(json.readTree(exchange.getRequestBody()));
          String stream =
              "data:"
                  + " {\"id\":\"fixture\",\"object\":\"chat.completion.chunk\",\"created\":1,\"model\":\"fixture\",\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"灵析\"},\"finish_reason\":null}]}\n\n"
                  + "data:"
                  + " {\"id\":\"fixture\",\"object\":\"chat.completion.chunk\",\"created\":1,\"model\":\"fixture\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"回答"
                  + " [1]\"},\"finish_reason\":null}]}\n\n"
                  + "data:"
                  + " {\"id\":\"fixture\",\"object\":\"chat.completion.chunk\",\"created\":1,\"model\":\"fixture\",\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n"
                  + "data: [DONE]\n\n";
          byte[] bytes = stream.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
          exchange.sendResponseHeaders(200, bytes.length);
          exchange.getResponseBody().write(bytes);
          exchange.close();
        });
    server.start();
    var gateway =
        new OpenAiCompatibleGateway(
            url,
            "fixture-key",
            "chat",
            "asr",
            mock(AudioExtractor.class),
            new RetryExecutor(millis -> {}),
            json);
    List<String> deltas = new ArrayList<>();
    String answer = gateway.streamAnswer("问题", "[1] 原文", List.of(), deltas::add);
    assertEquals("灵析回答 [1]", answer);
    assertEquals(List.of("灵析", "回答 [1]"), deltas);
    assertTrue(bodies.get(0).path("stream").asBoolean());
  }
}
