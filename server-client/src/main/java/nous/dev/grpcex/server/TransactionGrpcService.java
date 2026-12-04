package nous.dev.grpcex.server;

import nous.dev.grpcex.proto.BalanceRequest;
import nous.dev.grpcex.proto.BalanceResponse;
import nous.dev.grpcex.proto.ChatMessage;
import nous.dev.grpcex.proto.ImageChunk;
import nous.dev.grpcex.proto.MarketRequest;
import nous.dev.grpcex.proto.PriceUpdate;
import nous.dev.grpcex.proto.Transaction;
import nous.dev.grpcex.proto.TransactionServiceGrpc;
import nous.dev.grpcex.proto.TransactionSummary;
import nous.dev.grpcex.proto.UploadResult;
import com.google.protobuf.ByteString;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * TransactionService gRPC 서버 구현.
 *
 * <ul>
 *   <li>{@code extends ...ImplBase} — .proto service 오버라이드</li>
 *   <li>{@code @GrpcService} — gRPC 서버(기본 9090)에 등록</li>
 *   <li>{@link StreamObserver} — Unary/Server Streaming은 응답 통로로 받고,
 *       Client/Bidi Streaming은 요청 Observer를 반환</li>
 * </ul>
 */
@GrpcService
public class TransactionGrpcService extends TransactionServiceGrpc.TransactionServiceImplBase {

    private static final Logger log = LoggerFactory.getLogger(TransactionGrpcService.class);
    /** 이미지 업로드 크기 상한 (5MB) */
    private static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;

    // -------------------------------------------------------------------------
    // Unary — 요청 1 / 응답 1
    // 패턴: onNext(응답) 한 번 → onCompleted()
    // -------------------------------------------------------------------------

    @Override
    public void getBalance(BalanceRequest request, StreamObserver<BalanceResponse> responseObserver) {
        // 인메모리 잔액 (예제용, DB 대체)
        Map<String, Long> balances = Map.of(
                "ACC-001", 1_500_000L,
                "ACC-002", 320_000L
        );

        String accountId = request.getAccountId();
        long balance = balances.getOrDefault(accountId, 0L);

        log.info("[Unary] GetBalance accountId={}", accountId);

        BalanceResponse response = BalanceResponse.newBuilder()
                .setAccountId(accountId)
                .setBalance(balance)
                .setCurrency("KRW")
                .build();

        // Unary 핵심: 응답 1회 + 완료
        responseObserver.onNext(response);
        responseObserver.onCompleted();
    }

    // -------------------------------------------------------------------------
    // Server Streaming — 요청 1 / 응답 N
    // 패턴: 루프에서 onNext 여러 번 → onCompleted()
    // -------------------------------------------------------------------------

    @Override
    public void streamMarketPrices(MarketRequest request, StreamObserver<PriceUpdate> responseObserver) {
        String symbol = request.getSymbol();
        int count = request.getCount() > 0 ? request.getCount() : 5;

        log.info("[Server Streaming] StreamMarketPrices symbol={}, count={}", symbol, count);

        double basePrice = 72_500.0;

        try {
            for (int i = 0; i < count; i++) {
                double price = basePrice + (i * 150) - 50;
                PriceUpdate update = PriceUpdate.newBuilder()
                        .setSymbol(symbol)
                        .setPrice(price)
                        .setTimestamp(System.currentTimeMillis())
                        .build();

                // 클라이언트가 Iterator/Observer 로 한 건씩 받게 됨
                responseObserver.onNext(update);
                // tick 간격 (실제 환경에서는 시세 이벤트에 맞춰 push)
                TimeUnit.MILLISECONDS.sleep(300);
            }
            responseObserver.onCompleted();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            responseObserver.onError(e);
        }
    }

    // -------------------------------------------------------------------------
    // Client Streaming — 요청 N / 응답 1
    // 패턴: "요청을 받을" StreamObserver 를 return.
    //       클라이언트 onNext 때마다 여기 onNext 호출 → 클라이언트 완료 시 요약 1건 응답
    // -------------------------------------------------------------------------

    @Override
    public StreamObserver<Transaction> submitTransactions(StreamObserver<TransactionSummary> responseObserver) {
        log.info("[Client Streaming] SubmitTransactions started");

        // 여러 번 들어오는 요청을 모아 둘 상태 (람다/익명클래스에서 쓰므로 배열·Atomic 사용)
        AtomicInteger count = new AtomicInteger();
        double[] totalAmount = {0.0};

        // 서버가 클라이언트에게 "요청 받는 콜백"을 돌려줌
        return new StreamObserver<>() {
            @Override
            public void onNext(Transaction transaction) {
                // 클라이언트가 거래 1건을 보낼 때마다 호출됨
                double amount = transaction.getQuantity() * transaction.getPrice();
                totalAmount[0] += amount;
                count.incrementAndGet();

                log.info("[Client Streaming] received tx: {} {} x {} @ {}",
                        transaction.getAccountId(),
                        transaction.getSymbol(),
                        transaction.getQuantity(),
                        transaction.getPrice());
            }

            @Override
            public void onError(Throwable throwable) {
                log.error("[Client Streaming] error", throwable);
                responseObserver.onError(throwable);
            }

            @Override
            public void onCompleted() {
                // 클라이언트가 "더 이상 안 보냄" → 이제 요약 응답 1개
                TransactionSummary summary = TransactionSummary.newBuilder()
                        .setTotalCount(count.get())
                        .setTotalAmount(totalAmount[0])
                        .setMessage("Processed " + count.get() + " transactions")
                        .build();

                responseObserver.onNext(summary);
                responseObserver.onCompleted();
                log.info("[Client Streaming] completed, count={}", count.get());
            }
        };
    }

