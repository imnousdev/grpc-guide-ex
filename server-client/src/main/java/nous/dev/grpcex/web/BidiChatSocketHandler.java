package nous.dev.grpcex.web;

import nous.dev.grpcex.proto.ChatMessage;
import nous.dev.grpcex.web.dto.WebApiDtos.ChatMessageDto;
import nous.dev.grpcex.web.dto.WebApiDtos.WsFrame;
import nous.dev.grpcex.web.dto.WebApiDtos.WsInbound;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebSocket ↔ gRPC Bidirectional Streaming 중계.
 * 브라우저 WS 메시지 → ChatMessage onNext, gRPC 응답 → WS push.
 * RPC 구현: TransactionGrpcService#chatWithAdvisor
 */
@Component
public class BidiChatSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(BidiChatSocketHandler.class);

    private final TransactionGrpcClients grpc;
    private final ObjectMapper mapper;
    private final Map<String, StreamObserver<ChatMessage>> outbound = new ConcurrentHashMap<>();

    public BidiChatSocketHandler(TransactionGrpcClients grpc, ObjectMapper mapper) {
        this.grpc = grpc;
        this.mapper = mapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        StreamObserver<ChatMessage> requestObserver = grpc.async().chatWithAdvisor(new StreamObserver<>() {
            @Override
            public void onNext(ChatMessage message) {
                WebSocketSupport.emit(session, mapper, WsFrame.of("message", new ChatMessageDto(
                        message.getSender(),
                        message.getText(),
                        message.getTimestamp()
                )));
            }

            @Override
            public void onError(Throwable throwable) {
                log.error("[WS bidi] gRPC error", throwable);
                outbound.remove(session.getId());
                WebSocketSupport.emit(session, mapper, WsFrame.error(throwable.getMessage()));
            }

            @Override
            public void onCompleted() {
                outbound.remove(session.getId());
                WebSocketSupport.emit(session, mapper, WsFrame.of("completed", null));
            }
        });

        outbound.put(session.getId(), requestObserver);
        WebSocketSupport.emit(session, mapper, WsFrame.of("ready", Map.of("rpc", "ChatWithAdvisor")));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        WsInbound inbound = mapper.readValue(message.getPayload(), WsInbound.class);
        StreamObserver<ChatMessage> requestObserver = outbound.get(session.getId());
        if (requestObserver == null) {
            WebSocketSupport.emit(session, mapper, WsFrame.error("stream is not open"));
            return;
        }

        if ("complete".equals(inbound.event())) {
            requestObserver.onCompleted();
            return;
        }

        if (!"send".equals(inbound.event()) || inbound.payload() == null) {
            WebSocketSupport.emit(session, mapper, WsFrame.error("expected event=send|complete"));
            return;
        }

        Map<String, Object> p = inbound.payload();
        String text = p.get("text") == null ? "" : String.valueOf(p.get("text"));
        String sender = p.get("sender") == null ? "client" : String.valueOf(p.get("sender"));

        ChatMessage chat = ChatMessage.newBuilder()
                .setSender(sender)
                .setText(text)
                .setTimestamp(System.currentTimeMillis())
                .build();

        requestObserver.onNext(chat);
        WebSocketSupport.emit(session, mapper, WsFrame.of("ack", new ChatMessageDto(
                chat.getSender(),
                chat.getText(),
                chat.getTimestamp()
        )));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        completeQuietly(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("[WS bidi] transport error: {}", exception.getMessage());
        completeQuietly(session.getId());
    }

    private void completeQuietly(String sessionId) {
        StreamObserver<ChatMessage> observer = outbound.remove(sessionId);
        if (observer == null) {
            return;
        }
        try {
            observer.onCompleted();
        } catch (Exception ignored) {
            try {
                observer.onError(ignored);
            } catch (Exception ignoredToo) {
                // already closed
            }
        }
    }
}
