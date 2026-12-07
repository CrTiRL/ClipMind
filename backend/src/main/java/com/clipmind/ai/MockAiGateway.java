package com.clipmind.ai;

import com.clipmind.domain.MediaResult;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "clipmind.ai.mode", havingValue = "mock", matchIfMissing = true)
public class MockAiGateway implements AiGateway {
  public MediaResult transcribeAndSummarize(Path media) {
    List<MediaResult.Segment> segments = List.of(
        new MediaResult.Segment(0, 15,
            "【离线演示模式】这是一份预设技术讲解，不是对上传文件执行真实语音识别。今天用两分钟梳理高并发后端异步架构与 RAG 智能检索：从媒体上传、任务去重到异步消费，再把转写内容变成可引用的知识。生产部署需要接入真实 ASR、模型服务与中间件，并根据压测选择并发容量。"),
        new MediaResult.Segment(15, 30,
            "先看分片断点续传。浏览器使用 Web Worker 增量计算整文件和分片 MD5，每片为 5 MiB，最多三路并发。服务端先保存分片对象，再登记已上传序号。网络中断后查询序号集合，只补传缺失分片；全部请求成功才发起一次合并，并校验整文件 MD5，避免损坏文件进入解析流程。"),
        new MediaResult.Segment(30, 45,
            "分布式锁解决重复合并与重复消费。合并阶段用 Redis 互斥保护同一文件指纹；解析消费阶段用 Redisson WatchDog 管理锁续期，持锁线程存活且客户端正常时自动续租，适合耗时不确定的任务。拿到锁后还要二次检查任务状态。锁只限制并发，不能代替业务幂等，唯一约束和状态检查共同防止重复结果。"),
        new MediaResult.Segment(45, 60,
            "为什么使用 RocketMQ 异步削峰？上传接口只负责准入与可靠投递，等待 Broker 确认后返回任务标识。消费者在后台提取音频、执行转写、生成总结并建立索引，前端轮询状态。生产环境需要监控队列积压与消费耗时，通过限制消费者并发保护模型服务，不能把消息入队误认为分析已经完成。"),
        new MediaResult.Segment(60, 75,
            "异常处理要区分可重试错误与永久失败。模型超时采用指数退避，重复投递仍须通过任务状态保持幂等。RocketMQ 多次失败进入死信队列后，应保留任务标识、文件指纹和错误原因，告警并写入 JSONL 容灾记录。运维修复依赖后再人工审查重放，避免无限重试放大流量，也不要静默丢弃失败任务。"),
        new MediaResult.Segment(75, 90,
            "检索前按自然段与句子递归切分逐字稿，并保留重叠窗口和时间标记。BGE 向量检索寻找语义相近的片段，BM25 关键词检索补足 Redis、WatchDog 等精确术语。两路候选通过 RRF 按排名融合，减少不同分值尺度造成的偏差；然后交给 Rerank 重排，过滤低相关证据。离线模式用本地替代实现验证调用链。"),
        new MediaResult.Segment(90, 105,
            "RAG 回答必须基于检索证据，而不是直接复制整份逐字稿。把命中片段编号后提供给模型，输出带引用的回答；没有足够依据时明确拒答。SSE 依次发送 sources、delta 和 done，浏览器逐段显示文本并保留原文时间标记。多轮对话只保存完成的问答，最近十轮用于上下文衔接，防止中断回复污染会话。"),
        new MediaResult.Segment(105, 120,
            "最后做一次端到端验收：上传超过 10 MiB 的文件验证三片上传和整文件校验，检查异步状态最终进入完成，查看章节、时间轴及逐字稿，再用一个相关问题和一个无关问题验证引用与拒答。重点观察上传失败率、消息积压、解析延迟和检索相关性。本地演示验证流程，生产能力仍需真实依赖和负载测试。"));
    String text = segments.stream()
        .map(s -> "[" + time(s.start()) + " — " + time(s.end()) + "] " + s.text())
        .collect(Collectors.joining("\n\n"));
    return new MediaResult(text, segments, Map.of(
        "title", "高并发后端异步架构与 RAG 智能检索实战",
        "chapters", List.of(
            chapter("00:00", "链路全景与可信上传", "5 MiB 分片、三路并发、MD5 校验与断点续传。"),
            chapter("00:30", "分布式锁与业务幂等", "Redis 互斥、WatchDog 续期与锁内二次状态检查。"),
            chapter("00:45", "异步削峰与死信容灾", "Broker 确认、消费限流、退避重试及可审查重放。"),
            chapter("01:15", "混合检索与有据问答", "BGE + BM25 → RRF → Rerank，引用与无依据拒答。"),
            chapter("01:45", "端到端验收", "验证三片上传、异步完成、SSE 多轮问答与观测指标。")),
        "keyPoints", List.of(
            "5 MiB 分片并发上传，MD5 校验保障完整性。",
            "断点补传缺失序号，全部成功后唯一发起合并。",
            "WatchDog 自动续期，状态检查与唯一约束保证幂等。",
            "RocketMQ 削峰解耦，死信告警与容灾记录可追溯。",
            "BGE + BM25 双路召回，RRF 融合后 Rerank 重排。",
            "SSE 逐段输出引用回答，无证据时明确拒答。"),
        "timeline", List.of(
            event("00:00", "离线演示边界与架构全景"),
            event("00:15", "分片上传与断点恢复"),
            event("00:30", "WatchDog 续期与幂等"),
            event("00:45", "异步消费与队列削峰"),
            event("01:00", "死信告警与容灾重放"),
            event("01:15", "混合检索与证据重排"),
            event("01:30", "SSE 引用回答与拒答"),
            event("01:45", "全链路验收与可观测性"))));
  }

