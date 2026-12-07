# 灵析 ClipMind

**把音视频转化为可阅读、可检索、可追问的知识。**

ClipMind 是一个 Vue 3 + Spring Boot 3.2 的音视频内容理解与问答平台。支持大文件分片上传、内容级去重、异步转写、结构化总结、混合检索和带引用的 SSE 多轮问答。

默认 `demo` 模式完全离线：本地对象文件 + 内存业务存储 + 异步事件队列 + 明确标注的 Mock 转写与回答，无需 Docker、数据库或 API Key。`prod` 模式接入真实中间件，AI 可独立选择 `mock` 或 `real`。Mock 数据不代表上传文件的实际内容。

## 界面演示

以下为本地离线演示模式的实际界面截图：上传约 11.28 MiB、两分钟的合成技术讲解视频，完整走通 5 MiB 分片上传（三片）、MD5 校验、异步处理与 SSE 多轮问答。视频包含技术主题画面、章节时间字幕及合成语音；总结、逐字稿与回答使用明确标注的预设演示数据，并非真实 ASR 或大模型分析。生产环境的 BGE、Rerank 与中间件在此模式下使用本地替代实现。

**大文件分片上传与断点续传**：前两片实际上传成功，第三片请求暂缓时的 68% 进度，保留暂停操作。

![大文件分片上传与断点续传](docs/images/01-upload-progress.png)

**AI 结构化总结与时间轴**：异步任务完成后，呈现核心要点、五个章节及八个时间轴节点。

![AI 结构化总结与时间轴](docs/images/02-ai-summary.png)

**带时间戳技术逐字稿**：八段讲解覆盖上传、锁续期、异步削峰、死信容灾和混合检索。

![带时间戳技术逐字稿](docs/images/03-transcript-view.png)

**RAG 混合检索与 SSE 流式多轮问答**：真实请求完成两轮 SSE，第一轮引用技术原文及时间标记，第二轮展示无依据拒答。

![RAG 混合检索与 SSE 流式多轮问答](docs/images/04-rag-sse-chat.png)

## 系统架构

```mermaid
flowchart LR
    Browser[Vue 3 内容工作台] --> Worker[Web Worker 增量 MD5]
    Worker --> Upload[UploadController / ChunkUploadService]
    Browser --> Tasks[MediaTaskController]
    Browser <-->|SSE delta / sources / done| Chat[RagChatController]
    Upload --> MinIO[(MinIO 分片与媒体对象)]
    Upload --> Redis[(Redis Set / Hash / List / 锁)]
    Upload --> MySQL[(MySQL 4 张业务表)]
    Tasks --> Admission[防重 + AOP Lua 令牌桶]
    Admission --> MQ[RocketMQ syncSend]
    MQ --> Consumer[MediaParseConsumer]
    Consumer --> Watchdog[Redisson WatchDog 内容锁]
    Consumer --> AI[FFmpeg / ASR / LangChain4j]
    AI --> Summary[结构化总结]
    Consumer --> Index[递归分块 / BGE Embedding]
    Index --> Milvus[(Milvus 向量与文本)]
    Consumer --> MySQL
    MQ --> DLQ[死信告警 / JSONL 容灾日志]
    Chat --> Memory[Redis 最近 10 轮记忆]
    Chat --> Hybrid[向量 + BM25 → RRF → Rerank]
    Hybrid --> Milvus
    Hybrid --> AI
```

## 四阶段全链路

