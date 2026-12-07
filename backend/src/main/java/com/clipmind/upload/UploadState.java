package com.clipmind.upload;

import java.util.Set;

public interface UploadState {
  Set<Integer> chunks(String md5);

  void addChunk(String md5, int number);

  boolean acquireMerge(String md5, String token);

  boolean renewMerge(String md5, String token);

  void releaseMerge(String md5, String token);

  void cacheStatus(String taskId, int status);

  Integer cachedStatus(String taskId);

  boolean claimAnalysis(String md5, String token);

  void releaseAnalysis(String md5, String token);
}
