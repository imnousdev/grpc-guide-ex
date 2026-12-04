package nous.dev.grpcex.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * 브라우저 WebSocket 경로 등록.
 * UI가 WS로 메시지를 보내면 핸들러가 gRPC Stub을 호출합니다.
 *
 * <ul>
 *   <li>{@code /ws/grpc/client-stream}</li>
 *   <li>{@code /ws/grpc/bidi}</li>
 *   <li>{@code /ws/grpc/image-upload}</li>
 * </ul>
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final ClientStreamSocketHandler clientStreamSocketHandler;
    private final BidiChatSocketHandler bidiChatSocketHandler;
    private final ImageUploadSocketHandler imageUploadSocketHandler;

    public WebSocketConfig(
            ClientStreamSocketHandler clientStreamSocketHandler,
            BidiChatSocketHandler bidiChatSocketHandler,
            ImageUploadSocketHandler imageUploadSocketHandler
    ) {
        this.clientStreamSocketHandler = clientStreamSocketHandler;
        this.bidiChatSocketHandler = bidiChatSocketHandler;
        this.imageUploadSocketHandler = imageUploadSocketHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(clientStreamSocketHandler, "/ws/grpc/client-stream")
                .setAllowedOriginPatterns("*");
        registry.addHandler(bidiChatSocketHandler, "/ws/grpc/bidi")
                .setAllowedOriginPatterns("*");
        registry.addHandler(imageUploadSocketHandler, "/ws/grpc/image-upload")
                .setAllowedOriginPatterns("*");
    }
}
