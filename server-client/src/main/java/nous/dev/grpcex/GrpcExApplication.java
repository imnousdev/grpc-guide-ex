package nous.dev.grpcex;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * server-client 진입점.
 * 한 프로세스에서 gRPC 서버(9090)와 HTTP/WebSocket UI 중계(8080)를 함께 기동합니다.
 *
 * <pre>
 * ./gradlew :server-client:bootRun
 * </pre>
 */
@SpringBootApplication
public class GrpcExApplication {

    public static void main(String[] args) {
        SpringApplication.run(GrpcExApplication.class, args);
    }
}
