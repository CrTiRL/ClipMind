<script setup lang="ts">
import { ref, onMounted, onUnmounted } from "vue";
import { request, jsonPost } from "./api";
import { upload } from "./upload";
import { streamChat } from "./sse";
import type { Result, TaskStatus, Source } from "./types";
const file = ref<File | null>(null),
  busy = ref(false),
  progress = ref(0),
  stage = ref("拖放文件，开启一次内容探索");
const taskId = ref(""),
  status = ref(-1),
  error = ref(""),
  result = ref<Result | null>(null),
  fileName = ref("");
const tab = ref<"summary" | "transcript">("summary"),
  question = ref(""),
  chatting = ref(false);
const messages = ref<
  { role: "user" | "assistant"; text: string; sources?: Source[] }[]
>([]);
let uploadAbort: AbortController | undefined,
  chatAbort: AbortController | undefined,
  pollTimer: ReturnType<typeof setTimeout> | undefined;
const statuses = [
  "待提交",
  "排队中",
  "正在理解内容",
  "分析已完成",
  "处理失败",
  "文件合并失败",
];
function choose(value?: File) {
  if (!value || busy.value) return;
  file.value = value;
  error.value = "";
  progress.value = 0;
  stage.value = "文件就绪，可以开始分析";
}
function dropped(event: DragEvent) {
  choose(event.dataTransfer?.files[0]);
}
async function start() {
  if (!file.value || busy.value) return;
  busy.value = true;
  error.value = "";
  result.value = null;
  messages.value = [];
  clearTimeout(pollTimer);
  taskId.value = "";
  status.value = -1;
  uploadAbort = new AbortController();
  try {
    const task = await upload(
      file.value,
      uploadAbort.signal,
      (label, value) => {
        stage.value = label;
        progress.value = value;
      },
    );
    fileName.value = file.value.name;
    const response = await request<{ taskId: string }>(
      "/api/tasks/analyze",
      jsonPost({ fileMd5: task.fileMd5 }),
    );
    taskId.value = response.taskId;
    localStorage.setItem("clipmind:last-task", taskId.value);
    status.value = 1;
    await poll();
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e);
  } finally {
    busy.value = false;
  }
}
async function poll() {
  const id = taskId.value;
  try {
    const data = await request<TaskStatus>(`/api/tasks/${id}/status`);
    if (id !== taskId.value) return;
    status.value = data.status;
    fileName.value = data.fileName;
    if (data.status === 3) {
      result.value = await request<Result>(`/api/tasks/${id}/result`);
      stage.value = "内容已整理好，开始探索吧";
      return;
    }
    if (data.status === 4 || data.status === 5) {
      error.value = data.error;
      return;
    }
    if (data.status === 0) return;
    pollTimer = setTimeout(poll, 3000);
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e);
  }
}
async function ask(prompt = question.value) {
  if (!prompt.trim() || chatting.value || status.value !== 3) return;
  question.value = "";
  error.value = "";
  chatting.value = true;
  messages.value.push(
    { role: "user", text: prompt },
    { role: "assistant", text: "", sources: [] },
  );
  const index = messages.value.length - 1;
  chatAbort = new AbortController();
  try {
    await streamChat(taskId.value, prompt, chatAbort.signal, (event, data) => {
      if (event === "delta")
        messages.value[index]!.text += (data as { text: string }).text;
      if (event === "sources")
        messages.value[index]!.sources = data as Source[];
    });
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e);
    if (!messages.value[index]!.text)
      messages.value[index]!.text = "回答尚未完成，请重新发送。";
  } finally {
    chatting.value = false;
  }
}
const time = (seconds: number) =>
  `${Math.floor(seconds / 60)
    .toString()
    .padStart(2, "0")}:${Math.floor(seconds % 60)
    .toString()
    .padStart(2, "0")}`;
onMounted(() => {
  const last = localStorage.getItem("clipmind:last-task");
  if (last) {
    taskId.value = last;
    void poll();
  }
});
onUnmounted(() => {
  clearTimeout(pollTimer);
  uploadAbort?.abort();
  chatAbort?.abort();
});
</script>