```mermaid
sequenceDiagram
    participant F as Vue / Worker
    participant U as 上传服务
    participant S as MinIO + Redis + MySQL
    participant Q as RocketMQ
    participant C as 解析消费者
    participant A as ASR / LLM / Milvus
    rect rgb(245,240,255)
      Note over F,S: 阶段一：可信上传
      F->>F: 每 5 MiB 增量计算整文件与分片 MD5
      F->>U: GET /check 获取已上传序号
      loop 最多 3 路并发，补传差集
        F->>U: POST /chunk + chunkMd5
        U->>S: 先写对象，再 SADD + EXPIRE 24h
        U-->>F: 200 OK
      end
      F->>U: 全部成功后唯一调用 /merge
      U->>S: SETNX 锁 → composeObject → 全局 MD5 → 任务落库
    end
    rect rgb(235,245,255)
      Note over F,Q: 阶段二：防重准入与异步投递
      F->>U: POST /tasks/analyze
      U->>S: Redis + MySQL 防重、Lua 令牌桶
      U->>Q: syncSend 等待 Broker 确认
      U-->>F: 全局 taskId
    end
    rect rgb(240,250,240)
      Note over Q,A: 阶段三：内容理解与索引
      Q->>C: taskId + fileMd5
      C->>S: WatchDog 锁 + 二次幂等检查
      C->>A: FFmpeg → ASR → 总结 → BGE 索引
      A-->>C: 转写、章节、关键点、时间轴
      C->>S: 事务落库 + 状态缓存
      F->>U: 每 3 秒轮询 status
      U-->>F: 完成后获取 result
    end
    rect rgb(255,248,235)
      Note over F,A: 阶段四：基于内容的多轮问答
      F->>U: POST /chat/stream
      U->>A: 向量 + BM25 → RRF(k=60) → Rerank
      A-->>U: 过滤后的原文片段 / 无依据拒答
      U-->>F: SSE sources → delta → done
      U->>S: 原子保存完整问答轮次，保留 10 轮
    end
```

## 技术栈与目录

| 层级 | 实现 |
| --- | --- |
| 后端 | Java 17、Spring Boot 3.2.12、Maven、Spring AOP / MVC / SseEmitter |
| 数据 | MySQL 8、MyBatis-Plus 3.5.7、Redis 7、Spring Data Redis、Redisson 3.37 |
| 异步与对象存储 | RocketMQ Spring Boot Starter 2.3.3、MinIO Java SDK 8.5.14 |
| AI 与检索 | LangChain4j 0.36.2、OpenAI 兼容接口、BGE、Milvus REST v2、BM25、RRF |
| 前端 | Vue 3、Vite 6、TypeScript、Web Worker、SparkMD5、fetch 流式解析 |
| 测试 | JUnit 5、Mockito、Spring Boot / MockMvc 离线端到端、Vitest |

```text
backend/src/main/java/com/clipmind/
  upload/       分片校验、断点、MinIO 合并
  task/         准入、投递、解析、重试、死信与状态查询
  ratelimit/    @RateLimit、AOP、Redis Lua 令牌桶
  ai/           Mock / 真实 AI、FFmpeg、指数退避
  rag/          分块、BGE、BM25、RRF、Rerank、Milvus 适配器
  chat/         Redis 会话记忆、SSE 生命周期
  domain/       业务模型与 Repository 接口
  infra/        MyBatis、Redis、本地存储与生产配置
  web/          统一异常映射
backend/src/main/resources/lua/token_bucket.lua
backend/src/test/java/com/clipmind/  无外部服务依赖的测试
frontend/src/                      内容工作台、上传调度、MD5 Worker、SSE 客户端
sql/schema.sql                     四张核心业务表
deploy/broker.conf                 本机宿主机连接 Broker 的配置
docker-compose.yml                 完整中间件编排
docs/VALIDATION.md                  真实验证记录
```

## 工程设计

### 上传一致性与幂等

