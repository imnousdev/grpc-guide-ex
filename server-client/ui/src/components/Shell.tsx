import type { CSSProperties } from "react";
import { METHODS } from "../api/catalog";
import { statusLabel } from "../format";
import { useCurrentMethod, useStudioStore } from "../store/studioStore";

export function TopBar() {
  const method = useCurrentMethod();
  const health = useStudioStore((s) => s.health);
  const healthError = useStudioStore((s) => s.healthError);
  const status = useStudioStore((s) => s.status);
  const setFlowOpen = useStudioStore((s) => s.setFlowOpen);
  const online = Boolean(health) && !healthError && health?.status === "ok";

  return (
    <header className="topbar">
      <div className="brand">
        <span className="brand-mark" aria-hidden="true">
          <i />
          <i />
          <i />
          <i />
        </span>
        <div>
          <strong>gRPC Studio</strong>
          <span>RPC 패턴 + 응용</span>
        </div>
      </div>

      <div className="topbar-meta">
        <button type="button" className="ghost flow-trigger" onClick={() => setFlowOpen(true)}>
          패턴 도식
        </button>
        <code>transaction.TransactionService/{method.rpc}</code>
        <span className={`status-pill is-${status}`}>{statusLabel(status)}</span>
        <span className={`conn ${online ? "is-on" : "is-off"}`}>
          <span className="conn-dot" />
          {online ? "서비스 연결됨" : "서버 대기"}
        </span>
      </div>
    </header>
  );
}

export function MethodNav() {
  const current = useStudioStore((s) => s.methodId);
  const selectMethod = useStudioStore((s) => s.selectMethod);

  return (
    <aside className="nav">
      <div className="nav-label">Methods</div>
      <ul>
        {METHODS.map((item) => (
          <li key={item.id}>
            <button
              type="button"
              className={`method-card is-${item.pattern} ${current === item.id ? "is-active" : ""}`}
              onClick={() => selectMethod(item.id)}
              style={{ "--tone": `var(--${item.pattern})` } as CSSProperties}
            >
              <span className="method-rpc">{item.rpc}</span>
              <span className="method-title">{item.title}</span>
              <span className="method-tags">
                <em>{item.patternLabel}</em>
                <span>{item.arrow}</span>
              </span>
            </button>
          </li>
        ))}
      </ul>
      <p className="nav-footnote">
        proto의 <code>stream</code> 위치가 패턴을 정합니다. 메시지를 몇 번 주고받는지 확인해 보세요.
      </p>
    </aside>
  );
}
