import { describe, it, expect, vi, afterEach } from "vitest";
vi.mock("./hash.worker?worker", () => ({
  default: class {
    onmessage?: (event: { data: unknown }) => void;
    onerror?: () => void;
    terminate() {}
    postMessage({ file, chunkSize }: { file: File; chunkSize: number }) {
      queueMicrotask(() =>
        this.onmessage?.({
          data: {
            type: "done",
            md5: "a".repeat(32),
            chunks: Array(Math.ceil(file.size / chunkSize)).fill(
              "b".repeat(32),
            ),
          },
        }),
      );
    }
  },
}));
import { upload, CHUNK_SIZE } from "./upload";
afterEach(() => vi.unstubAllGlobals());
const file = () => new File([new Uint8Array(CHUNK_SIZE * 3 + 1)], "video.mp4");
describe("upload orchestration", () => {
  it("uploads only missing chunks then merges exactly once after their 200 responses", async () => {
    const numbers: string[] = [];
    let acknowledged = 0,
      merges = 0;
    vi.stubGlobal(
      "fetch",
      vi.fn(async (url: string, init: RequestInit) => {
        if (url.includes("/check"))
          return Response.json({
            instant: false,
            taskId: null,
            uploaded: [1, 3],
          });
        if (url.endsWith("/chunk")) {
          numbers.push((init.body as FormData).get("chunkNumber") as string);
          await new Promise((resolve) => setTimeout(resolve, 2));
          acknowledged++;
          return Response.json({ uploaded: true });
        }
        if (url.endsWith("/merge")) {
          expect(acknowledged).toBe(2);
          merges++;
          return Response.json({ id: "task", fileMd5: "a".repeat(32) });
        }
        throw new Error("Unexpected request");
      }),
    );
    const task = await upload(file(), new AbortController().signal, () => {});
    expect(task.id).toBe("task");
    expect(numbers.sort()).toEqual(["0", "2"]);
    expect(merges).toBe(1);
  });
  it("never merges when any chunk did not succeed", async () => {
    const paths: string[] = [];
    vi.stubGlobal(
      "fetch",
      vi.fn(async (url: string) => {
        paths.push(url);
        return url.includes("/check")
          ? Response.json({ instant: false, taskId: null, uploaded: [] })
          : Response.json({ error: "storage unavailable" }, { status: 500 });
      }),
    );
    await expect(
      upload(file(), new AbortController().signal, () => {}),
    ).rejects.toThrow("storage unavailable");
    expect(paths.some((path) => path.endsWith("/merge"))).toBe(false);
  });
  it("uses instant-upload task without sending chunks or merge", async () => {
    const fetcher = vi
      .fn()
      .mockResolvedValue(
        Response.json({ instant: true, taskId: "existing", uploaded: [] }),
      );
    vi.stubGlobal("fetch", fetcher);
    const task = await upload(file(), new AbortController().signal, () => {});
    expect(task.id).toBe("existing");
    expect(fetcher).toHaveBeenCalledTimes(1);
  });
});
