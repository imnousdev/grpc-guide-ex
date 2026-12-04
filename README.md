# grpc-guide-ex

gRPC 통신 패턴을 두 가지 구조로 실습하는 예제 프로젝트입니다.

- **Client ↔ Server**: Unary · Server Streaming · Client Streaming · Bidirectional Streaming을 하나의 `TransactionService`로 구현합니다. 브라우저 UI는 Spring이 HTTP · SSE · WebSocket으로 중계합니다.
- **Server ↔ Server**: `micro-srv-A`가 `micro-srv-B`의 Server Streaming을 구독합니다.

## 요구 사항

- JDK 17
- Node.js 18 이상 (UI 실행 시에만 필요)
- Windows에서는 `./gradlew` 대신 `gradlew.bat`을 사용하세요.

## 브랜치 구성

회차별 시점은 태그가 아니라 브랜치로 나눴습니다. 각 브랜치는 다른 회차와 연결되지 않은 독립 커밋 1개입니다.

| 브랜치 | 내용 | 블로그 |
|--------|------|--------|
| `chapter-1` | Gradle 멀티모듈 뼈대 | 프로젝트 뼈대 |
| `chapter-2` | `transaction_service.proto` 계약 | 01편 |
| `chapter-3` | Unary · Server Streaming 서버 | 02편 |
| `chapter-4` | Client Streaming · Bidi · 이미지 업로드 | 03편 |
| `chapter-5` | `@GrpcClient` · ManagedChannel 클라이언트 | 04편 |
| `chapter-6` | HTTP · SSE · WebSocket 브리지 + React UI | 05편 |
| `chapter-7` | `micro-srv-A` ↔ `micro-srv-B` 서버 스트리밍 | 06편 |
| `master` | 최종본 (`chapter-7`과 동일) | 전체 |

```bash
git switch chapter-3   # 3회차 시점 코드
git switch master      # 최종본
```

> 이 README는 최종본(`master`) 기준입니다. 회차 브랜치에는 그 시점에 아직 없는 모듈이 빠져 있습니다.

## 프로젝트 구조

```
grpc-guide-ex/
├── server-client/              # Client ↔ Server
│   ├── src/main/proto/         # transaction_service.proto (RPC 계약)
│   ├── src/main/java/nous/dev/grpcex/
│   │   ├── server/             # gRPC 서버 구현
│   │   ├── client/             # gRPC 클라이언트 예제 (콘솔 · ManagedChannel)
│   │   └── web/                # HTTP · SSE · WebSocket 브리지
│   └── ui/                     # React 실습 화면
└── server-server/              # Server ↔ Server
    ├── micro-srv-a/            # 구독자 · B 호출
    └── micro-srv-b/            # MarketFeed 제공자
```

## 포트

| 서비스 | 역할 | HTTP | gRPC |
|--------|------|------|------|
| `server-client` | Client ↔ Server 서버 | 8080 | 9090 |
| `micro-srv-A` | 구독자 · 시작 API | 8081 | 9091 |
| `micro-srv-B` | MarketFeed 제공자 | — | 9092 |
| `ui` (Vite) | 브라우저 화면 | 5173 | — |

## Client ↔ Server

RPC 패턴은 `.proto`에서 `stream` 키워드가 놓인 위치로 구분합니다.

```protobuf
service TransactionService {
  rpc GetBalance (BalanceRequest) returns (BalanceResponse);                // Unary
  rpc StreamMarketPrices (MarketRequest) returns (stream PriceUpdate);      // Server Streaming
  rpc SubmitTransactions (stream Transaction) returns (TransactionSummary); // Client Streaming
  rpc ChatWithAdvisor (stream ChatMessage) returns (stream ChatMessage);    // Bidirectional
  rpc UploadImage (stream ImageChunk) returns (UploadResult);               // Client Streaming (업로드)
}
```

### 실행

```bash
./gradlew :server-client:bootRun
```

다른 터미널에서 UI를 실행합니다.

```bash
cd server-client/ui
npm install
npm run dev
```

브라우저에서 `http://localhost:5173`을 엽니다.

콘솔에서 패턴만 확인하려면 UI 없이 `cli-demo` 프로파일로 실행합니다.

```bash
./gradlew :server-client:bootRun --args="--spring.profiles.active=cli-demo"
```

테스트:

```bash
./gradlew :server-client:test
```

### 브라우저 → gRPC 흐름

브라우저는 gRPC를 직접 호출하지 않습니다. Vite 개발 서버가 `/api`, `/ws` 요청을 Spring(`:8080`)으로 넘기고, Spring이 gRPC(`:9090`)를 호출합니다.

| 패턴 | 브라우저 | Spring |
|------|----------|--------|
| Unary | `POST /api/rpc/get-balance` | BlockingStub |
| Server Streaming | `EventSource` (SSE) | async Stub `onNext` |
| Client / Bidi / Upload | `WebSocket` `/ws/grpc/...` | StreamObserver |

`ManagedChannelClientSample`은 자체 `main`을 가지며 Gradle로 실행되지 않습니다. 서버를 먼저 띄운 뒤 IDE에서 이 클래스의 `main`을 실행하세요. `localhost:9090`에 접속합니다.

## Server ↔ Server

`micro-srv-A`가 `micro-srv-B`의 `StreamPrices`를 구독하고, B는 400ms 간격으로 tick을 보냅니다.

```mermaid
sequenceDiagram
  participant U as Client (curl)
  participant A as micro-srv-A
  participant B as micro-srv-B
  U->>A: POST /api/market-feed/start
  A->>B: StreamPrices(symbol, count)
  loop count번
    B-->>A: PriceTick
  end
  A-->>U: JSON 응답
```

실행 순서는 B를 먼저 띄우고 A를 띄우는 것입니다.

```bash
./gradlew :server-server:micro-srv-b:bootRun
./gradlew :server-server:micro-srv-a:bootRun
curl -X POST "http://localhost:8081/api/market-feed/start?symbol=AAPL&count=5"
```

| 파라미터 | 기본값 | 설명 |
|----------|--------|------|
| `symbol` | `AAPL` | 종목 코드 |
| `count` | `5` | B가 보낼 tick 수 (1–100) |

A와 B 콘솔에 `[A → B]`, `[B → A]`, `[A] StreamPrices received` 로그가 찍히고, HTTP 응답으로 tick 목록이 돌아옵니다.

`market_feed.proto`는 `micro-srv-a`와 `micro-srv-b`에 하나씩 있습니다. 두 파일은 주석만 다르고 계약은 같으므로, 계약을 바꿀 때는 두 파일을 함께 수정하세요.
