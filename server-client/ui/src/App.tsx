import { useEffect } from "react";
import { FlowBoard } from "./components/FlowBoard";
import { RequestPanel } from "./components/RequestPanel";
import { ResponsePanel } from "./components/ResponsePanel";
import { MethodNav, TopBar } from "./components/Shell";
import { useCurrentMethod, useStudioStore } from "./store/studioStore";

/**
 * Layout shell only.
 * Session state lives in `store/studioStore` → `api/bridge` (REST/SSE/WS to Spring).
 */
export default function App() {
  const method = useCurrentMethod();
  const status = useStudioStore((s) => s.status);
  const flowOpen = useStudioStore((s) => s.flowOpen);
  const setFlowOpen = useStudioStore((s) => s.setFlowOpen);
  const selectMethod = useStudioStore((s) => s.selectMethod);
  const pingHealth = useStudioStore((s) => s.pingHealth);
  const setNow = useStudioStore((s) => s.setNow);
  const dispose = useStudioStore((s) => s.dispose);

  useEffect(() => {
    void pingHealth();
    const timer = window.setInterval(() => void pingHealth(), 5000);
    return () => window.clearInterval(timer);
  }, [pingHealth]);

  useEffect(() => {
    if (status !== "running") return;
    const timer = window.setInterval(() => setNow(Date.now()), 80);
    return () => window.clearInterval(timer);
  }, [status, setNow]);

  useEffect(() => () => dispose(), [dispose]);

  return (
    <div className={`app is-${method.pattern}`}>
      <TopBar />
      <MethodNav />
      <main className="workspace">
        <RequestPanel />
        <div className="split" aria-hidden="true" />
        <ResponsePanel />
      </main>
      <footer className="foot">
        <span>{method.summary}</span>
        <button type="button" className="ghost" onClick={() => setFlowOpen(true)}>
          패턴 도식
        </button>
        <span>Client ↔ Server 메시지를 세어 보세요</span>
      </footer>
      {flowOpen && (
        <FlowBoard
          method={method}
          onSelect={selectMethod}
          onClose={() => setFlowOpen(false)}
        />
      )}
    </div>
  );
}
