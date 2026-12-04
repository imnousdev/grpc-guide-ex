import type { ReactNode } from "react";

function highlight(json: string): ReactNode[] {
  const pattern =
    /("(?:\\u[a-zA-Z0-9]{4}|\\[^u]|[^\\"])*"(\s*:)?|\btrue\b|\bfalse\b|\bnull\b|-?\d+(?:\.\d*)?(?:[eE][+-]?\d+)?)/g;
  const nodes: ReactNode[] = [];
  let lastIndex = 0;
  let key = 0;
  let match: RegExpExecArray | null = pattern.exec(json);

  while (match) {
    if (match.index > lastIndex) {
      nodes.push(json.slice(lastIndex, match.index));
    }
    const token = match[0];
    let cls = "tok-number";
    if (match[2]) cls = "tok-key";
    else if (token.startsWith('"')) cls = "tok-string";
    else if (token === "true" || token === "false") cls = "tok-bool";
    else if (token === "null") cls = "tok-null";
    nodes.push(
      <span key={key} className={cls}>
        {token}
      </span>
    );
    key += 1;
    lastIndex = match.index + token.length;
    match = pattern.exec(json);
  }

  if (lastIndex < json.length) {
    nodes.push(json.slice(lastIndex));
  }
  return nodes;
}

export function JsonView({ value }: { value: unknown }) {
  let text: string;
  try {
    text = JSON.stringify(value, null, 2);
  } catch {
    text = String(value);
  }

  return <pre className="json-view">{highlight(text)}</pre>;
}
