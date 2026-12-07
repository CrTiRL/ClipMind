package com.clipmind.domain;

import com.baomidou.mybatisplus.annotation.*;
import java.time.LocalDateTime;

@TableName("media_task_record")
public class MediaTask {
  @TableId(type = IdType.INPUT)
  public String id;

  public Long userId;
  public String fileMd5;
  public String fileName;
  public String fileUrl;
  public Integer status;
  public String errorMsg;
  public LocalDateTime createTime;
  public LocalDateTime updateTime;
  @TableLogic public Integer isDeleted = 0;

  public MediaTask() {}

  public MediaTask(String id, long userId, String md5, String name, String url, int status) {
    this.id = id;
    this.userId = userId;
    this.fileMd5 = md5;
    this.fileName = name;
    this.fileUrl = url;
    this.status = status;
    this.createTime = LocalDateTime.now();
    this.updateTime = createTime;
  }
}