- `/check` 读取 MySQL 已验证对象，以及 Redis Set `clipmind:upload:chunks:{md5}`。前端计算序号差集，仅补传缺失分片；支持刷新后重新选择同一个文件续传。
- Worker 顺序读取 5 MiB Slice，增量计算全局和分片 MD5，避免一次读取整个文件。上传使用最多 3 个并发执行器；全部执行器成功结束后，由上传编排函数唯一触发 `/merge`。任一分片非 2xx 就停止新调度并等待在途请求结束，不会合并。暂停后的已确认分片保留。
- 后端验证 MD5、分片序号与大小，**先 MinIO `temp_chunks/{md5}/{chunkNumber}` 持久化，再 Redis SADD + 24h TTL**。Redis 更新使用 Lua 原子执行，避免新增分片与过期设置之间的窗口。
- 合并使用 `SET NX` 与随机持有者 token，释放时 Lua 比较 token；校验完整序号集合而非只比较数量。`composeObject` 按序合并，读取合并对象增量核验全局 MD5 后才记录 URL。失败状态为 `5`，原始分片保留可重试；再次合并已成功文件直接复用任务。
- `MinioStorageService.configureLifecycle` 在生产启动时创建 bucket 并配置 `temp_chunks/` 的 1 天 Lifecycle。对象存储按天异步回收，这不是精确到秒的 24 小时删除承诺；业务 Redis TTL 为 86400 秒。现有同名 bucket 的生命周期配置会被该配置替换，应使用专用 `clipmind` bucket。
- Redis 合并锁初始租期 5 分钟；后台每 30 秒通过 token 比较续期，最终入库前再次确认所有权。MySQL `file_md5` 唯一索引作为物理去重兜底。

### 异步解析与多层防重

`MediaTaskService` 先查 Redis / MySQL，再申请短期准入 claim，通过 `TaskAdmission` 的 AOP 限流，CAS 更新排队状态后 `syncSend`。接口返回只等待消息确认，不执行耗时 ASR；**50ms 是部署后的性能目标，本仓库未进行线上压测，不将它当作实测指标**。发送失败会回退仍处于排队状态的任务；不确定投递可能产生重复消息，由消费者幂等屏障处理。

`MediaParseConsumer` 六步：解析消息 → `getLock("clipmind:lock:media:" + md5).tryLock(0, -1, SECONDS)` → 锁内二次查库 → FFmpeg / ASR / 结构化总结 / RAG 索引 → 事务落库与缓存 → `finally` 内 `isHeldByCurrentThread()` 安全释放。无正数 leaseTime，Redisson 默认 WatchDog 30 秒，约每 10 秒续期。异常向外传播，由 RocketMQ 的阶梯延迟重投处理，`maxReconsumeTimes=3`。命中 `DuplicateKeyException` 时仅在完整结果已存在的情况下确认成功。

`MediaDlqConsumer` 监听 `%DLQ%clipmind-media-parse-group`，输出 ERROR 告警，先追加 `logs/media-dlq.jsonl` 容灾记录，再标记任务失败；已经完成的任务不会被晚到死信覆盖。运维可依据 taskId / fileMd5 排障并重新提交分析。

### 原子令牌桶与错误语义

Redis Hash 保存 `last_time` / `tokens`，Lua 使用 Redis TIME 防止客户端时钟漂移，惰性补充令牌、容量截断、扣减与 `EXPIRE 60` 一次完成。默认每个用户每接口容量 5、每秒补 1。`@RateLimit` + `RateLimitAspect` 统一执行；触发限流返回 HTTP `429` 与 `Retry-After: 1`，参数错误 400、任务不存在 404、并发合并冲突 409。

### 结构化 AI 与混合检索

