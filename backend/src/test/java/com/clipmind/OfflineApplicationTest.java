package com.clipmind;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.clipmind.domain.TaskRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.DigestUtils;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OfflineApplicationTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired TaskRepository tasks;

  @Test
  void fullOfflineUploadAnalyzePollResultAndSse() throws Exception {
    byte[] bytes =
        "ClipMind offline integration fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    String md5 = DigestUtils.md5DigestAsHex(bytes);
    mvc.perform(get("/api/upload/check").param("md5", md5))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.instant").value(false));
    mvc.perform(
            multipart("/api/upload/chunk")
                .file(new MockMultipartFile("file", "0.part", "application/octet-stream", bytes))
                .param("md5", md5)
                .param("chunkNumber", "0")
                .param("chunkMd5", md5))
        .andExpect(status().isOk());
    String merged =
        mvc.perform(
                post("/api/upload/merge")
                    .contentType("application/json")
                    .content(
                        json.writeValueAsString(
                            java.util.Map.of("md5", md5, "total", 1, "fileName", "offline.mp4"))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String task = json.readTree(merged).path("id").asText();
    assertFalse(task.isBlank());
    mvc.perform(
            post("/api/tasks/analyze")
                .contentType("application/json")
                .content("{\"fileMd5\":\"" + md5 + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.taskId").value(task));
    long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
    while (tasks.byId(task).orElseThrow().status != 3 && System.nanoTime() < deadline)
      Thread.sleep(20);
    assertEquals(3, tasks.byId(task).orElseThrow().status);
    mvc.perform(get("/api/tasks/" + task + "/status"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(3));
    mvc.perform(get("/api/tasks/" + task + "/result"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary.chapters").isArray())
        .andExpect(jsonPath("$.summary.chapters.length()").value(5))
        .andExpect(jsonPath("$.summary.keyPoints.length()").value(6))
        .andExpect(jsonPath("$.segments.length()").value(8))
        .andExpect(jsonPath("$.segments[7].end").value(120.0))
        .andExpect(jsonPath("$.segments").isArray());
    var stream =
        mvc.perform(
                post("/api/chat/stream")
                    .contentType("application/json")
                    .content("{\"taskId\":\"" + task + "\",\"question\":\"分片上传\"}"))
            .andExpect(request().asyncStarted())
            .andReturn();
    stream.getAsyncResult(5000);
    String events =
        mvc.perform(asyncDispatch(stream))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("text/event-stream"))
            .andReturn()
            .getResponse()
            .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    assertTrue(events.contains("event:sources"));
    assertTrue(events.contains("event:delta"));
    assertTrue(events.contains("event:done"));
  }

  @Test
  void unknownTaskHas404() throws Exception {
    mvc.perform(get("/api/tasks/missing/status")).andExpect(status().isNotFound());
  }

  @Test
  void malformedHashHas400() throws Exception {
    mvc.perform(get("/api/upload/check").param("md5", "bad")).andExpect(status().isBadRequest());
  }
}
