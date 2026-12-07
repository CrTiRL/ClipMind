import HashWorker from "./hash.worker?worker";
import { request, jsonPost } from "./api";
import type { HashResult, MediaTask } from "./types";
export const CHUNK_SIZE = 5 * 1024 * 1024;

export async function concurrent<T>(
  items: T[],
  limit: number,
  action: (item: T) => Promise<void>,
): Promise<void> {
  let cursor = 0;
  let failure: unknown;
  await Promise.all(
    Array.from({ length: Math.min(limit, items.length) }, async () => {
      while (cursor < items.length && !failure) {
        const item = items[cursor++]!;
        try {
          await action(item);
        } catch (error) {
          failure = error;
        }
      }
    }),
  );
  if (failure) throw failure;
}
function hash(
  file: File,
  signal: AbortSignal,
  progress: (value: number) => void,
): Promise<HashResult> {
  return new Promise((resolve, reject) => {
    const worker = new HashWorker();
    const stop = () => {
      worker.terminate();
      signal.removeEventListener("abort", abort);
    };
    const abort = () => {
      stop();
      reject(new DOMException("上传已暂停", "AbortError"));
    };
    signal.addEventListener("abort", abort, { once: true });
    if (signal.aborted) {
      abort();
      return;
    }
    worker.onerror = () => {
      stop();
      reject(new Error("文件指纹计算失败"));
    };
    worker.onmessage = ({ data }) => {
      if (data.type === "progress") progress(data.progress);
      if (data.type === "error") {
        stop();
        reject(new Error(data.error));
      }
      if (data.type === "done") {
        stop();
        resolve({ md5: data.md5, chunks: data.chunks });
      }
    };
    worker.postMessage({ file, chunkSize: CHUNK_SIZE });
  });
}
export async function upload(
  file: File,
  signal: AbortSignal,
  progress: (stage: string, value: number) => void,
): Promise<MediaTask> {
  if (!file.size) throw new Error("请选择非空文件");
  if (file.size > CHUNK_SIZE * 10000)
    throw new Error("文件最多支持 10000 个分片");
  const hashes = await hash(file, signal, (value) =>
    progress("计算文件指纹", value * 15),
  );
  const check = await request<{
    instant: boolean;
    taskId: string | null;
    uploaded: number[];
  }>(`/api/upload/check?md5=${hashes.md5}`, { signal });
  if (check.instant && check.taskId) {
    progress("文件已存在，秒传完成", 100);
    return {
      id: check.taskId,
      fileMd5: hashes.md5,
      fileName: file.name,
      status: 0,
    };
  }
  const uploaded = new Set(check.uploaded);
  const missing = hashes.chunks
    .map((_, i) => i)
    .filter((i) => !uploaded.has(i));
  let done = hashes.chunks.length - missing.length;
  progress("正在续传缺失分片", 15 + (done / hashes.chunks.length) * 80);
  await concurrent(missing, 3, async (number) => {
    const body = new FormData();
    body.append("md5", hashes.md5);
    body.append("chunkNumber", String(number));
    body.append("chunkMd5", hashes.chunks[number]!);
    body.append(
      "file",
      file.slice(number * CHUNK_SIZE, (number + 1) * CHUNK_SIZE),
      `${number}.part`,
    );
    await request("/api/upload/chunk", { method: "POST", body, signal });
    done++;
    progress("正在上传分片", 15 + (done / hashes.chunks.length) * 80);
  });
  // All workers settled successfully: the orchestrator alone sends one merge request.
  if (signal.aborted) throw new DOMException("上传已暂停", "AbortError");
  progress("校验并合并文件", 96);
  const task = await request<MediaTask>("/api/upload/merge", {
    ...jsonPost({
      md5: hashes.md5,
      total: hashes.chunks.length,
      fileName: file.name,
    }),
    signal,
  });
  progress("上传完成", 100);
  return task;
}
