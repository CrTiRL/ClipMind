package com.clipmind.rag;

public record DocumentChunk(String id, String taskId, int position, String text, float[] vector) {}
