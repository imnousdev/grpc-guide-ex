/**
 * Studio UI state + Spring API actions (zustand).
 *
 * Components subscribe to slices of this store.
 * Side effects call `api/bridge` (REST/SSE/WS) — not inside presentational components.
 */
import { create } from "zustand";
import {
  fetchHealth,
  getBalance,
  openBackendStream,
  streamMarketPrices,
} from "../api/bridge";
import { methodById } from "../api/catalog";
import { uid } from "../format";
import type {
  HealthResponse,
  ImageDraft,
  LogItem,
  MethodId,
  SessionStatus,
  StreamHandle,
  TransactionDraft,
} from "../types";

const INITIAL_TX: TransactionDraft[] = [
  { id: "tx-1", accountId: "ACC-001", symbol: "AAPL", quantity: 10, price: 150 },
  { id: "tx-2", accountId: "ACC-001", symbol: "GOOG", quantity: 5, price: 2800 },
  { id: "tx-3", accountId: "ACC-002", symbol: "TSLA", quantity: 3, price: 240 },
];

const EMPTY_IMAGE: ImageDraft = {
  name: "",
  contentType: "",
  size: 0,
  previewUrl: null,
  bytes: null,
};

const MAX_IMAGE_BYTES = 5 * 1024 * 1024;

function bytesToBase64(bytes: Uint8Array): string {
  let binary = "";
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunk));
  }
  return btoa(binary);
}

/** Module-level handles — not React state (avoid stale closures on stream callbacks) */
let stopServerStream: (() => void) | null = null;
let activeStream: StreamHandle | null = null;
let sessionLive = false;

interface StudioState {
  methodId: MethodId;
  health: HealthResponse | null;
  healthError: boolean;
  status: SessionStatus;
  logs: LogItem[];
  selectedId: string | null;
  startedAt: number | null;
  endedAt: number | null;
  now: number;
  accountId: string;
  symbol: string;
  count: number;
  transactions: TransactionDraft[];
  chatText: string;
  image: ImageDraft;
  chunkSize: number;
  streamOpen: boolean;
  flowOpen: boolean;

  selectMethod: (id: MethodId) => void;
  setFlowOpen: (open: boolean) => void;
  setAccountId: (value: string) => void;
  setSymbol: (value: string) => void;
  setCount: (value: number) => void;
  setTransactions: (next: TransactionDraft[]) => void;
  setChatText: (value: string) => void;
  setChunkSize: (value: number) => void;
  setSelectedId: (id: string | null) => void;
  setNow: (value: number) => void;

  pushLog: (item: Omit<LogItem, "id" | "at"> & { at?: number }) => LogItem;
  resetSession: () => void;
  pingHealth: () => Promise<void>;
  setImageFile: (file: File | null) => Promise<void>;

  runUnary: () => Promise<void>;
  runServerStream: () => void;
  openClientStream: () => void;
  sendTransaction: (tx: TransactionDraft) => void;
  sendAllTransactions: () => void;
  completeClientStream: () => void;
  openBidi: () => void;
  sendChat: () => void;
  completeBidi: () => void;
  openImageUpload: () => void;
  sendImageChunks: () => void;
  completeImageUpload: () => void;
  dispose: () => void;
}

function beginSession(get: () => StudioState, set: (p: Partial<StudioState>) => void, title: string) {
  stopServerStream?.();
  stopServerStream = null;
  activeStream?.close();
  activeStream = null;
  sessionLive = true;
  set({
    streamOpen: false,
    logs: [],
    selectedId: null,
    status: "running",
    startedAt: Date.now(),
    endedAt: null,
  });
  get().pushLog({ kind: "meta", title, at: Date.now() });
}

function finishSession(get: () => StudioState, set: (p: Partial<StudioState>) => void, ok: boolean, title: string) {
  if (!sessionLive) return;
  sessionLive = false;
  set({
    status: ok ? "completed" : "error",
    endedAt: Date.now(),
    streamOpen: false,
  });
  activeStream = null;
  stopServerStream = null;
  get().pushLog({ kind: ok ? "meta" : "error", title });
}

