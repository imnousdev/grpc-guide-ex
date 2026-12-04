package nous.dev.grpcex.web.dto;

/**
 * REST/WebSocket JSON DTO.
 * Protobuf 타입을 브라우저에 직접 노출하지 않고 record로 변환합니다.
 */
public final class WebApiDtos {

    private WebApiDtos() {
    }

    public record HealthResponse(
            String status,
            int httpPort,
            int grpcPort,
            String service,
            String note
    ) {
    }

    public record BalanceRequestDto(String accountId) {
    }

    public record BalanceResponseDto(String accountId, long balance, String currency) {
    }

    public record PriceUpdateDto(String symbol, double price, long timestamp) {
    }

    public record TransactionDto(String accountId, String symbol, Integer quantity, Double price) {
    }

    public record TransactionSummaryDto(int totalCount, double totalAmount, String message) {
    }

    public record ChatMessageDto(String sender, String text, Long timestamp) {
    }

    public record UploadResultDto(
            String filename,
            String contentType,
            long receivedBytes,
            int chunkCount,
            String message
    ) {
    }

    public record WsFrame(String event, Object payload, String message, long ts) {
        public static WsFrame of(String event, Object payload) {
            return new WsFrame(event, payload, null, System.currentTimeMillis());
        }

        public static WsFrame error(String message) {
            return new WsFrame("error", null, message, System.currentTimeMillis());
        }
    }

    public record WsInbound(String event, java.util.Map<String, Object> payload) {
    }

    public record ErrorResponse(String error) {
    }
}
