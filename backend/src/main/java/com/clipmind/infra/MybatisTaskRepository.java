package com.clipmind.infra;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.clipmind.domain.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Profile("prod")
public class MybatisTaskRepository implements TaskRepository {
  private final TaskMapper mapper;
  private final ObjectMapper json;

  public MybatisTaskRepository(TaskMapper mapper, ObjectMapper json) {
    this.mapper = mapper;
    this.json = json;
  }

  public Optional<MediaTask> byMd5(String md5) {
    return Optional.ofNullable(mapper.selectOne(new QueryWrapper<MediaTask>().eq("file_md5", md5)));
  }

  public Optional<MediaTask> byId(String id) {
    return Optional.ofNullable(mapper.selectById(id));
  }

  public void insert(MediaTask task) {
    mapper.insert(task);
  }

  public void updateUpload(String id, String object) {
    mapper.update(
        null,
        new UpdateWrapper<MediaTask>()
            .eq("id", id)
            .set("file_url", object)
            .set("status", 0)
            .set("error_msg", null)
            .set("update_time", LocalDateTime.now()));
  }

  public void status(String id, int status, String error) {
    mapper.update(
        null,
        new UpdateWrapper<MediaTask>()
            .eq("id", id)
            .set("status", status)
            .set("error_msg", error)
            .set("update_time", LocalDateTime.now()));
  }

  public boolean transition(String id, int expected, int next) {
    return mapper.update(
            null,
            new UpdateWrapper<MediaTask>()
                .eq("id", id)
                .eq("status", expected)
                .set("status", next)
                .set("error_msg", null)
                .set("update_time", LocalDateTime.now()))
        == 1;
  }

  @Transactional
  public void complete(String id, MediaResult result) {
    try {
      mapper.transcription(
          id,
          result.transcription(),
          json.writeValueAsString(result.segments()),
          result.transcription().length());
      mapper.summary(id, json.writeValueAsString(result.summary()));
      status(id, 3, null);
    } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  public Optional<MediaResult> result(String id) {
    String text = mapper.text(id);
    if (text == null) return Optional.empty();
    try {
      return Optional.of(
          new MediaResult(
              text,
              json.readValue(mapper.segments(id), new TypeReference<>() {}),
              json.readValue(mapper.summaryJson(id), new TypeReference<>() {})));
    } catch (Exception e) {
      throw new IllegalStateException("Stored result is invalid", e);
    }
  }
}
