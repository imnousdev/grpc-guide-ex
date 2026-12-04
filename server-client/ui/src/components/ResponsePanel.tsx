import { useEffect, useRef } from "react";
import { formatElapsed, formatTime, kindLabel } from "../format";
import { useCurrentMethod, useStudioStore } from "../store/studioStore";
import { JsonView } from "./JsonView";

/** Response timeline — binds to studioStore logs only */
export function ResponsePanel() {
  const method = useCurrentMethod();
  const status = useStudioStore((s) => s.status);
  const logs = useStudioStore((s) => s.logs);
  const startedAt = useStudioStore((s) => s.startedAt);
  const endedAt = useStudioStore((s) => s.endedAt);
  const now = useStudioStore((s) => s.now);
  const selectedId = useStudioStore((s) => s.selectedId);
  const setSelectedId = useStudioStore((s) => s.setSelectedId);
  const resetSession = useStudioStore((s) => s.resetSession);

  const scroller = useRef<HTMLDivElement>(null);
  const selected = logs.find((item) => item.id === selectedId) ?? logs[logs.length - 1];
  const elapsed = startedAt ? (endedAt ?? now) - startedAt : 0;
  const recvCount = logs.filter((item) => item.kind === "recv").length;

  useEffect(() => {
    const el = scroller.current;
    if (!el) return;
    el.scrollTop = el.scrollHeight;
  }, [logs]);

  return (
    <section className="pane pane-response">
      <header className="pane-head">
        <div>
          <p className="eyebrow">Response · 수신</p>
          <h2>
            {recvCount} message{recvCount === 1 ? "" : "s"}
            {startedAt ? ` · ${formatElapsed(elapsed)}` : ""}
          </h2>
        </div>
        <div className="pane-actions">
          <span className={`status-pill is-${status}`}>{status.toUpperCase()}</span>
          <button type="button" className="ghost" onClick={resetSession} disabled={logs.length === 0}>
            Clear
          </button>
        </div>
      </header>

      <div className="timeline" ref={scroller}>
        {logs.length === 0 ? (
          <div className="empty">
            <strong>아직 메시지가 없습니다</strong>
            <p>
              서버가 보낸 응답이 여기 쌓입니다. <em>{method.patternLabel}</em>이면 {method.summary}입니다.
            </p>
          </div>
        ) : (
          logs.map((item) => (
            <button
              key={item.id}
              type="button"
              className={`log-row is-${item.kind} ${selected?.id === item.id ? "is-active" : ""}`}
              onClick={() => setSelectedId(item.id)}
            >
              <span className="log-kind">{kindLabel(item.kind)}</span>
              <span className="log-title">{item.title}</span>
              <time>{formatTime(item.at)}</time>
            </button>
          ))
        )}
      </div>

      <div className="inspector">
        <div className="preview-label">{selected ? selected.title : "메시지"}</div>
        {selected?.body !== undefined ? (
          <JsonView value={selected.body} />
        ) : (
          <p className="inspector-empty">메시지를 선택하면 JSON을 볼 수 있습니다.</p>
        )}
      </div>
    </section>
  );
}
