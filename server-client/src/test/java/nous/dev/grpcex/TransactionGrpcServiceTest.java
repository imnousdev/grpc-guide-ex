package nous.dev.grpcex;

import nous.dev.grpcex.proto.BalanceRequest;
import nous.dev.grpcex.proto.BalanceResponse;
import nous.dev.grpcex.proto.ImageChunk;
import nous.dev.grpcex.proto.ImageMeta;
import nous.dev.grpcex.proto.MarketRequest;
import nous.dev.grpcex.proto.PriceUpdate;
import nous.dev.grpcex.proto.Transaction;
import nous.dev.grpcex.proto.TransactionServiceGrpc;
import nous.dev.grpcex.proto.TransactionSummary;
import nous.dev.grpcex.proto.UploadResult;
import nous.dev.grpcex.server.TransactionGrpcService;
import com.google.protobuf.ByteString;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class TransactionGrpcServiceTest {

    private Server server;
    private ManagedChannel channel;
    private TransactionServiceGrpc.TransactionServiceBlockingStub blockingStub;
    private TransactionServiceGrpc.TransactionServiceStub asyncStub;

    @BeforeEach
    void setUp() throws Exception {
        String serverName = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(serverName)
                .directExecutor()
                .addService(new TransactionGrpcService())
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(serverName).directExecutor().build();
        blockingStub = TransactionServiceGrpc.newBlockingStub(channel);
        asyncStub = TransactionServiceGrpc.newStub(channel);
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void getBalance_returnsBalanceForKnownAccount() {
        BalanceResponse response = blockingStub.getBalance(
                BalanceRequest.newBuilder().setAccountId("ACC-001").build()
        );

        assertThat(response.getBalance()).isEqualTo(1_500_000L);
        assertThat(response.getCurrency()).isEqualTo("KRW");
    }

    @Test
    void streamMarketPrices_returnsRequestedCount() throws Exception {
        List<PriceUpdate> updates = new ArrayList<>();
        CountDownLatch latch = new CountDownLatch(1);

        asyncStub.streamMarketPrices(
                MarketRequest.newBuilder().setSymbol("AAPL").setCount(2).build(),
                new StreamObserver<>() {
                    @Override
                    public void onNext(PriceUpdate value) {
                        updates.add(value);
                    }

                    @Override
                    public void onError(Throwable t) {
                        latch.countDown();
                    }

                    @Override
                    public void onCompleted() {
                        latch.countDown();
                    }
                }
        );

        assertThat(latch.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(updates).hasSize(2);
        assertThat(updates.get(0).getSymbol()).isEqualTo("AAPL");
    }

    @Test
    void submitTransactions_aggregatesClientStream() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        TransactionSummary[] result = new TransactionSummary[1];

        StreamObserver<Transaction> requestObserver = asyncStub.submitTransactions(new StreamObserver<>() {
            @Override
            public void onNext(TransactionSummary summary) {
                result[0] = summary;
            }

            @Override
            public void onError(Throwable t) {
                latch.countDown();
            }

            @Override
            public void onCompleted() {
                latch.countDown();
            }
        });

        requestObserver.onNext(Transaction.newBuilder()
                .setAccountId("ACC-001").setSymbol("AAPL").setQuantity(2).setPrice(100.0).build());
        requestObserver.onNext(Transaction.newBuilder()
                .setAccountId("ACC-001").setSymbol("GOOG").setQuantity(1).setPrice(200.0).build());
        requestObserver.onCompleted();

        assertThat(latch.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(result[0].getTotalCount()).isEqualTo(2);
        assertThat(result[0].getTotalAmount()).isEqualTo(400.0);
    }

    @Test
    void uploadImage_receivesChunkedBytes() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        UploadResult[] result = new UploadResult[1];

        StreamObserver<ImageChunk> requestObserver = asyncStub.uploadImage(new StreamObserver<>() {
            @Override
            public void onNext(UploadResult value) {
                result[0] = value;
            }

            @Override
            public void onError(Throwable t) {
                latch.countDown();
            }

            @Override
            public void onCompleted() {
                latch.countDown();
            }
        });

        requestObserver.onNext(ImageChunk.newBuilder()
                .setMeta(ImageMeta.newBuilder()
                        .setFilename("shot.jpg")
                        .setContentType("image/jpeg")
                        .build())
                .build());
        requestObserver.onNext(ImageChunk.newBuilder()
                .setData(ByteString.copyFromUtf8("hello"))
                .build());
        requestObserver.onNext(ImageChunk.newBuilder()
                .setData(ByteString.copyFromUtf8("-world"))
                .build());
        requestObserver.onCompleted();

        assertThat(latch.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(result[0].getFilename()).isEqualTo("shot.jpg");
        assertThat(result[0].getContentType()).isEqualTo("image/jpeg");
        assertThat(result[0].getReceivedBytes()).isEqualTo(11);
        assertThat(result[0].getChunkCount()).isEqualTo(2);
    }
}
