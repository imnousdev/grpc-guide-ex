package nous.dev.grpcex.srva;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * micro-srv-A 진입점.
 *
 * <p>B의 MarketFeed를 gRPC 클라이언트로 구독합니다 (Server ↔ Server).
 * 기동만으로는 구독하지 않고, {@link MarketFeedController}의 start API로 시작합니다.
 *
 * <pre>
 * ./gradlew :server-server:micro-srv-a:bootRun
 * POST http://localhost:8081/api/market-feed/start?symbol=AAPL&amp;count=5
 * </pre>
 */
@SpringBootApplication
public class MicroSrvAApplication {

    public static void main(String[] args) {
        SpringApplication.run(MicroSrvAApplication.class, args);
    }
}
