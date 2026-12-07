package com.clipmind.upload;

import java.io.InputStream;

public interface StorageService {
  void putChunk(String md5, int number, byte[] bytes);

  String compose(String md5, int total);

  InputStream open(String object);
}
