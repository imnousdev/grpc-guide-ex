package nous.dev.grpcex.web;

import nous.dev.grpcex.proto.TransactionServiceGrpc;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.springframework.stereotype.Service;

/**
 * HTTP/WebSocket 계층이 쓰는 TransactionService gRPC Stub 모음.
 *
 * <p>{@code @GrpcClient("transaction-service")} 이름은
 * {@code application.yml}의 {@code grpc.client.transaction-service}와 같아야 합니다.
 */
@Service
public class TransactionGrpcClients {

    @GrpcClient("transaction-service")
    private TransactionServiceGrpc.TransactionServiceBlockingStub blockingStub;

    @GrpcClient("transaction-service")
    private TransactionServiceGrpc.TransactionServiceStub asyncStub;

    public TransactionServiceGrpc.TransactionServiceBlockingStub blocking() {
        return blockingStub;
    }

    public TransactionServiceGrpc.TransactionServiceStub async() {
        return asyncStub;
    }
}
