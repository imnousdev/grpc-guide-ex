package nous.dev.grpcex.client;

import nous.dev.grpcex.proto.Transaction;
import nous.dev.grpcex.proto.TransactionServiceGrpc;
import nous.dev.grpcex.proto.TransactionSummary;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Spring / {@code @GrpcClient} 없이 순수 gRPC Java API로 클라이언트를 구성한 샘플.
 *
 * <p>{@link GrpcPatternConsoleRunner}는 Stub 주입을 쓰지만, 내부적으로는 아래와 같습니다.
 * <ol>
 *   <li>{@link ManagedChannel} — 서버 연결(HTTP/2)</li>
 *   <li>{@code newStub(channel)} — 원격 메서드 대리 객체</li>
 *   <li>{@link StreamObserver} — 스트림 송수신 콜백</li>
 * </ol>
 *
 * <p>실행 전 {@code :server-client:bootRun}으로 서버(9090)가 떠 있어야 합니다.
 */
public class ManagedChannelClientSample {

    private static final Logger log = LoggerFactory.getLogger(ManagedChannelClientSample.class);

    public static void main(String[] args) throws InterruptedException {
        // usePlaintext(): 로컬 plaintext. 운영 환경에서는 TLS 사용.
        ManagedChannel channel = ManagedChannelBuilder
                .forAddress("localhost", 9090)
                .usePlaintext()
                .build();

        TransactionServiceGrpc.TransactionServiceStub stub =
                TransactionServiceGrpc.newStub(channel);

        CountDownLatch latch = new CountDownLatch(1);

        StreamObserver<TransactionSummary> responseObserver = new StreamObserver<>() {
            @Override
            public void onNext(TransactionSummary summary) {
                log.info("summary: count={}, amount={}", summary.getTotalCount(), summary.getTotalAmount());
            }

            @Override
            public void onError(Throwable throwable) {
                log.error("error", throwable);
                latch.countDown();
            }

            @Override
            public void onCompleted() {
                log.info("stream completed");
                latch.countDown();
            }
        };

        StreamObserver<Transaction> requestObserver = stub.submitTransactions(responseObserver);

        requestObserver.onNext(Transaction.newBuilder()
                .setAccountId("ACC-002").setSymbol("TSLA").setQuantity(3).setPrice(250.0).build());
        requestObserver.onCompleted();

        latch.await(5, TimeUnit.SECONDS);
        channel.shutdownNow();
    }
}
