package nous.dev.grpcex.web;

import nous.dev.grpcex.proto.Transaction;
import nous.dev.grpcex.proto.TransactionSummary;
import nous.dev.grpcex.web.dto.WebApiDtos.TransactionSummaryDto;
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
 * WebSocket ↔ gRPC Client Streaming 중계.
 * 브라우저가 여러 건 전송 → requestObserver.onNext, complete 시 TransactionSummary를 WS로 반환.
 */
@Component
public class ClientStreamSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(ClientStreamSocketHandler.class);

    private final TransactionGrpcClients grpc;
    private final ObjectMapper mapper;
    private final Map<String, StreamObserver<Transaction>> outbound = new ConcurrentHashMap<>();

    public ClientStreamSocketHandler(TransactionGrpcClients grpc, ObjectMapper mapper) {
        this.grpc = grpc;
        this.mapper = mapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        StreamObserver<Transaction> requestObserver = grpc.async().submitTransactions(new StreamObserver<>() {
            @Override
            public void onNext(TransactionSummary summary) {
                WebSocketSupport.emit(session, mapper, WsFrame.of("message", new TransactionSummaryDto(
                        summary.getTotalCount(),
                        summary.getTotalAmount(),
                        summary.getMessage()
                )));
            }

            @Override
            public void onError(Throwable throwable) {
                log.error("[WS client-stream] gRPC error", throwable);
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
        WebSocketSupport.emit(session, mapper, WsFrame.of("ready", Map.of("rpc", "SubmitTransactions")));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        WsInbound inbound = mapper.readValue(message.getPayload(), WsInbound.class);
        StreamObserver<Transaction> requestObserver = outbound.get(session.getId());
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
        Transaction tx = Transaction.newBuilder()
                .setAccountId(stringVal(p.get("accountId"), "ACC-001"))
                .setSymbol(stringVal(p.get("symbol"), "AAPL"))
                .setQuantity(intVal(p.get("quantity"), 1))
                .setPrice(doubleVal(p.get("price"), 0))
                .build();

        requestObserver.onNext(tx);
        WebSocketSupport.emit(session, mapper, WsFrame.of("ack", Map.of(
                "accountId", tx.getAccountId(),
                "symbol", tx.getSymbol(),
                "quantity", tx.getQuantity(),
                "price", tx.getPrice()
        )));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        completeQuietly(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("[WS client-stream] transport error: {}", exception.getMessage());
        completeQuietly(session.getId());
    }

    private void completeQuietly(String sessionId) {
        StreamObserver<Transaction> observer = outbound.remove(sessionId);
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

    private static String stringVal(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    private static int intVal(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static double doubleVal(Object value, double fallback) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String text) {
            try {
                return Double.parseDouble(text);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
