import type { FormEvent, ReactNode } from "react";
import type { ImageDraft, MethodDef, TransactionDraft } from "../types";
import { useCurrentMethod, useStudioStore } from "../store/studioStore";
import { SequenceStrip } from "./FlowBoard";
import { JsonView } from "./JsonView";

const ACCOUNTS = ["ACC-001", "ACC-002", "ACC-999"];
const SYMBOLS = ["AAPL", "GOOG", "TSLA", "NVDA"];
const MAX_IMAGE_BYTES = 5 * 1024 * 1024;

function hintNodes(text: string): ReactNode[] {
  return text.split(/(`[^`]+`)/g).map((part, index) =>
    part.startsWith("`") ? <code key={index}>{part.slice(1, -1)}</code> : part
  );
}

/** Form UI — reads/writes studioStore; does not call gRPC bridge directly */
export function RequestPanel() {
  const method = useCurrentMethod();
  const running = useStudioStore((s) => s.status === "running");
  const streamOpen = useStudioStore((s) => s.streamOpen);
  const accountId = useStudioStore((s) => s.accountId);
  const symbol = useStudioStore((s) => s.symbol);
  const count = useStudioStore((s) => s.count);
  const transactions = useStudioStore((s) => s.transactions);
  const chatText = useStudioStore((s) => s.chatText);
  const image = useStudioStore((s) => s.image);
  const chunkSize = useStudioStore((s) => s.chunkSize);

  const preview = previewOf(method, {
    accountId,
    symbol,
    count,
    transactions,
    chatText,
    image,
    chunkSize,
  });

  return (
    <section className="pane pane-request">
      <header className="pane-head">
        <div>
          <p className="eyebrow">Request · 송신</p>
          <h2>{method.rpc}</h2>
        </div>
        <span className={`pattern-chip is-${method.pattern}`}>{method.patternLabel}</span>
      </header>

      <p className="pane-lead">{hintNodes(method.hint)}</p>
      <pre className="proto-line">{method.proto}</pre>
      <SequenceStrip method={method} />

      <div className="fields">
        {method.id === "getBalance" && <UnaryFields running={running} />}
        {method.id === "streamMarketPrices" && <ServerFields running={running} />}
        {method.id === "submitTransactions" && <ClientFields streamOpen={streamOpen} />}
        {method.id === "chatWithAdvisor" && <BidiFields streamOpen={streamOpen} />}
        {method.id === "uploadImage" && <UploadFields running={running} streamOpen={streamOpen} />}
      </div>

      <div className="preview-block">
        <div className="preview-label">보낼 메시지</div>
        <JsonView value={preview} />
      </div>
    </section>
  );
}

function UnaryFields({ running }: { running: boolean }) {
  const accountId = useStudioStore((s) => s.accountId);
  const setAccountId = useStudioStore((s) => s.setAccountId);
  const runUnary = useStudioStore((s) => s.runUnary);

  return (
    <>
      <label className="field">
        <span>account_id</span>
        <input value={accountId} onChange={(e) => setAccountId(e.target.value)} placeholder="ACC-001" />
      </label>
      <div className="chip-row">
        {ACCOUNTS.map((id) => (
          <button
            key={id}
            type="button"
            className={`chip ${accountId === id ? "is-on" : ""}`}
            onClick={() => setAccountId(id)}
          >
            {id}
          </button>
        ))}
      </div>
      <button className="primary" type="button" disabled={running} onClick={() => void runUnary()}>
        Invoke RPC
      </button>
    </>
  );
}

