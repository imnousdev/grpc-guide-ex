import type { MethodDef, MethodId } from "../types";

export const METHODS: MethodDef[] = [
  {
    id: "getBalance",
    rpc: "GetBalance",
    pattern: "unary",
    patternLabel: "Unary",
    arrow: "1 → 1",
    title: "잔액 조회",
    summary: "요청 1 · 응답 1",
    proto: "rpc GetBalance (BalanceRequest) returns (BalanceResponse);",
    hint: "`stream`이 없습니다. 클라이언트가 요청을 하나 보내면 서버가 응답을 하나 돌려줍니다.",
    streamNote: "요청 X · 응답 X",
    hops: [
      { from: "client", to: "server", label: "BalanceRequest" },
      { from: "server", to: "client", label: "BalanceResponse" },
    ],
  },
  {
    id: "streamMarketPrices",
    rpc: "StreamMarketPrices",
    pattern: "server",
    patternLabel: "Server Stream",
    arrow: "1 → N",
    title: "시세 스트림",
    summary: "요청 1 · 응답 N",
    proto: "rpc StreamMarketPrices (MarketRequest) returns (stream PriceUpdate);",
    hint: "응답에 `stream`이 있습니다. 요청은 하나이고, 서버가 onNext로 메시지를 여러 번 보냅니다.",
    streamNote: "요청 X · 응답 stream",
    hops: [
      { from: "client", to: "server", label: "MarketRequest" },
      { from: "server", to: "client", label: "PriceUpdate", repeat: true },
      { from: "server", to: "client", label: "onCompleted" },
    ],
  },
  {
    id: "submitTransactions",
    rpc: "SubmitTransactions",
    pattern: "client",
    patternLabel: "Client Stream",
    arrow: "N → 1",
    title: "거래 일괄 전송",
    summary: "요청 N · 응답 1",
    proto: "rpc SubmitTransactions (stream Transaction) returns (TransactionSummary);",
    hint: "요청에 `stream`이 있습니다. 클라이언트가 메시지를 여러 번 보낸 뒤 스트림을 닫으면, 서버가 응답을 하나 돌려줍니다.",
    streamNote: "요청 stream · 응답 X",
    hops: [
      { from: "client", to: "server", label: "Transaction", repeat: true },
      { from: "client", to: "server", label: "onCompleted" },
      { from: "server", to: "client", label: "TransactionSummary" },
    ],
  },
  {
    id: "chatWithAdvisor",
    rpc: "ChatWithAdvisor",
    pattern: "bidi",
    patternLabel: "Bidirectional",
    arrow: "N ↔ N",
    title: "어드바이저 채팅",
    summary: "요청 N · 응답 N",
    proto: "rpc ChatWithAdvisor (stream ChatMessage) returns (stream ChatMessage);",
    hint: "요청과 응답 모두 `stream`입니다. 어느 쪽이든 먼저, 여러 번 메시지를 보낼 수 있습니다.",
    streamNote: "요청 stream · 응답 stream",
    hops: [
      { from: "client", to: "server", label: "ChatMessage", repeat: true },
      { from: "server", to: "client", label: "ChatMessage", repeat: true },
      { from: "client", to: "server", label: "onCompleted" },
    ],
  },
  {
    id: "uploadImage",
    rpc: "UploadImage",
    pattern: "client",
    patternLabel: "응용",
    arrow: "N → 1",
    title: "이미지 업로드",
    summary: "청크 N · 응답 1",
    proto: "rpc UploadImage (stream ImageChunk) returns (UploadResult);",
    hint: "Client Streaming 응용입니다. 파일을 작은 `ImageChunk`로 나눠 보내고, 끝나면 `UploadResult` 하나를 받습니다.",
    streamNote: "이미지 청크 · 응용",
    hops: [
      { from: "client", to: "server", label: "ImageMeta" },
      { from: "client", to: "server", label: "bytes data", repeat: true },
      { from: "client", to: "server", label: "onCompleted" },
      { from: "server", to: "client", label: "UploadResult" },
    ],
  },
];

export function methodById(id: MethodId): MethodDef {
  return METHODS.find((item) => item.id === id) ?? METHODS[0];
}
