import { useEffect } from "react";
import type { CSSProperties } from "react";
import { METHODS } from "../api/catalog";
import type { FlowActor, FlowHop, MethodDef, MethodId } from "../types";

const ACTORS: { id: FlowActor; title: string; note: string }[] = [
  { id: "client", title: "Client", note: "stub · 호출하는 쪽" },
  { id: "server", title: "Server", note: "service · 처리하는 쪽" },
];

const COL: Record<FlowActor, 1 | 2> = { client: 1, server: 2 };

export function FlowBoard({
  method,
  onSelect,
  onClose,
}: {
  method: MethodDef;
  onSelect: (id: MethodId) => void;
  onClose: () => void;
}) {
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") onClose();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);

  return (
    <div className="flow-overlay" role="dialog" aria-labelledby="flow-title">
      <button type="button" className="flow-backdrop" aria-label="닫기" onClick={onClose} />
      <div className="flow-sheet">
        <header className="flow-head">
          <div>
            <p className="eyebrow">gRPC</p>
            <h2 id="flow-title">통신 패턴</h2>
          </div>
          <button type="button" className="ghost" onClick={onClose}>
            닫기 Esc
          </button>
        </header>

        <p className="flow-lead">
          패턴은 <code>.proto</code>에서 <code>stream</code>이 어디에 붙는지로 갈립니다.
          <code>UploadImage</code>는 Client Streaming 응용입니다.
        </p>

        <div className="arch-row is-rpc">
          <div className="arch-node is-client">
            <strong>Client</strong>
            <code>stub</code>
            <span>요청을 보내고 응답을 받습니다.</span>
          </div>
          <div className="arch-mid" aria-hidden="true">
            <em>gRPC</em>
            <span>HTTP/2 · Protobuf</span>
          </div>
          <div className="arch-node is-server">
            <strong>Server</strong>
            <code>TransactionService</code>
            <span>RPC를 구현하고 메시지를 돌려줍니다.</span>
          </div>
        </div>

        <div className="flow-tabs">
          {METHODS.map((item) => (
            <button
              key={item.id}
              type="button"
              className={`flow-tab is-${item.pattern} ${item.id === method.id ? "is-on" : ""}`}
              style={{ "--tone": `var(--${item.pattern})` } as CSSProperties}
              onClick={() => onSelect(item.id)}
            >
              {item.rpc}
              <small>{item.streamNote}</small>
            </button>
          ))}
        </div>

        <pre className="proto-line">{method.proto}</pre>
        <SequenceDiagram method={method} />
      </div>
    </div>
  );
}

export function SequenceStrip({ method }: { method: MethodDef }) {
  return (
    <div className="seq-strip">
      <div className="preview-label">Client ↔ Server</div>
      <SequenceDiagram method={method} compact />
    </div>
  );
}

function SequenceDiagram({ method, compact = false }: { method: MethodDef; compact?: boolean }) {
  return (
    <div className={`seq ${compact ? "is-compact" : ""}`}>
      <div className="seq-actors">
        {ACTORS.map((actor) => (
          <div key={actor.id} className={`seq-actor is-${actor.id}`}>
            <strong>{actor.title}</strong>
            <code>{actor.note}</code>
          </div>
        ))}
      </div>
      <ol className="seq-hops">
        {method.hops.map((hop, index) => (
          <HopRow key={`${hop.label}-${index}`} hop={hop} index={index} />
        ))}
      </ol>
    </div>
  );
}

function HopRow({ hop, index }: { hop: FlowHop; index: number }) {
  const from = COL[hop.from];
  const to = COL[hop.to];
  const start = Math.min(from, to);
  const span = Math.abs(to - from);
  const back = from > to;
  const left = ((start - 1) / 2) * 100 + 25;
  const width = (span / 2) * 100;

  return (
    <li className={`seq-hop ${back ? "is-back" : "is-fwd"} ${hop.repeat ? "is-repeat" : ""}`}>
      <span className="seq-idx">{String(index + 1).padStart(2, "0")}</span>
      <div className="seq-track">
        <span className="seq-arrow" style={{ left: `${left}%`, width: `${width}%` }}>
          <i />
        </span>
        <span className="seq-dot is-from" style={{ left: `${((from - 1) / 2) * 100 + 25}%` }} />
        <span className="seq-dot is-to" style={{ left: `${((to - 1) / 2) * 100 + 25}%` }} />
      </div>
      <span className="seq-label">
        {hop.label}
        {hop.repeat ? "  × N" : ""}
      </span>
    </li>
  );
}
