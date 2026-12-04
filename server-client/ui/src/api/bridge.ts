/**
 * Browser ↔ Spring over REST / SSE / WebSocket.
 *
 * This layer is NOT gRPC. Vite proxies /api and /ws to Spring (:8080),
 * and Spring performs the actual gRPC call.
 *
 *   React  --fetch/SSE/WS-->  Spring adapters  --gRPC-->  TransactionGrpcService
 */
import type { HealthResponse, StreamHandle } from "../types";

/** GET /api/health — Spring checks gRPC with a Unary GetBalance */
export async function fetchHealth(): Promise<HealthResponse> {
  const res = await fetch("/api/health");
  if (!res.ok) {
    throw new Error("Cannot reach gRPC-backed server");
  }
  return res.json() as Promise<HealthResponse>;
}

/** Unary — POST JSON → Spring BlockingStub.getBalance */
export async function getBalance(accountId: string) {
  const res = await fetch("/api/rpc/get-balance", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ accountId }),
  });
  const data: unknown = await res.json();
  if (!res.ok) {
    const err = data as { error?: string };
    throw new Error(err.error || `HTTP ${res.status}`);
  }
  return data;
}

/**
 * Server Streaming — EventSource (SSE) → Spring async Stub.streamMarketPrices
 * Each SSE "price" event ≈ one gRPC onNext(PriceUpdate).
 */
export function streamMarketPrices(
  symbol: string,
  count: number,
  handlers: {
    onMessage: (payload: unknown) => void;
    onDone: () => void;
    onError: (message: string) => void;
  }
): () => void {
  const params = new URLSearchParams({ symbol, count: String(count) });
  const source = new EventSource(`/api/rpc/stream-market-prices?${params.toString()}`);
  let settled = false;

  const finish = (fn: () => void) => {
    if (settled) return;
    settled = true;
    source.close();
    fn();
  };

  source.addEventListener("price", (event) => {
    handlers.onMessage(JSON.parse((event as MessageEvent).data));
  });

  source.addEventListener("done", () => {
    finish(handlers.onDone);
  });

  source.addEventListener("fail", (event) => {
    finish(() => handlers.onError(String((event as MessageEvent).data || "stream error")));
  });

  source.onerror = () => {
    finish(() => handlers.onError("Market price stream disconnected"));
  };

  return () => {
    settled = true;
    source.close();
  };
}

/**
 * Client / Bidi Streaming — WebSocket → Spring WS handler → gRPC StreamObserver
 *
 * Frame protocol (JSON):
 *   server → client: ready | ack | message | completed | error
 *   client → server: { event: "send", payload } | { event: "complete" }
 */
export function openBackendStream(
  path: string,
  handlers: {
    onReady?: () => void;
    onAck?: (payload: unknown) => void;
    onMessage: (payload: unknown) => void;
    onDone: () => void;
    onError: (message: string) => void;
  }
): StreamHandle {
  const protocol = window.location.protocol === "https:" ? "wss:" : "ws:";
  const socket = new WebSocket(`${protocol}//${window.location.host}${path}`);
  let opened = false;
  let settled = false;
  let queue: Promise<void> = Promise.resolve();

  const fail = (message: string) => {
    if (settled) return;
    settled = true;
    handlers.onError(message);
  };

  const enqueue = (work: () => void) => {
    queue = queue
      .then(() => waitOpen())
      .then(work)
      .catch((error: unknown) => {
        fail(error instanceof Error ? error.message : "stream error");
      });
  };

  socket.onmessage = (event) => {
    const frame = JSON.parse(String(event.data)) as {
      event?: string;
      payload?: unknown;
      message?: string;
    };

    if (frame.event === "ready") {
      opened = true;
      handlers.onReady?.();
      return;
    }
    if (frame.event === "ack") {
      handlers.onAck?.(frame.payload);
      return;
    }
    if (frame.event === "message") {
      handlers.onMessage(frame.payload);
      return;
    }
    if (frame.event === "completed") {
      if (!settled) {
        settled = true;
        handlers.onDone();
      }
      socket.close();
      return;
    }
    if (frame.event === "error") {
      fail(frame.message || "stream error");
    }
  };

  socket.onerror = () => {
    fail("Failed to open stream");
  };

  socket.onclose = () => {
    if (!opened) {
      fail("Cannot open stream. Is the Spring server running?");
    }
  };

  const waitOpen = () =>
    new Promise<void>((resolve, reject) => {
      if (socket.readyState === WebSocket.OPEN) {
        resolve();
        return;
      }
      const timer = window.setTimeout(() => reject(new Error("connection timeout")), 4000);
      socket.addEventListener(
        "open",
        () => {
          window.clearTimeout(timer);
          resolve();
        },
        { once: true }
      );
    });

  return {
    send: (payload) => {
      enqueue(() => {
        if (socket.readyState === WebSocket.OPEN) {
          socket.send(JSON.stringify({ event: "send", payload }));
        }
      });
    },
    complete: () => {
      enqueue(() => {
        if (socket.readyState === WebSocket.OPEN) {
          socket.send(JSON.stringify({ event: "complete" }));
        }
      });
    },
    close: () => {
      settled = true;
      if (socket.readyState === WebSocket.OPEN || socket.readyState === WebSocket.CONNECTING) {
        socket.close();
      }
    },
  };
}