  private static Map<String, String> chapter(String time, String title, String summary) {
    return Map.of("time", time, "title", title, "summary", summary);
  }

  private static Map<String, String> event(String time, String event) {
    return Map.of("time", time, "event", event);
  }

  private static String time(double seconds) {
    return "%02d:%02d".formatted((int) seconds / 60, (int) seconds % 60);
  }

  private record Point(String text, String citation, int score) {}

  public String answer(String question, String context, List<Map<String, String>> history) {
    if (context == null || context.isBlank())
      return "【离线演示模式】当前检索证据不足，无法回答这个问题。";
    String query = question == null ? "" : question;
    if (query.length() < 15 && !history.isEmpty())
      query = history.get(history.size() - 1).getOrDefault("question", "") + " " + query;
    Set<String> terms = new HashSet<>();
    var tokens = Pattern.compile("[a-zA-Z0-9]+|[\\p{IsHan}]{2,}").matcher(query.toLowerCase(Locale.ROOT));
    while (tokens.find()) {
      String token = tokens.group();
      if (token.matches("[\\p{IsHan}]+")) {
        for (int i = 0; i + 1 < token.length(); i++) terms.add(token.substring(i, i + 2));
      } else terms.add(token);
    }
    List<Point> points = new ArrayList<>();
    String citation = "";
    for (String line : context.split("\\R")) {
      var label = Pattern.compile("^\\[(\\d+)\\]\\s*").matcher(line);
      if (label.find()) {
        citation = "[" + label.group(1) + "]";
        line = line.substring(label.end());
      }
      for (String sentence : line.split("[。；]")) {
        String clean = sentence.replaceAll("\\[\\d{2}:\\d{2} — \\d{2}:\\d{2}\\]", "").strip();
        if (clean.length() < 12 || clean.contains("【离线演示模式】")) continue;
        String lower = clean.toLowerCase(Locale.ROOT);
        int score = (int) terms.stream().filter(lower::contains).count();
        if (score > 0) points.add(new Point(clean, citation, score));
      }
    }
    points.sort(Comparator.comparingInt(Point::score).reversed());
    Set<String> seen = new HashSet<>();
    List<Point> selected = points.stream().filter(p -> seen.add(p.text())).limit(3).toList();
    if (selected.isEmpty())
      return "【离线演示模式】命中片段尚不能支持这个问题的具体结论，请补充视频中的技术关键词。";
    StringBuilder answer = new StringBuilder("【离线演示模式】依据命中逐字稿，相关结论如下：\n");
    for (int i = 0; i < selected.size(); i++) {
      Point point = selected.get(i);
      answer.append(i + 1).append(". ").append(point.text()).append("。").append(point.citation()).append('\n');
    }
    return answer.append("以上仅归纳预设演示证据；实际参数与运行效果需结合生产配置验证。").toString();
  }
}
