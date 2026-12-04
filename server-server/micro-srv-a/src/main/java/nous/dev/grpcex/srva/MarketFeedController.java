package nous.dev.grpcex.srva;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/**
 * A 서버에서 B의 {@code StreamPrices} 구독을 시작하는 HTTP API.
 *
 * <p>B와 A를 먼저 띄운 뒤 이 API로 시작합니다.
 *
 * <pre>
 * POST http://localhost:8081/api/market-feed/start?symbol=AAPL&amp;count=5
 * </pre>
 */
@RestController
@RequestMapping("/api/market-feed")
public class MarketFeedController {

    private static final int MIN_COUNT = 1;
    private static final int MAX_COUNT = 100;

    private final MarketFeedClientService marketFeed;

    public MarketFeedController(MarketFeedClientService marketFeed) {
        this.marketFeed = marketFeed;
    }

    /**
     * B에 Server Streaming 구독을 걸고, 받은 tick을 JSON으로 반환합니다.
     *
     * @param symbol 종목 코드 (기본 AAPL)
     * @param count  B가 push할 tick 개수 (1~100, 기본 5)
     */
    @PostMapping("/start")
    public Map<String, Object> start(
            @RequestParam(defaultValue = "AAPL") String symbol,
            @RequestParam(defaultValue = "5") int count
    ) {
        if (symbol == null || symbol.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "symbol is required");
        }
        if (count < MIN_COUNT || count > MAX_COUNT) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "count must be between " + MIN_COUNT + " and " + MAX_COUNT
            );
        }

        List<MarketFeedClientService.PriceTickView> ticks = marketFeed.streamPrices(symbol.trim(), count);
        return Map.of(
                "status", "ok",
                "pattern", "server-streaming",
                "symbol", symbol.trim(),
                "requestedCount", count,
                "receivedCount", ticks.size(),
                "ticks", ticks
        );
    }
}