<template>
  <div class="app-shell">
    <aside class="sidebar">
      <a class="brand" href="/" aria-label="灵析首页"
        ><span class="brand-icon">◈</span
        ><span>灵析<small>CLIPMIND</small></span></a
      >
      <div class="workspace-label">工作空间</div>
      <div class="nav-item active">
        <span>▤</span> 内容工作台 <span class="nav-dot"></span>
      </div>
      <div class="side-note">
        <span class="note-icon">✦</span
        ><strong>让每一段内容<br />都成为你的知识</strong>
        <p>上传 · 理解 · 总结 · 对话<br />把时间留给更重要的思考。</p>
      </div>
      <div class="profile">
        <span class="avatar">C</span>
        <div>探索者<small>本地体验空间</small></div>
        <span class="online"></span>
      </div>
    </aside>
    <main>
      <header>
        <div class="breadcrumb">工作空间 <span>/</span> 内容工作台</div>
        <a
          href="https://github.com/CrTiRL/ClipMind"
          target="_blank"
          rel="noreferrer"
          >GitHub ↗</a
        >
      </header>
      <section class="intro">
        <div class="eyebrow">YOUR CONTENT, UNDERSTOOD</div>
        <h1>从一段音视频，<span>发现更多。</span></h1>
        <p>交给灵析整理复杂内容，让灵感、洞察与答案自然浮现。</p>
      </section>
      <div class="notice">
        <span>✧</span> 默认使用离线演示数据；真实媒体理解请按 README 配置 AI
        服务。<span class="badge">DEMO READY</span>
      </div>
      <section class="upload-card" @dragover.prevent @drop.prevent="dropped">
        <div class="upload-symbol">↥</div>
        <div class="upload-copy">
          <h2>{{ file ? file.name : "把内容带进来" }}</h2>
          <p>
            {{
              file
                ? `${(file.size / 1024 / 1024).toFixed(2)} MB · ${stage}`
                : "拖放音频或视频到这里，或选择本地文件"
            }}
          </p>
          <small>MP4、MOV、MP3、WAV 等常见格式 · 支持大文件断点续传</small>
        </div>
        <div class="upload-actions">
          <label class="button secondary" :class="{ disabled: busy }"
            >选择文件<input
              type="file"
              accept="audio/*,video/*,.mkv"
              :disabled="busy"
              @change="
                choose(($event.target as HTMLInputElement).files?.[0])
              " /></label
          ><button :disabled="!file || busy || chatting" @click="start">
            {{ busy ? "正在导入…" : "开始分析 ↗" }}</button
          ><button
            v-if="busy"
            class="text-button"
            @click="uploadAbort?.abort()"
          >
            暂停
          </button>
        </div>
        <div v-if="progress > 0" class="progress-row">
          <div class="progress-track">
            <div :style="{ width: `${progress}%` }"></div>
          </div>
          <span>{{ Math.round(progress) }}%</span>
        </div>
      </section>
      <div v-if="error" class="error" role="alert">
        {{ error }}
        <button v-if="taskId && status !== 3" class="text-button" @click="poll">
          刷新状态
        </button>
      </div>
      <div class="section-title">
        <h2>
          内容洞察
          <span
            v-if="status >= 0"
            class="status-tag"
            :class="{ success: status === 3 }"
            >{{ statuses[status] }}</span
          >
        </h2>
        <span v-if="taskId" class="task-name">{{ fileName }}</span
        ><span v-else>一处整理，随时追问</span>
      </div>
      <div class="content-grid">
        <section class="insight-card">
          <div class="card-tabs">
            <button
              :class="{ selected: tab === 'summary' }"
              @click="tab = 'summary'"
            >
              ✦ 结构化总结</button
            ><button
              :class="{ selected: tab === 'transcript' }"
              @click="tab = 'transcript'"
            >
              ☷ 转写逐字稿</button
            ><span v-if="result" class="generated">AI 已整理</span>
          </div>
          <div v-if="!result" class="empty-state">
            <div class="empty-graphic">▤<span>✦</span></div>
            <h3>
              {{
                status === 1 || status === 2
                  ? "正在把内容变成知识"
                  : "你的下一次发现，从这里开始"
              }}
            </h3>
            <p>
              {{
                status === 1 || status === 2
                  ? "任务正在异步处理中，每 3 秒自动更新状态。"
                  : "上传一段内容，章节摘要、关键观点与时间轴将呈现在这里。"
              }}
            </p>
            <div class="feature-pills">
              <span>章节摘要</span><span>关键观点</span><span>时间轴</span>
            </div>
          </div>
          <div v-else-if="tab === 'summary'" class="result-content">
            <div class="result-label">内容概览</div>
            <h2>{{ result.summary.title }}</h2>
            <h3>核心要点</h3>
            <ul class="key-points">
              <li v-for="point in result.summary.keyPoints" :key="point">
                {{ point }}
              </li>
            </ul>
            <h3>章节摘要</h3>
            <article
              v-for="chapter in result.summary.chapters"
              :key="chapter.time + chapter.title"
              class="chapter"
            >
              <span class="timestamp">{{ chapter.time }}</span>
              <div>
                <h4>{{ chapter.title }}</h4>
                <p>{{ chapter.summary }}</p>
              </div>
            </article>
            <h3>内容时间轴</h3>
            <div
              v-for="event in result.summary.timeline"
              :key="event.time + event.event"
              class="timeline-row"
            >
              <span class="timestamp">{{ event.time }}</span>
              <p>{{ event.event }}</p>
            </div>
          </div>
          <div v-else class="result-content">
            <h3>完整逐字稿</h3>
            <article
              v-for="(segment, i) in result.segments"
              :key="i"
              class="segment"
            >
              <span class="timestamp"
                >{{ time(segment.start) }} — {{ time(segment.end) }}</span
              >
              <p>{{ segment.text }}</p>
            </article>
            <p v-if="!result.segments.length" class="transcription">
              {{ result.transcription }}
            </p>
          </div>
        </section>
        <section class="chat-card">
          <div class="chat-heading">
            <div><span>✧</span><strong>与内容对话</strong></div>
            <span class="tiny-badge">有据可循</span>
          </div>
          <div class="chat-messages" aria-live="polite">
            <div v-if="!messages.length" class="chat-welcome">
              <div class="chat-orb">✧</div>
              <h3>好问题，带来新发现</h3>
              <p>
                围绕音视频自由提问。灵析会结合原文，<br />为你找到清晰、有依据的答案。
              </p>
              <button
                :disabled="status !== 3"
                @click="ask('这段内容的核心观点是什么？')"
              >
                这段内容的核心观点是什么？ ↗</button
              ><button
                :disabled="status !== 3"
                @click="ask('如何通过分片上传处理媒体？')"
              >
                如何通过分片上传处理媒体？ ↗
              </button>
            </div>
            <div
              v-for="(message, i) in messages"
              :key="i"
              class="message"
              :class="message.role"
            >
              <small>{{ message.role === "user" ? "你" : "✧ 灵析" }}</small>
              <p>{{ message.text || "正在检索原文…" }}</p>
              <details v-if="message.sources?.length">
                <summary>查看 {{ message.sources.length }} 处原文依据</summary>
                <p v-for="source in message.sources" :key="source.citation">
                  [{{ source.citation }}] {{ source.text }}
                </p>
              </details>
            </div>
          </div>
          <form class="chat-form" @submit.prevent="ask()">
            <textarea
              v-model="question"
              rows="2"
              maxlength="2000"
              :disabled="status !== 3 || chatting"
              :placeholder="
                status === 3
                  ? '关于这段内容，你想了解什么？'
                  : '完成内容分析后，即可开始对话'
              "
              @keydown.enter.exact.prevent="ask()"
            ></textarea>
            <div>
              <small>基于原文 · 保留最近 10 轮对话</small
              ><button
                v-if="chatting"
                type="button"
                class="send"
                @click="chatAbort?.abort()"
              >
                ■</button
              ><button
                v-else
                class="send"
                :disabled="status !== 3 || !question.trim()"
                aria-label="发送问题"
              >
                ↑
              </button>
            </div>
          </form>
        </section>
      </div>
      <footer>
        <span>◈ ClipMind 灵析</span><span>理解内容，让知识触手可及。</span>
      </footer>
    </main>
  </div>
</template>
