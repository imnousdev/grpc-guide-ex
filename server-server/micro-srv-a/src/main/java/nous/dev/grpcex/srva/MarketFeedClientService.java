package nous.dev.grpcex.srva;

import nous.dev.grpcex.interop.proto.MarketFeedServiceGrpc;
import nous.dev.grpcex.interop.proto.PriceStreamRequest;
import nous.dev.grpcex.interop.proto.PriceTick;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * micro-srv-A → micro-srv-B {@code StreamPrices} 클라이언트.
 *
 * <p>{@code @GrpcClient("market-feed")}는 {@code application.yml}의
 * {@code grpc.client.market-feed}와 키가 같아야 합니다.
 * BlockingStub의 Server Streaming은 {@link Iterator}로 tick을 받습니다.
 */
@Service
public class MarketFeedClientService {

    private static final Logger log = LoggerFactory.getLogger(MarketFeedClientService.class);

    @GrpcClient("market-feed")
    private MarketFeedServiceGrpc.MarketFeedServiceBlockingStub marketStub;

    public List<PriceTickView> streamPrices(String symbol, int count) {
        log.info("[A → B] StreamPrices subscribe symbol={} count={}", symbol, count);

        Iterator<PriceTick> ticks = marketStub.streamPrices(
                PriceStreamRequest.newBuilder()
                        .setSymbol(symbol)
                        .setCount(count)
                        .build()
        );

        List<PriceTickView> received = new ArrayList<>();
        while (ticks.hasNext()) {
            PriceTick tick = ticks.next();
            log.info("[A ← B] tick #{} {} = {} (from {})",
                    tick.getSeq(), tick.getSymbol(), tick.getPrice(), tick.getServedBy());
            received.add(PriceTickView.from(tick));
        }

        log.info("[A] StreamPrices received total={}", received.size());
        return received;
    }

    /** API/로그용 DTO (Protobuf 객체 직접 노출 방지) */
    public record PriceTickView(int seq, String symbol, double price, long timestamp, String servedBy) {
        static PriceTickView from(PriceTick t) {
            return new PriceTickView(
                    t.getSeq(),
                    t.getSymbol(),
                    t.getPrice(),
                    t.getTimestamp(),
                    t.getServedBy()
            );
        }
    }
}
