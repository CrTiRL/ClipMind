package com.clipmind.domain;

import java.util.Optional;

public interface TaskRepository {
  Optional<MediaTask> byMd5(String md5);

  Optional<MediaTask> byId(String id);

  void insert(MediaTask task);

  void updateUpload(String id, String object);

  void status(String id, int status, String error);

  /** Compare-and-set prevents two HTTP callers from publishing the same task. */
  boolean transition(String id, int expected, int next);

  void complete(String id, MediaResult result);

  Optional<MediaResult> result(String id);
}
