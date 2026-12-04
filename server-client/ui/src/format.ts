import type { LogKind, SessionStatus } from "./types";

export function uid(): string {
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
}

export function formatTime(ts: number): string {
  return new Date(ts).toLocaleTimeString("ko-KR", {
    hour12: false,
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
  });
}

export function formatElapsed(ms: number): string {
  if (ms < 1000) return `${ms}ms`;
  return `${(ms / 1000).toFixed(2)}s`;
}

export function statusLabel(status: SessionStatus): string {
  switch (status) {
    case "running":
      return "STREAMING";
    case "completed":
      return "COMPLETED";
    case "error":
      return "ERROR";
    default:
      return "IDLE";
  }
}

export function kindLabel(kind: LogKind): string {
  switch (kind) {
    case "send":
      return "TX";
    case "recv":
      return "RX";
    case "error":
      return "ERR";
    default:
      return "SYS";
  }
}