function ServerFields({ running }: { running: boolean }) {
  const symbol = useStudioStore((s) => s.symbol);
  const count = useStudioStore((s) => s.count);
  const setSymbol = useStudioStore((s) => s.setSymbol);
  const setCount = useStudioStore((s) => s.setCount);
  const runServerStream = useStudioStore((s) => s.runServerStream);

  return (
    <>
      <label className="field">
        <span>symbol</span>
        <input value={symbol} onChange={(e) => setSymbol(e.target.value.toUpperCase())} />
      </label>
      <div className="chip-row">
        {SYMBOLS.map((sym) => (
          <button
            key={sym}
            type="button"
            className={`chip ${symbol === sym ? "is-on" : ""}`}
            onClick={() => setSymbol(sym)}
          >
            {sym}
          </button>
        ))}
      </div>
      <label className="field">
        <span>
          count <em>{count}</em>
        </span>
        <input
          type="range"
          min={1}
          max={12}
          value={count}
          onChange={(e) => setCount(Number(e.target.value))}
        />
      </label>
      <button className="primary" type="button" disabled={running} onClick={runServerStream}>
        Start stream
      </button>
    </>
  );
}

function ClientFields({ streamOpen }: { streamOpen: boolean }) {
  const transactions = useStudioStore((s) => s.transactions);
  const setTransactions = useStudioStore((s) => s.setTransactions);
  const openClientStream = useStudioStore((s) => s.openClientStream);
  const sendTransaction = useStudioStore((s) => s.sendTransaction);
  const sendAllTransactions = useStudioStore((s) => s.sendAllTransactions);
  const completeClientStream = useStudioStore((s) => s.completeClientStream);

  const update = (id: string, patch: Partial<TransactionDraft>) => {
    setTransactions(transactions.map((tx) => (tx.id === id ? { ...tx, ...patch } : tx)));
  };

  const add = () => {
    setTransactions([
      ...transactions,
      {
        id: `tx-${Date.now()}`,
        accountId: "ACC-001",
        symbol: "MSFT",
        quantity: 4,
        price: 410,
      },
    ]);
  };

  return (
    <>
      <div className="tx-list">
        {transactions.map((tx, index) => (
          <article key={tx.id} className="tx-card">
            <header>
              <strong>#{index + 1}</strong>
              <div>
                {streamOpen && (
                  <button type="button" className="ghost" onClick={() => sendTransaction(tx)}>
                    보내기
                  </button>
                )}
                <button
                  type="button"
                  className="ghost danger"
                  onClick={() => setTransactions(transactions.filter((item) => item.id !== tx.id))}
                >
                  삭제
                </button>
              </div>
            </header>
            <div className="tx-grid">
              <input value={tx.accountId} onChange={(e) => update(tx.id, { accountId: e.target.value })} />
              <input value={tx.symbol} onChange={(e) => update(tx.id, { symbol: e.target.value.toUpperCase() })} />
              <input
                type="number"
                value={tx.quantity}
                onChange={(e) => update(tx.id, { quantity: Number(e.target.value) })}
              />
              <input
                type="number"
                value={tx.price}
                onChange={(e) => update(tx.id, { price: Number(e.target.value) })}
              />
            </div>
          </article>
        ))}
      </div>
      <button type="button" className="ghost wide" onClick={add}>
        + 거래 추가
      </button>
      <div className="action-row">
        {!streamOpen ? (
          <button className="primary" type="button" onClick={openClientStream}>
            스트림 열기
          </button>
        ) : (
          <>
            <button className="primary" type="button" onClick={sendAllTransactions}>
              모두 보내기
            </button>
            <button className="secondary" type="button" onClick={completeClientStream}>
              Complete
            </button>
          </>
        )}
      </div>
    </>
  );
}

