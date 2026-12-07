package com.clipmind.rag;

public record ScoredChunk(DocumentChunk chunk, double score) {}