export const useStudioStore = create<StudioState>((set, get) => ({
  methodId: "getBalance",
  health: null,
  healthError: false,
  status: "idle",
  logs: [],
  selectedId: null,
  startedAt: null,
  endedAt: null,
  now: Date.now(),
  accountId: "ACC-001",
  symbol: "AAPL",
  count: 5,
  transactions: INITIAL_TX,
  chatText: "Should I buy AAPL?",
  image: EMPTY_IMAGE,
  chunkSize: 4096,
  streamOpen: false,
  flowOpen: false,

  selectMethod: (id) => {
    if (id === get().methodId) return;
    get().resetSession();
    set({ methodId: id });
  },
  setFlowOpen: (flowOpen) => set({ flowOpen }),
  setAccountId: (accountId) => set({ accountId }),
  setSymbol: (symbol) => set({ symbol }),
  setCount: (count) => set({ count }),
  setTransactions: (transactions) => set({ transactions }),
  setChatText: (chatText) => set({ chatText }),
  setChunkSize: (chunkSize) => set({ chunkSize }),
  setSelectedId: (selectedId) => set({ selectedId }),
  setNow: (now) => set({ now }),

  pushLog: (item) => {
    const next: LogItem = { id: uid(), at: item.at ?? Date.now(), ...item };
    set((state) => ({ logs: [...state.logs, next], selectedId: next.id }));
    return next;
  },

  resetSession: () => {
    stopServerStream?.();
    stopServerStream = null;
    activeStream?.close();
    activeStream = null;
    sessionLive = false;
    set({
      streamOpen: false,
      status: "idle",
      logs: [],
      selectedId: null,
      startedAt: null,
      endedAt: null,
    });
  },

  pingHealth: async () => {
    try {
      const data = await fetchHealth();
      set({ health: data, healthError: false });
    } catch {
      set({ health: null, healthError: true });
    }
  },

  setImageFile: async (file) => {
    const prev = get().image.previewUrl;
    if (prev) URL.revokeObjectURL(prev);

    if (!file) {
      set({ image: EMPTY_IMAGE });
      return;
    }
    if (file.size > MAX_IMAGE_BYTES) {
      get().pushLog({ kind: "error", title: "Image must be 5MB or smaller" });
      set({ image: EMPTY_IMAGE });
      return;
    }
    const buffer = new Uint8Array(await file.arrayBuffer());
    set({
      image: {
        name: file.name,
        contentType: file.type || "application/octet-stream",
        size: file.size,
        previewUrl: URL.createObjectURL(file),
        bytes: buffer,
      },
    });
  },

  runUnary: async () => {
    const { accountId } = get();
    beginSession(get, set, `GetBalance(${accountId})`);
    get().pushLog({ kind: "send", title: "BalanceRequest", body: { accountId } });
    try {
      const data = await getBalance(accountId);
      get().pushLog({ kind: "recv", title: "BalanceResponse", body: data });
      finishSession(get, set, true, "unary completed");
    } catch (error) {
      finishSession(get, set, false, error instanceof Error ? error.message : "request failed");
    }
  },

  runServerStream: () => {
    const { symbol, count } = get();
    beginSession(get, set, `StreamMarketPrices(${symbol}, ${count})`);
    get().pushLog({ kind: "send", title: "MarketRequest", body: { symbol, count } });
    stopServerStream = streamMarketPrices(symbol, count, {
      onMessage: (payload) => {
        const body = payload as { symbol?: string; price?: number };
        get().pushLog({
          kind: "recv",
          title: `PriceUpdate ${body.symbol ?? ""} ${body.price ?? ""}`.trim(),
          body: payload,
        });
      },
      onDone: () => finishSession(get, set, true, "server stream completed"),
      onError: (message) => finishSession(get, set, false, message),
    });
  },

  openClientStream: () => {
    beginSession(get, set, "SubmitTransactions stream open");
    activeStream = openBackendStream("/ws/grpc/client-stream", {
      onReady: () => {
        set({ streamOpen: true });
        get().pushLog({ kind: "meta", title: "client stream ready" });
      },
      onAck: (payload) => get().pushLog({ kind: "send", title: "Transaction", body: payload }),
      onMessage: (payload) => get().pushLog({ kind: "recv", title: "TransactionSummary", body: payload }),
      onDone: () => finishSession(get, set, true, "client stream completed"),
      onError: (message) => finishSession(get, set, false, message),
    });
  },

  sendTransaction: (tx) => {
    activeStream?.send({
      accountId: tx.accountId,
      symbol: tx.symbol,
      quantity: tx.quantity,
      price: tx.price,
    });
  },

  sendAllTransactions: () => {
    get().transactions.forEach((tx) => get().sendTransaction(tx));
  },

  completeClientStream: () => {
    get().pushLog({ kind: "meta", title: "client completed stream" });
    activeStream?.complete();
  },

  openBidi: () => {
    beginSession(get, set, "ChatWithAdvisor stream open");
    activeStream = openBackendStream("/ws/grpc/bidi", {
      onReady: () => {
        set({ streamOpen: true });
        get().pushLog({ kind: "meta", title: "bidi stream ready" });
      },
      onAck: (payload) => {
        const body = payload as { text?: string };
        get().pushLog({ kind: "send", title: `client: ${body.text ?? ""}`, body: payload });
      },
      onMessage: (payload) => {
        const body = payload as { sender?: string; text?: string };
        get().pushLog({
          kind: "recv",
          title: `${body.sender ?? "advisor"}: ${body.text ?? ""}`,
          body: payload,
        });
      },
      onDone: () => finishSession(get, set, true, "bidi stream completed"),
      onError: (message) => finishSession(get, set, false, message),
    });
  },

  sendChat: () => {
    const text = get().chatText.trim();
    if (!text) return;
    activeStream?.send({ sender: "client", text });
    set({ chatText: "" });
  },

  completeBidi: () => {
    get().pushLog({ kind: "meta", title: "client completed stream" });
    activeStream?.complete();
  },

  openImageUpload: () => {
    const { image } = get();
    beginSession(get, set, `UploadImage(${image.name || "image"})`);
    activeStream = openBackendStream("/ws/grpc/image-upload", {
      onReady: () => {
        set({ streamOpen: true });
        get().pushLog({ kind: "meta", title: "image upload stream ready" });
      },
      onAck: (payload) => {
        const body = payload as { type?: string; filename?: string; bytes?: number; index?: number };
        if (body.type === "meta") {
          get().pushLog({ kind: "send", title: `ImageMeta ${body.filename ?? ""}`.trim(), body: payload });
        } else {
          get().pushLog({
            kind: "send",
            title: `data chunk #${(body.index ?? 0) + 1} (${body.bytes ?? 0} B)`,
            body: payload,
          });
        }
      },
      onMessage: (payload) => get().pushLog({ kind: "recv", title: "UploadResult", body: payload }),
      onDone: () => finishSession(get, set, true, "image upload completed"),
      onError: (message) => finishSession(get, set, false, message),
    });
  },

  sendImageChunks: () => {
    const { image, chunkSize } = get();
    if (!image.bytes || !activeStream) return;

    activeStream.send({
      type: "meta",
      filename: image.name,
      contentType: image.contentType,
    });

    let index = 0;
    for (let offset = 0; offset < image.bytes.length; offset += chunkSize) {
      const slice = image.bytes.subarray(offset, offset + chunkSize);
      activeStream.send({
        type: "data",
        index,
        dataBase64: bytesToBase64(slice),
      });
      index += 1;
    }
  },

  completeImageUpload: () => {
    get().pushLog({ kind: "meta", title: "client completed stream" });
    activeStream?.complete();
  },

  dispose: () => {
    stopServerStream?.();
    stopServerStream = null;
    activeStream?.close();
    activeStream = null;
    sessionLive = false;
    const url = get().image.previewUrl;
    if (url) URL.revokeObjectURL(url);
  },
}));

export function useCurrentMethod() {
  return methodById(useStudioStore((s) => s.methodId));
}