function BidiFields({ streamOpen }: { streamOpen: boolean }) {
  const chatText = useStudioStore((s) => s.chatText);
  const setChatText = useStudioStore((s) => s.setChatText);
  const openBidi = useStudioStore((s) => s.openBidi);
  const sendChat = useStudioStore((s) => s.sendChat);
  const completeBidi = useStudioStore((s) => s.completeBidi);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    sendChat();
  };

  return (
    <>
      {!streamOpen ? (
        <button className="primary" type="button" onClick={openBidi}>
          스트림 열기
        </button>
      ) : (
        <form className="chat-form" onSubmit={submit}>
          <label className="field">
            <span>text</span>
            <input
              value={chatText}
              onChange={(e) => setChatText(e.target.value)}
              placeholder="Should I buy AAPL?"
            />
          </label>
          <div className="action-row">
            <button className="primary" type="submit" disabled={!chatText.trim()}>
              Send
            </button>
            <button className="secondary" type="button" onClick={completeBidi}>
              Complete
            </button>
          </div>
        </form>
      )}
    </>
  );
}

function UploadFields({ running, streamOpen }: { running: boolean; streamOpen: boolean }) {
  const image = useStudioStore((s) => s.image);
  const chunkSize = useStudioStore((s) => s.chunkSize);
  const setChunkSize = useStudioStore((s) => s.setChunkSize);
  const setImageFile = useStudioStore((s) => s.setImageFile);
  const openImageUpload = useStudioStore((s) => s.openImageUpload);
  const sendImageChunks = useStudioStore((s) => s.sendImageChunks);
  const completeImageUpload = useStudioStore((s) => s.completeImageUpload);

  const hasFile = Boolean(image.bytes && image.size > 0);
  const chunkCount = hasFile ? Math.ceil(image.size / chunkSize) : 0;

  return (
    <>
      <label className="field">
        <span>image file</span>
        <input
          type="file"
          accept="image/*"
          onChange={(e) => void setImageFile(e.target.files?.[0] ?? null)}
        />
      </label>

      {hasFile && (
        <div className="image-card">
          {image.previewUrl && <img src={image.previewUrl} alt={image.name} />}
          <div>
            <strong>{image.name}</strong>
            <span>
              {image.contentType} · {(image.size / 1024).toFixed(1)} KB · {chunkCount} chunks
            </span>
          </div>
        </div>
      )}

      <label className="field">
        <span>
          chunk size <em>{chunkSize} B</em>
        </span>
        <input
          type="range"
          min={1024}
          max={16384}
          step={1024}
          value={chunkSize}
          onChange={(e) => setChunkSize(Number(e.target.value))}
        />
      </label>

      <p className="field-note">최대 {MAX_IMAGE_BYTES / (1024 * 1024)}MB. 첫 메시지는 meta, 이후 data 청크입니다.</p>

      <div className="action-row">
        {!streamOpen ? (
          <button
            className="primary"
            type="button"
            disabled={!hasFile || running}
            onClick={openImageUpload}
          >
            스트림 열기
          </button>
        ) : (
          <>
            <button className="primary" type="button" disabled={!hasFile} onClick={sendImageChunks}>
              청크 모두 보내기
            </button>
            <button className="secondary" type="button" onClick={completeImageUpload}>
              Complete
            </button>
          </>
        )}
      </div>
    </>
  );
}

function previewOf(
  method: MethodDef,
  state: {
    accountId: string;
    symbol: string;
    count: number;
    transactions: TransactionDraft[];
    chatText: string;
    image: ImageDraft;
    chunkSize: number;
  }
): unknown {
  switch (method.id) {
    case "getBalance":
      return { accountId: state.accountId };
    case "streamMarketPrices":
      return { symbol: state.symbol, count: state.count };
    case "submitTransactions":
      return state.transactions.map(({ accountId, symbol, quantity, price }) => ({
        accountId,
        symbol,
        quantity,
        price,
      }));
    case "chatWithAdvisor":
      return { sender: "client", text: state.chatText || "(메시지)" };
    case "uploadImage": {
      const chunkCount = state.image.bytes ? Math.ceil(state.image.size / state.chunkSize) : 0;
      return {
        meta: {
          filename: state.image.name || "(파일 선택)",
          contentType: state.image.contentType || "image/*",
        },
        dataChunks: chunkCount,
        chunkSize: state.chunkSize,
      };
    }
  }
}
