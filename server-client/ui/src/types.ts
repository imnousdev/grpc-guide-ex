export type FlowActor = "client" | "server";

export interface FlowHop {
  from: FlowActor;
  to: FlowActor;
  label: string;
  repeat?: boolean;
}

export type Pattern = "unary" | "server" | "client" | "bidi";

export type MethodId =
  | "getBalance"
  | "streamMarketPrices"
  | "submitTransactions"
  | "chatWithAdvisor"
  | "uploadImage";

export type SessionStatus = "idle" | "running" | "completed" | "error";

export type LogKind = "send" | "recv" | "meta" | "error";

export interface LogItem {
  id: string;
  at: number;
  kind: LogKind;
  title: string;
  body?: unknown;
}

export interface MethodDef {
  id: MethodId;
  rpc: string;
  pattern: Pattern;
  patternLabel: string;
  arrow: string;
  title: string;
  summary: string;
  proto: string;
  hint: string;
  streamNote: string;
  hops: FlowHop[];
}

export interface HealthResponse {
  status: string;
  httpPort: number;
  grpcPort: number;
  service: string;
  note: string;
}

export interface TransactionDraft {
  id: string;
  accountId: string;
  symbol: string;
  quantity: number;
  price: number;
}

export interface ImageDraft {
  name: string;
  contentType: string;
  size: number;
  previewUrl: string | null;
  bytes: Uint8Array | null;
}

export interface StreamHandle {
  send: (payload: Record<string, unknown>) => void;
  complete: () => void;
  close: () => void;
}
