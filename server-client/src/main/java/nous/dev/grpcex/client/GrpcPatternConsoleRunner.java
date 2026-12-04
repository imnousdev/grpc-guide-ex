package nous.dev.grpcex.client;

import nous.dev.grpcex.proto.BalanceRequest;
import nous.dev.grpcex.proto.BalanceResponse;
import nous.dev.grpcex.proto.ChatMessage;
import nous.dev.grpcex.proto.ImageChunk;
import nous.dev.grpcex.proto.ImageMeta;
import nous.dev.grpcex.proto.MarketRequest;
import nous.dev.grpcex.proto.PriceUpdate;
import nous.dev.grpcex.proto.Transaction;
import nous.dev.grpcex.proto.TransactionServiceGrpc;
import nous.dev.grpcex.proto.TransactionSummary;
import nous.dev.grpcex.proto.UploadResult;
import com.google.protobuf.ByteString;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * UI 없이 콘솔에서 gRPC 네 패턴(+이미지 업로드)을 순서대로 호출합니다.
 *
 * <p>기본 {@code bootRun}에서는 비활성입니다. Web UI 로그와 섞이지 않게
 * {@code cli-demo} 프로필일 때만 등록됩니다. UI 동작과는 무관합니다.
 *
 * <ul>
 *   <li>{@code BlockingStub} — 호출이 끝날 때까지 대기 (Unary)</li>
 *   <li>async {@code Stub} — {@link StreamObserver} 콜백으로 수신 (Streaming)</li>
 *   <li>{@link CountDownLatch} — async 완료까지 흐름을 붙잡음</li>
 * </ul>
 *
 * <pre>
 * ./gradlew :server-client:bootRun --args="--spring.profiles.active=cli-demo"
 * </pre>
 */
@Component
@Profile("cli-demo")
public class GrpcPatternConsoleRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(GrpcPatternConsoleRunner.class);

    /** {@code application.yml} 의 {@code grpc.client.transaction-service} 와 매칭 */
    @GrpcClient("transaction-service")
    private TransactionServiceGrpc.TransactionServiceBlockingStub blockingStub;

    @GrpcClient("transaction-service")
    private TransactionServiceGrpc.TransactionServiceStub asyncStub;

    @Override
    public void run(String... args) throws Exception {
        log.info("========== gRPC pattern console run ==========");

        demoUnary();
        demoServerStreaming();
        demoClientStreaming();
        demoBidirectionalStreaming();
        demoImageUpload();

        log.info("========== gRPC pattern console end ==========");
    }

    private void demoUnary() {
        BalanceResponse response = blockingStub.getBalance(
                BalanceRequest.newBuilder().setAccountId("ACC-001").build()
        );
        log.info("[Unary] balance={} {}", response.getBalance(), response.getCurrency());
    }

    private void demoServerStreaming() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);

        StreamObserver<PriceUpdate> responseObserver = new StreamObserver<>() {
            @Override
            public void onNext(PriceUpdate update) {
                log.info("[Server Streaming] {} = {}", update.getSymbol(), update.getPrice());
            }

            @Override
            public void onError(Throwable throwable) {
                log.error("[Server Streaming] error", throwable);
                latch.countDown();
            }

            @Override
            public void onCompleted() {
                log.info("[Server Streaming] completed");
                latch.countDown();
            }
        };

        asyncStub.streamMarketPrices(
                MarketRequest.newBuilder().setSymbol("AAPL").setCount(3).build(),
                responseObserver
        );

        latch.await(5, TimeUnit.SECONDS);
    }

    // Client Streaming: 요청 Observer 로 N건 전송 → 응답 요약 1건
    private void demoClientStreaming() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);

        StreamObserver<TransactionSummary> responseObserver = new StreamObserver<>() {
            @Override
            public void onNext(TransactionSummary summary) {
                log.info("[Client Streaming] count={}, totalAmount={}, msg={}",
                        summary.getTotalCount(), summary.getTotalAmount(), summary.getMessage());
            }

            @Override
            public void onError(Throwable throwable) {
                log.error("[Client Streaming] error", throwable);
                latch.countDown();
            }

            @Override
            public void onCompleted() {
                log.info("[Client Streaming] completed");
                latch.countDown();
            }
        };

        StreamObserver<Transaction> requestObserver = asyncStub.submitTransactions(responseObserver);

        requestObserver.onNext(Transaction.newBuilder()
                .setAccountId("ACC-001").setSymbol("AAPL").setQuantity(10).setPrice(150.0).build());
        requestObserver.onNext(Transaction.newBuilder()
                .setAccountId("ACC-001").setSymbol("GOOG").setQuantity(5).setPrice(2800.0).build());
        requestObserver.onCompleted();

        latch.await(5, TimeUnit.SECONDS);
    }

    // Bidirectional: 보내면서 동시에 받을 수 있음
    private void demoBidirectionalStreaming() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);

        StreamObserver<ChatMessage> responseObserver = new StreamObserver<>() {
            @Override
            public void onNext(ChatMessage message) {
                log.info("[Bidirectional] {}: {}", message.getSender(), message.getText());
            }

            @Override
            public void onError(Throwable throwable) {
                log.error("[Bidirectional] error", throwable);
                latch.countDown();
            }

            @Override
            public void onCompleted() {
                log.info("[Bidirectional] completed");
                latch.countDown();
            }
        };

        StreamObserver<ChatMessage> requestObserver = asyncStub.chatWithAdvisor(responseObserver);

        requestObserver.onNext(ChatMessage.newBuilder()
                .setSender("client").setText("Should I buy AAPL?").setTimestamp(System.currentTimeMillis()).build());
        requestObserver.onNext(ChatMessage.newBuilder()
                .setSender("client").setText("What about diversification?").setTimestamp(System.currentTimeMillis()).build());
        requestObserver.onCompleted();

        latch.await(5, TimeUnit.SECONDS);
    }

    // Client Streaming: 이미지 청크 업로드
    private void demoImageUpload() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);

        StreamObserver<UploadResult> responseObserver = new StreamObserver<>() {
            @Override
            public void onNext(UploadResult result) {
                log.info("[Upload] filename={}, bytes={}, chunks={}, msg={}",
                        result.getFilename(),
                        result.getReceivedBytes(),
                        result.getChunkCount(),
                        result.getMessage());
            }

            @Override
            public void onError(Throwable throwable) {
                log.error("[Upload] error", throwable);
                latch.countDown();
            }

            @Override
            public void onCompleted() {
                log.info("[Upload] completed");
                latch.countDown();
            }
        };

        StreamObserver<ImageChunk> requestObserver = asyncStub.uploadImage(responseObserver);

        requestObserver.onNext(ImageChunk.newBuilder()
                .setMeta(ImageMeta.newBuilder()
                        .setFilename("demo.png")
                        .setContentType("image/png")
                        .build())
                .build());

        byte[] sample = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        requestObserver.onNext(ImageChunk.newBuilder()
                .setData(ByteString.copyFrom(sample))
                .build());
        requestObserver.onNext(ImageChunk.newBuilder()
                .setData(ByteString.copyFromUtf8("fake-png-body"))
                .build());
        requestObserver.onCompleted();

        latch.await(5, TimeUnit.SECONDS);
    }
}
