package nous.dev.grpcex.web;

import nous.dev.grpcex.web.dto.WebApiDtos.WsFrame;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;

/** WebSocket 세션에 JSON 프레임을 보냅니다. 동일 세션 동시 write 방지를 위해 synchronized. */
final class WebSocketSupport {

    private WebSocketSupport() {
    }

    static void emit(WebSocketSession session, ObjectMapper mapper, WsFrame frame) {
        if (session == null || !session.isOpen()) {
            return;
        }
        synchronized (session) {
            if (!session.isOpen()) {
                return;
            }
            try {
                session.sendMessage(new TextMessage(mapper.writeValueAsString(frame)));
            } catch (IOException ignored) {
                // 클라이언트가 이미 끊긴 경우
            }
        }
    }
}