- `clipmind.ai.mode=mock` 使用固定演示转写、哈希归一化向量与关键词重排；`real` 使用硅基流动等 OpenAI 兼容 ASR / Embedding / Rerank 接口，以及 LangChain4j 总结 / 对话模型。
- `RetryExecutor` 初次调用后最多重试 3 次，等待 `1s → 2s → 4s`；这意味着最多 4 次总尝试。真实问答使用 LangChain4j Streaming 模型逐 token 转发 SSE；已向用户发送部分文本后失败会终止本轮，避免自动重试导致重复输出。Mock 使用相同 SSE 事件协议分段发送。
- 分块按 `\n\n`、`\n`、`。`、`，` 逐级递归；默认窗口最大 700 字符、重叠 100。通常块在 500–700 字符，末尾或自然段短块可能更短。算法保留标点与全部源文本，超长无分隔串硬切分。
- BGE（默认 `BAAI/bge-m3`，1024 维）向量检索和中文字符 / 二元词 + 英文词 BM25 分别取 Top20，RRF `k=60` 融合，Rerank 重排后按 `0.25` 阈值保留最多 5 条。阈值需用实际模型和数据集校准；没有合格证据时直接拒答，不调用回答模型。
- Milvus 通过可替换 `VectorStore` 的 REST v2 接口实现，存储 taskId、位置、文本与向量；服务端按 taskId 过滤，强一致读。重建时清理旧片段，稳定 chunk ID 保证重试可重复执行。当前 BM25 从 Milvus 读取单任务最多 16384 段，面向超大语料可替换为专用倒排服务。
- Redis List `clipmind:chat:history:{userId}:{taskId}` 的每个元素为一轮完整问答 JSON，Lua 原子 `RPUSH / LTRIM -10 -1 / EXPIRE 86400`。仅成功结束的回答进入记忆，短追问检索结合上一轮问题。
- SSE 协议为 `sources`、`delta`、`done` / `error`。客户端处理跨网络包 UTF-8、多行 data、CRLF 和中途断开；支持停止生成。SseEmitter 超时 180 秒，后台任务与客户端断开状态同步。

### 数据建模

`user_info`、`media_task_record`、`media_transcription`、`ai_summary_result` 均有 `create_time`、`update_time`、`is_deleted`。转写 LONGTEXT 与结构化 JSON 垂直拆分，状态查询不加载大字段。任务建立全局 file_md5 唯一索引，以及 `(user_id, create_time)` / `(status, create_time)` 索引；结果表以 task_id 唯一防重。转写、总结和完成状态在同一 MySQL 事务提交。

## API 清单

开发代理将 `/api` 转发至 `http://localhost:8080`。JSON 接口返回对象，失败返回 `{ "error": "..." }`。

| 方法 | 路径 | 请求 / 返回 |
| --- | --- | --- |
| GET | `/api/upload/check?md5={md5}` | `{instant, taskId, uploaded: number[]}`，序号从 0 开始 |
| POST | `/api/upload/chunk` | multipart：`md5`、`chunkNumber`、`chunkMd5`、`file` |
| POST | `/api/upload/merge` | JSON：`{md5,total,fileName}` → MediaTask，`id` 为全局 taskId |
| POST | `/api/tasks/analyze` | `{fileMd5}` → `{taskId}` |
| GET | `/api/tasks/{taskId}/status` | `{taskId,status,error,fileName}` |
| GET | `/api/tasks/{taskId}/result` | `{transcription,segments:[{start,end,text}],summary:{title,chapters,keyPoints,timeline}}` |
| GET | `/api/chat/stream?taskId=...&question=...` | EventSource 可直接连接，返回 SSE |
| POST | `/api/chat/stream` | `{taskId,question}`，fetch 流式消费 SSE |

状态：`0` 待上传/已上传待提交、`1` 排队、`2` 处理、`3` 完成、`4` 处理失败、`5` 合并失败。

```text
event:sources
data:[{"citation":1,"position":0,"text":"原文片段","score":0.87}]

event:delta
data:{"text":"根据原文 [1]，"}

event:done
data:{"ok":true}
```

## 本地运行：无需中间件

需要 Java 17、Maven 3.9+、Node.js 22.12+ / 24 和 npm。首次下载 Maven / npm 依赖需要网络；运行时 Mock 演示不访问 AI 或中间件。界面字体远程加载失败时自动回退本机字体。

终端一：

```powershell
cd backend
mvn clean test
mvn spring-boot:run
```

终端二：

```powershell
cd frontend
npm ci
npm test
npm run build
npm run dev
```

打开终端显示的 `http://localhost:5173`。选择音视频 → 开始分析 → 查看总结 / 逐字稿 → 输入问题。演示模式的任务和会话仅保存在内存，重启即清空；文件保存在 `backend/data/objects`，由本地开发者自行清理。刷新页面会恢复最后一次 taskId，服务重启后旧 ID 查询返回 404，重新上传即可。

