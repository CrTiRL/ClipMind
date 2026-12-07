export interface MediaTask {
  id: string;
  fileMd5: string;
  fileName: string;
  status: number;
}
export interface TaskStatus {
  taskId: string;
  status: number;
  error: string;
  fileName: string;
}
export interface Result {
  transcription: string;
  segments: { start: number; end: number; text: string }[];
  summary: {
    title: string;
    chapters: { time: string; title: string; summary: string }[];
    keyPoints: string[];
    timeline: { time: string; event: string }[];
  };
}
export interface HashResult {
  md5: string;
  chunks: string[];
}
export interface Source {
  citation: number;
  position: number;
  text: string;
  score: number;
}
