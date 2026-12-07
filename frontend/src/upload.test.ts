import { describe, it, expect, vi, afterEach } from "vitest";
import { concurrent } from "./upload";
import { streamChat } from "./sse";
afterEach(() => vi.unstubAllGlobals());
describe("upload scheduler", () => {
  it("never exceeds three in-flight requests and waits for all acknowledgements", async () => {
    let active = 0,
      maximum = 0,
      completed = 0;
    await concurrent(
      Array.from({ length: 12 }, (_, i) => i),
      3,
      async () => {
        active++;
        maximum = Math.max(maximum, active);
        await new Promise((resolve) => setTimeout(resolve, 2));
        active--;
        completed++;
      },
    );
    expect(maximum).toBe(3);
    expect(completed).toBe(12);
    expect(active).toBe(0);
  });
  it("rejects after existing workers settle when a chunk fails", async () => {
    let active = 0;
    await expect(
      concurrent([0, 1, 2, 3, 4], 3, async (item) => {
        active++;
        try {
          await new Promise((resolve) => setTimeout(resolve, 2));
          if (item === 0) throw new Error("chunk failed");
        } finally {
          active--;
        }
      }),
    ).rejects.toThrow("chunk failed");
    expect(active).toBe(0);
  });
});
describe("SSE parser", () => {
  it("decodes fragmented UTF-8 and CRLF frames", async () => {
    const encoded = new TextEncoder().encode(
      'event:sources\r\ndata:[]\r\n\r\nevent:delta\ndata:{"text":"灵析😀"}\n\nevent:done\ndata:{"ok":true}\n\n',
    );
    const body = new ReadableStream({
      start(controller) {
        for (let i = 0; i < encoded.length; i += 3)
          controller.enqueue(encoded.slice(i, i + 3));
        controller.close();
      },
    });
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue(
          new Response(body, {
            headers: { "Content-Type": "text/event-stream" },
          }),
        ),
    );
    const events: unknown[] = [];
    await streamChat(
      "task",
      "问题",
      new AbortController().signal,
      (event, data) => events.push([event, data]),
    );
    expect(events).toEqual([
      ["sources", []],
      ["delta", { text: "灵析😀" }],
      ["done", { ok: true }],
    ]);
  });
  it("treats an incomplete answer as failure", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue(
          new Response('event:delta\ndata:{"text":"partial"}\n\n'),
        ),
    );
    await expect(
      streamChat("task", "q", new AbortController().signal, () => {}),
    ).rejects.toThrow("回答中断");
  });
  it("surfaces server rate limit errors", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue(
          new Response('{"error":"too many requests"}', { status: 429 }),
        ),
    );
    await expect(
      streamChat("task", "q", new AbortController().signal, () => {}),
    ).rejects.toThrow("too many requests");
  });
});
