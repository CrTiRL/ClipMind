# ClipMind 本机验证记录

验证日期：2026-12-07（Asia/Shanghai）。工作目录：`D:\.AllTheData\code\java\ClipMind`。

## 环境

- Windows 11，Java 17.0.5，Maven 3.9.16，Node.js 24.16.0。
- 无 Docker，无外部 MySQL / Redis / RocketMQ / MinIO / Milvus 服务，无真实 AI API Key。
- 所有 Java 业务包位于 `com.clipmind`；前后端依赖锁定，忽略构建目录、对象数据、日志和密钥文件。

## 实际执行结果

| 命令 / 验证 | 结果 |
| --- | --- |
| `backend`: `mvn clean test` | exit 0，84 tests，0 failures，0 errors，0 skipped |
| `backend`: `mvn clean test package`（最终源码及依赖） | exit 0，84 tests 全通过，Spring Boot repackage 成功 |
| `frontend`: `npm install` | 成功安装依赖并生成 `package-lock.json` |
| `frontend`: `npm test` | exit 0，2 test files，8 tests 全通过 |
| `frontend`: `npm run build` | exit 0，`vue-tsc --noEmit` 通过，Vite 生产产物成功生成 |
| `frontend`: `npm audit --audit-level=low` | exit 0，0 vulnerabilities |
| Docker Compose YAML | Prettier YAML 解析及格式化成功，包含 8 个服务；未执行容器启动 |
| 可执行 JAR 启动 | `java -jar target/clipmind-backend-1.0.0.jar` 成功，默认 demo profile，Tomcat 8080 |
| Vite 启动 | `npm run dev -- --port 5173 --strictPort` 成功 |
| `node scripts/smoke.mjs` | exit 0，经 Vite 代理 12 次 HTTP 请求成功，2 个分片，最终 status 3，SSE sources / delta / done 完整 |

最终后端产物：`backend/target/clipmind-backend-1.0.0.jar`。前端产物：`frontend/dist/`。两者为本地构建输出，不提交 Git。

## 后端覆盖分布

| 测试类 | 通过数 | 验证要点 |
| --- | ---: | --- |
| RetryExecutorTest | 4 | 1 / 2 / 4 秒指数退避、最多 3 次重试、成功不等待、中断标志恢复 |
| ChatMemoryAndStreamTest | 6 | 10 轮窗口、用户 / 任务隔离、Redis 原子更新、SSE 成功 / 异常 / 断开 |
| HttpAdaptersTest | 7 | 本机 HTTP stub 验证真实 BGE、Rerank、Milvus 协议、ASR / 总结解析及真实模型 SSE token 转发 |
| ProductionAdaptersTest | 8 | MinIO 分片路径、合并顺序、Lifecycle、Redis Set / 锁、MQ syncSend 确认 |
| OfflineApplicationTest | 3 | Spring Boot test profile，无中间件完整 HTTP 链路、400、404 |
| HybridRagServiceTest | 5 | 引用证据、无依据拒答、重复索引、任务状态、问题长度 |
| RetrievalAlgorithmsTest | 11 | 分块上下界、重叠、原文还原、中文 BM25、RRF 排名去重、向量任务隔离 |
| RateLimitTest | 6 | Lua 返回值放行 / 拒绝 / 空值、用户限流隔离、AOP、HTTP 429 |
| MediaParseConsumerTest | 9 | WatchDog 参数、六步顺序、二次幂等、异常重试、安全解锁、唯一约束兜底 |
| MediaTaskServiceTest | 7 | taskId、前置防重、令牌消耗顺序、MQ 失败回退、状态轮询与失败 |
| ChunkUploadServiceTest | 18 | check、分片校验和落盘顺序、续传、合并 MD5、幂等、失败保留、租约所有权 |
| **合计** | **84** | **0 failures / 0 errors / 0 skipped** |

## 前端覆盖

8 项测试覆盖最大 3 路并发、失败后等待在途请求、只上传缺失分片、全部成功后仅一次合并、失败不合并、秒传不发分片和合并、SSE 跨包 UTF-8 / CRLF / 未完整结束检测，以及 HTTP 429 错误呈现。

## 复现 HTTP 冒烟测试

分别启动默认 demo 后端与 Vite 后，在项目根目录运行：

```powershell
node scripts/smoke.mjs
```

脚本使用自动生成的 5 MiB + 1 KiB 合成文件，检查首页、分片、断点状态、重复合并、异步分析、状态、结果及 SSE。可通过 `CLIPMIND_BASE_URL` 指向其他已启动的前端代理。合成文件并非真实媒体；Mock 模式用于协议验证。

## 未执行的部署验收

本机没有 Docker，因此未启动 Compose 中间件，也没有声称生产适配模式已联调成功。本机 HTTP stub 和 Mockito 验证客户端调用契约，不能替代真实 MySQL 事务、Redis Lua 执行、RocketMQ 重投、MinIO 组合对象、Milvus 检索及真实供应商模型的部署验收。

未实测 50ms 提交延迟、真实 ASR 准确率或大规模并发吞吐。README 已列出生产身份认证、超长音频切分、模型上下文窗口和检索规模等扩展边界。
