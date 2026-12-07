package com.clipmind.infra;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.clipmind.domain.MediaTask;
import org.apache.ibatis.annotations.*;

public interface TaskMapper extends BaseMapper<MediaTask> {
  @Insert(
      "INSERT INTO media_transcription(id,task_id,transcription_content,segments_json,word_count)"
          + " VALUES(#{id},#{id},#{text},#{segments},#{count})")
  void transcription(
      @Param("id") String id,
      @Param("text") String text,
      @Param("segments") String segments,
      @Param("count") int count);

  @Insert("INSERT INTO ai_summary_result(id,task_id,structured_data) VALUES(#{id},#{id},#{json})")
  void summary(@Param("id") String id, @Param("json") String json);

  @Select(
      "SELECT transcription_content FROM media_transcription WHERE task_id=#{id} AND is_deleted=0")
  String text(String id);

  @Select("SELECT segments_json FROM media_transcription WHERE task_id=#{id} AND is_deleted=0")
  String segments(String id);

  @Select("SELECT structured_data FROM ai_summary_result WHERE task_id=#{id} AND is_deleted=0")
  String summaryJson(String id);
}