    // -------------------------------------------------------------------------
    // Bidirectional Streaming — 요청 N ↔ 응답 N
    // 패턴: 요청 Observer 를 return 하면서, 동시에 responseObserver 로도 onNext 가능
    // -------------------------------------------------------------------------

    @Override
    public StreamObserver<ChatMessage> chatWithAdvisor(StreamObserver<ChatMessage> responseObserver) {
        log.info("[Bidirectional Streaming] ChatWithAdvisor started");

        return new StreamObserver<>() {
            @Override
            public void onNext(ChatMessage message) {
                // 클라이언트 메시지 1건 → 조언자 응답 1건
                log.info("[Bidirectional Streaming] client: {} - {}", message.getSender(), message.getText());

                ChatMessage reply = ChatMessage.newBuilder()
                        .setSender("advisor")
                        .setText("Received: \"" + message.getText() + "\" — how can I help further?")
                        .setTimestamp(System.currentTimeMillis())
                        .build();

                responseObserver.onNext(reply);
            }

            @Override
            public void onError(Throwable throwable) {
                log.error("[Bidirectional Streaming] error", throwable);
                responseObserver.onError(throwable);
            }

            @Override
            public void onCompleted() {
                // 클라이언트 전송 종료 → 서버도 응답 스트림 종료
                log.info("[Bidirectional Streaming] client completed");
                responseObserver.onCompleted();
            }
        };
    }

    // -------------------------------------------------------------------------
    // Client Streaming 응용 — 이미지를 여러 ImageChunk 로 받아 합침
    // 첫 메시지: meta / 이후: data 바이트
    // -------------------------------------------------------------------------

    @Override
    public StreamObserver<ImageChunk> uploadImage(StreamObserver<UploadResult> responseObserver) {
        log.info("[Client Streaming · Upload] UploadImage started");

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        AtomicInteger chunkCount = new AtomicInteger();
        String[] filename = {""};
        String[] contentType = {""};
        boolean[] metaReceived = {false};
        boolean[] failed = {false};

        return new StreamObserver<>() {
            @Override
            public void onNext(ImageChunk chunk) {
                if (failed[0]) {
                    return;
                }

                if (chunk.hasMeta()) {
                    if (metaReceived[0]) {
                        fail(Status.INVALID_ARGUMENT.withDescription("meta must be sent only once"));
                        return;
                    }
                    metaReceived[0] = true;
                    filename[0] = chunk.getMeta().getFilename();
                    contentType[0] = chunk.getMeta().getContentType();
                    log.info("[Upload] meta filename={}, contentType={}", filename[0], contentType[0]);
                    return;
                }

                if (!chunk.hasData()) {
                    fail(Status.INVALID_ARGUMENT.withDescription("chunk must contain meta or data"));
                    return;
                }

                if (!metaReceived[0]) {
                    fail(Status.INVALID_ARGUMENT.withDescription("send ImageMeta before data chunks"));
                    return;
                }

                ByteString data = chunk.getData();
                if (buffer.size() + data.size() > MAX_IMAGE_BYTES) {
                    fail(Status.RESOURCE_EXHAUSTED.withDescription("image exceeds 5MB limit"));
                    return;
                }

                try {
                    data.writeTo(buffer);
                } catch (IOException e) {
                    fail(Status.INTERNAL.withDescription("failed to buffer chunk").withCause(e));
                    return;
                }

                int n = chunkCount.incrementAndGet();
                log.info("[Upload] data chunk #{} +{} bytes (total={})", n, data.size(), buffer.size());
            }

            @Override
            public void onError(Throwable throwable) {
                log.error("[Upload] error", throwable);
                if (!failed[0]) {
                    responseObserver.onError(throwable);
                }
            }

            @Override
            public void onCompleted() {
                if (failed[0]) {
                    return;
                }
                if (!metaReceived[0] || chunkCount.get() == 0) {
                    responseObserver.onError(Status.INVALID_ARGUMENT
                            .withDescription("upload requires meta and at least one data chunk")
                            .asRuntimeException());
                    return;
                }

                UploadResult result = UploadResult.newBuilder()
                        .setFilename(filename[0])
                        .setContentType(contentType[0])
                        .setReceivedBytes(buffer.size())
                        .setChunkCount(chunkCount.get())
                        .setMessage("Received " + chunkCount.get() + " chunks (" + buffer.size() + " bytes)")
                        .build();

                responseObserver.onNext(result);
                responseObserver.onCompleted();
                log.info("[Upload] completed filename={}, bytes={}, chunks={}",
                        filename[0], buffer.size(), chunkCount.get());
            }

            private void fail(Status status) {
                failed[0] = true;
                responseObserver.onError(status.asRuntimeException());
            }
        };
    }
}
