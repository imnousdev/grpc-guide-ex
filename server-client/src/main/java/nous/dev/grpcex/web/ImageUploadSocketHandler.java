package nous.dev.grpcex.web;

import nous.dev.grpcex.proto.ImageChunk;
import nous.dev.grpcex.proto.ImageMeta;
import nous.dev.grpcex.proto.UploadResult;
import nous.dev.grpcex.web.dto.WebApiDtos.UploadResultDto;
import nous.dev.grpcex.web.dto.WebApiDtos.WsFrame;
import nous.dev.grpcex.web.dto.WebApiDtos.WsInbound;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.protobuf.ByteString;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebSocket ↔ gRPC 이미지 업로드(Client Streaming) 중계.
 * JSON(meta / base64 data) → ImageChunk → UploadImage RPC.
 */
@Component
public class ImageUploadSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(ImageUploadSocketHandler.class);

    private final TransactionGrpcClients grpc;
    private final ObjectMapper mapper;
    private final Map<String, StreamObserver<ImageChunk>> outbound = new ConcurrentHashMap<>();

    public ImageUploadSocketHandler(TransactionGrpcClients grpc, ObjectMapper mapper) {
        this.grpc = grpc;
        this.mapper = mapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        StreamObserver<ImageChunk> requestObserver = grpc.async().uploadImage(new StreamObserver<>() {
            @Override
            public void onNext(UploadResult result) {
                WebSocketSupport.emit(session, mapper, WsFrame.of("message", new UploadResultDto(
                        result.getFilename(),
                        result.getContentType(),
                        result.getReceivedBytes(),
                        result.getChunkCount(),
                        result.getMessage()
                )));
            }

            @Override
            public void onError(Throwable throwable) {
                log.error("[WS image-upload] gRPC error", throwable);
                outbound.remove(session.getId());
                WebSocketSupport.emit(session, mapper, WsFrame.error(
                        throwable.getMessage() == null ? "upload error" : throwable.getMessage()
                ));
            }

            @Override
            public void onCompleted() {
                outbound.remove(session.getId());
                WebSocketSupport.emit(session, mapper, WsFrame.of("completed", null));
            }
        });

        outbound.put(session.getId(), requestObserver);
        WebSocketSupport.emit(session, mapper, WsFrame.of("ready", Map.of("rpc", "UploadImage")));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        WsInbound inbound = mapper.readValue(message.getPayload(), WsInbound.class);
        StreamObserver<ImageChunk> requestObserver = outbound.get(session.getId());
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
        String type = stringVal(p.get("type"), "");

        if ("meta".equals(type)) {
            String filename = stringVal(p.get("filename"), "image.bin");
            String contentType = stringVal(p.get("contentType"), "application/octet-stream");
            ImageChunk chunk = ImageChunk.newBuilder()
                    .setMeta(ImageMeta.newBuilder()
                            .setFilename(filename)
                            .setContentType(contentType)
                            .build())
                    .build();
            requestObserver.onNext(chunk);
            WebSocketSupport.emit(session, mapper, WsFrame.of("ack", Map.of(
                    "type", "meta",
                    "filename", filename,
                    "contentType", contentType
            )));
            return;
        }

        if ("data".equals(type)) {
            String dataBase64 = stringVal(p.get("dataBase64"), "");
            if (dataBase64.isBlank()) {
                WebSocketSupport.emit(session, mapper, WsFrame.error("dataBase64 is required"));
                return;
            }
            byte[] bytes = Base64.getDecoder().decode(dataBase64);
            ImageChunk chunk = ImageChunk.newBuilder()
                    .setData(ByteString.copyFrom(bytes))
                    .build();
            requestObserver.onNext(chunk);
            WebSocketSupport.emit(session, mapper, WsFrame.of("ack", Map.of(
                    "type", "data",
                    "bytes", bytes.length,
                    "index", intVal(p.get("index"), -1)
            )));
            return;
        }

        WebSocketSupport.emit(session, mapper, WsFrame.error("payload.type must be meta|data"));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        completeQuietly(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("[WS image-upload] transport error: {}", exception.getMessage());
        completeQuietly(session.getId());
    }

    private void completeQuietly(String sessionId) {
        StreamObserver<ImageChunk> observer = outbound.remove(sessionId);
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
}
