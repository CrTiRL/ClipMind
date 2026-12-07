package com.clipmind.rag;

import java.util.*;
import java.util.regex.*;
import org.springframework.stereotype.Component;

@Component
public class Bm25Scorer {
  public static List<String> tokens(String text) {
    List<String> result = new ArrayList<>();
    Matcher matcher =
        Pattern.compile("[a-z0-9]+|[\\p{IsHan}]+", Pattern.CASE_INSENSITIVE)
            .matcher(text.toLowerCase(Locale.ROOT));
    while (matcher.find()) {
      String word = matcher.group();
      if (word.codePoints()
          .allMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN)) {
        for (int i = 0; i < word.length(); i++) {
          result.add(word.substring(i, i + 1));
          if (i + 1 < word.length()) result.add(word.substring(i, i + 2));
        }
      } else result.add(word);
    }
    return result;
  }

  public List<ScoredChunk> rank(String query, List<DocumentChunk> documents, int limit) {
    if (documents.isEmpty()) return List.of();
    List<List<String>> tokenized = documents.stream().map(d -> tokens(d.text())).toList();
    double avg = tokenized.stream().mapToInt(List::size).average().orElse(1);
    if (avg == 0) return List.of();
    Map<String, Integer> df = new HashMap<>();
    for (List<String> terms : tokenized)
      for (String term : new HashSet<>(terms)) df.merge(term, 1, Integer::sum);
    Set<String> queryTerms = new HashSet<>(tokens(query));
    List<ScoredChunk> ranked = new ArrayList<>();
    for (int i = 0; i < documents.size(); i++) {
      List<String> terms = tokenized.get(i);
      Map<String, Integer> frequency = new HashMap<>();
      for (String term : terms) frequency.merge(term, 1, Integer::sum);
      double score = 0;
      for (String term : queryTerms) {
        int f = frequency.getOrDefault(term, 0);
        double idf =
            Math.log(
                1
                    + (documents.size() - df.getOrDefault(term, 0) + 0.5)
                        / (df.getOrDefault(term, 0) + 0.5));
        score += idf * f * 2.2 / (f + 1.2 * (0.25 + 0.75 * terms.size() / avg));
      }
      if (score > 0) ranked.add(new ScoredChunk(documents.get(i), score));
    }
    return ranked.stream()
        .sorted(Comparator.comparingDouble(ScoredChunk::score).reversed())
        .limit(limit)
        .toList();
  }
}