打包后端：

```powershell
cd backend
mvn package
java -jar target/clipmind-backend-1.0.0.jar
```

## 生产适配模式：有 Docker 的环境

仓库提供完整中间件编排；本机开发与单元测试**不需要 Docker**。

```powershell
# 在项目根目录，可选：复制 .env.example 为 .env 并配置开发凭据
docker compose up -d
docker compose ps
```

默认暴露端口仅绑定 `127.0.0.1`：MySQL 3306、Redis 6379、RocketMQ 9876 / 10909 / 10911 / 10912、MinIO 9000 / 控制台 9001、Milvus 19530 / 健康检查 9091。MySQL 首次启动自动导入 `sql/schema.sql`；已经存在的数据卷不会重新执行初始化 SQL。RocketMQ `brokerIP1=127.0.0.1` 适用于后端运行在 Docker 宿主机，远程部署应改为后端可访问的 Broker 地址。

```powershell
cd backend
mvn spring-boot:run "-Dspring-boot.run.profiles=prod"
```

此时使用真实 MySQL / Redis / MQ / MinIO / Milvus，AI 仍为 Mock，便于先验证中间件链路。Milvus 需要较充足内存，建议为整套中间件预留至少 8 GB。

真实 AI 还需要本机安装 `ffmpeg`，并确保它在 PATH：

```powershell
$env:AI_API_KEY = '你的密钥'
cd backend
mvn spring-boot:run "-Dspring-boot.run.profiles=prod" "-Dspring-boot.run.arguments=--clipmind.ai.mode=real"
```

也可使用环境变量 `CLIPMIND_AI_MODE=real`。模型与地址可通过 `CLIPMIND_AI_BASE_URL`、`CLIPMIND_AI_CHAT_MODEL`、`CLIPMIND_AI_ASR_MODEL`、`CLIPMIND_AI_EMBEDDING_MODEL`、`CLIPMIND_AI_RERANK_MODEL` 覆盖；更换向量维度时同步调整 `CLIPMIND_MILVUS_DIMENSION`，并重新建立 collection / 索引。不同供应商模型可用性与 ASR 文件大小限制需按其文档配置；超长文件应先按供应商约束切音频。默认总结请求处理整段逐字稿，应选择足够上下文窗口的模型，超过模型窗口的内容需扩展分层总结策略。

数据库等环境变量见 `application-prod.yml` / `.env.example`；`.env` 是 Docker Compose 的输入，Java 进程需单独设置对应环境变量。密钥不应提交至 Git。生产对外部署前应接入可信认证、任务级授权与网关；当前 `X-User-Id`（缺省 1）为演示身份，不提供账号注册 / 登录和多租户隔离。

## 验证与边界

后端测试默认无需外部服务，Spring Boot 全链路测试显式使用 `test` profile；真实客户端通过 Mockito 或本机 HTTP stub 验证协议。完整执行结果见 [docs/VALIDATION.md](docs/VALIDATION.md)。

```powershell
cd backend
mvn clean test
mvn package -DskipTests
cd ../frontend
npm ci
npm test
npm run build
npm audit
```

默认后端和 Vite 启动后，还可以在根目录运行 `node scripts/smoke.mjs`，使用合成的两片文件验证真实 HTTP 链路。

GitHub Actions 同样运行后端测试与打包、前端测试与构建。此仓库没有把 Middleware 容器启动、真实供应商转写准确率、生产性能或灾难恢复演练冒充本机已验证结果；它们需要具备 Docker / 凭据的部署环境进一步验收。

实现参考接口文档：[Redisson WatchDog](https://github.com/redisson/redisson/blob/master/docs/data-and-services/locks-and-synchronizers.md)、[MinIO Java API](https://github.com/minio/minio-java/blob/master/docs/API.md)、[Milvus REST API](https://milvus.io/api-reference/restful/v2.4.x/About.md)、[RocketMQ Spring](https://github.com/apache/rocketmq-spring)。
