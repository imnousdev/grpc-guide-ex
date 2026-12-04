package nous.dev.grpcex.srvb;

import nous.dev.grpcex.interop.proto.MarketFeedServiceGrpc;
import nous.dev.grpcex.interop.proto.PriceStreamRequest;
import nous.dev.grpcex.interop.proto.PriceTick;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.TimeUnit;

/**
 * micro-srv-B · MarketFeed gRPC 서버.
 *
 * <ul>
 *   <li>{@code extends ...ImplBase} — .proto service 구현</li>
 *   <li>{@code @GrpcService} — gRPC 서버에 등록</li>
 *   <li>{@code onNext} / {@code onCompleted} / {@code onError} — 응답 스트림 제어</li>
 *   <li>tick 사이 sleep — 스트림이 시간차로 흐러가는 것을 로그로 확인</li>
 * </ul>
 */
@GrpcService
public class MarketFeedGrpcService extends MarketFeedServiceGrpc.MarketFeedServiceImplBase {

    private static final Logger log = LoggerFactory.getLogger(MarketFeedGrpcService.class);
    private static final String SERVED_BY = "micro-srv-B";
    private static final long TICK_DELAY_MS = 400;

    @Override
    public void streamPrices(PriceStreamRequest request, StreamObserver<PriceTick> responseObserver) {
        String symbol = request.getSymbol().isBlank() ? "AAPL" : request.getSymbol();
        int count = request.getCount() > 0 ? request.getCount() : 5;
        double base = 72_500.0;

        log.info("[B ← A] StreamPrices start symbol={} count={} (delay={}ms)",
                symbol, count, TICK_DELAY_MS);

        try {
            for (int i = 1; i <= count; i++) {
                double price = base + (i * 120) - 40;
                PriceTick tick = PriceTick.newBuilder()
                        .setSeq(i)
                        .setSymbol(symbol)
                        .setPrice(price)
                        .setTimestamp(System.currentTimeMillis())
                        .setServedBy(SERVED_BY)
                        .build();

                log.info("[B → A] tick #{} {} = {}", i, symbol, price);
                responseObserver.onNext(tick);
                TimeUnit.MILLISECONDS.sleep(TICK_DELAY_MS);
            }
            responseObserver.onCompleted();
            log.info("[B → A] StreamPrices done symbol={} total={}", symbol, count);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            responseObserver.onError(e);
        }
    }
}
