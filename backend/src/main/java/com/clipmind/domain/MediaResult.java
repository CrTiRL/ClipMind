package com.clipmind.domain;

import java.util.List;
import java.util.Map;

public record MediaResult(
    String transcription, List<Segment> segments, Map<String, Object> summary) {
  public record Segment(double start, double end, String text) {}
}
