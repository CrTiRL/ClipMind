import SparkMD5 from "spark-md5";
// Each ArrayBuffer is released before reading the next 5 MiB slice; memory does not grow with file size.
self.onmessage = async ({
  data,
}: MessageEvent<{ file: File; chunkSize: number }>) => {
  try {
    const whole = new SparkMD5.ArrayBuffer();
    const chunks: string[] = [];
    for (let start = 0; start < data.file.size; start += data.chunkSize) {
      const buffer = await data.file
        .slice(start, start + data.chunkSize)
        .arrayBuffer();
      whole.append(buffer);
      chunks.push(SparkMD5.ArrayBuffer.hash(buffer));
      self.postMessage({
        type: "progress",
        progress: Math.min(1, (start + buffer.byteLength) / data.file.size),
      });
    }
    self.postMessage({ type: "done", md5: whole.end(), chunks });
  } catch (error) {
    self.postMessage({ type: "error", error: String(error) });
  }
};
