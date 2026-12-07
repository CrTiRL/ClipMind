import { createHash } from 'node:crypto';
import assert from 'node:assert/strict';

// Run against an already-started demo backend, or through the Vite proxy.
const base = process.env.CLIPMIND_BASE_URL || 'http://127.0.0.1:5173';
const chunkSize = 5 * 1024 * 1024;
const bytes = Buffer.alloc(chunkSize + 1024, 7);
const digest = (value) => createHash('md5').update(value).digest('hex');
const md5 = digest(bytes);
let requests = 0;
async function call(path, init = {}) {
  const response = await fetch(base + path, { ...init, signal: AbortSignal.timeout(15000) });
  requests++;
  assert.equal(response.status, 200, `${path}: ${await response.clone().text()}`);
  return response;
}
const post = (body) => ({ method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body) });

const home = await call('/');
assert.match(await home.text(), /ClipMind/);
const check = await (await call(`/api/upload/check?md5=${md5}`)).json();
const total = Math.ceil(bytes.length / chunkSize);
if (!check.instant) {
  for (let number = 0; number < total; number++) {
    if (check.uploaded.includes(number)) continue;
    const part = bytes.subarray(number * chunkSize, (number + 1) * chunkSize);
    const form = new FormData();
    form.append('md5', md5);
    form.append('chunkNumber', String(number));
    form.append('chunkMd5', digest(part));
    form.append('file', new Blob([part]), `${number}.part`);
    await call('/api/upload/chunk', {method: 'POST', body: form});
  }
  const resumed = await (await call(`/api/upload/check?md5=${md5}`)).json();
  assert.deepEqual(resumed.uploaded.sort(), [0, 1]);
}
const merged = await (await call('/api/upload/merge', post({md5, total, fileName: 'clipmind-smoke.mp4'}))).json();
const duplicate = await (await call('/api/upload/merge', post({md5, total, fileName: 'clipmind-smoke.mp4'}))).json();
assert.equal(merged.id, duplicate.id);
const task = await (await call('/api/tasks/analyze', post({fileMd5: md5}))).json();
assert.equal(task.taskId, merged.id);
let status;
for (let attempt = 0; attempt < 10; attempt++) {
  status = await (await call(`/api/tasks/${task.taskId}/status`)).json();
  if (status.status === 3 || status.status === 4) break;
  await new Promise(resolve => setTimeout(resolve, 300));
}
assert.equal(status.status, 3, JSON.stringify(status));
const result = await (await call(`/api/tasks/${task.taskId}/result`)).json();
assert.ok(result.transcription.length > 0);
assert.ok(Array.isArray(result.summary.chapters));
const stream = await call('/api/chat/stream', post({taskId: task.taskId, question: '分片上传'}));
assert.match(stream.headers.get('Content-Type'), /text\/event-stream/);
const events = await stream.text();
for (const event of ['sources', 'delta', 'done']) assert.ok(events.includes(`event:${event}`), event);
console.log(JSON.stringify({success: true, base, requests, chunks: total, taskId: task.taskId, status: status.status, sse: ['sources', 'delta', 'done']}));
