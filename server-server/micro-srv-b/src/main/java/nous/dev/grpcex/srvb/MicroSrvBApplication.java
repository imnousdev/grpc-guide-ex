package nous.dev.grpcex.srvb;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * micro-srv-B 진입점. MarketFeed gRPC 서버(포트 9092).
 *
 * <pre>
 * ./gradlew :server-server:micro-srv-b:bootRun
 * </pre>
 */
@SpringBootApplication
public class MicroSrvBApplication {

    public static void main(String[] args) {
        SpringApplication.run(MicroSrvBApplication.class, args);
    }
}
