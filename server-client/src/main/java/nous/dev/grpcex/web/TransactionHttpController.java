package nous.dev.grpcex.web;

import nous.dev.grpcex.proto.BalanceRequest;
import nous.dev.grpcex.proto.BalanceResponse;
import nous.dev.grpcex.proto.MarketRequest;
import nous.dev.grpcex.proto.PriceUpdate;
import nous.dev.grpcex.web.dto.WebApiDtos.BalanceRequestDto;
import nous.dev.grpcex.web.dto.WebApiDtos.BalanceResponseDto;
import nous.dev.grpcex.web.dto.WebApiDtos.ErrorResponse;
import nous.dev.grpcex.web.dto.WebApiDtos.HealthResponse;
import nous.dev.grpcex.web.dto.WebApiDtos.PriceUpdateDto;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;

/**
 * 브라우저 UI용 HTTP/SSE 어댓터.
 * 브라우저가 gRPC를 직접 쓰기 어려워 REST·SSE로 감쌸 {@link TransactionGrpcClients}를 호출합니다.
 * RPC 구현 본체는 {@code TransactionGrpcService}를 보세요.
 */
@RestController
@RequestMapping("/api")
public class TransactionHttpController {

    private static final Logger log = LoggerFactory.getLogger(TransactionHttpController.class);

    private final TransactionGrpcClients grpc;

    public TransactionHttpController(TransactionGrpcClients grpc) {
        this.grpc = grpc;
    }

    @GetMapping("/health")
    public HealthResponse health() {
        String status = "ok";
        try {
            grpc.blocking().getBalance(BalanceRequest.newBuilder().setAccountId("ACC-001").build());
        } catch (Exception e) {
            log.warn("gRPC health check failed: {}", e.getMessage());
            status = "degraded";
        }
        return new HealthResponse(
                status,
                8080,
                9090,
                "transaction.TransactionService",
                "TransactionService"
        );
    }

    @PostMapping("/rpc/get-balance")
    public BalanceResponseDto getBalance(@RequestBody BalanceRequestDto body) {
        String accountId = body.accountId() == null || body.accountId().isBlank()
                ? "ACC-001"
                : body.accountId().trim();

        BalanceResponse response = grpc.blocking().getBalance(
                BalanceRequest.newBuilder().setAccountId(accountId).build()
        );

        return new BalanceResponseDto(
                response.getAccountId(),
                response.getBalance(),
                response.getCurrency()
        );
    }

    @GetMapping(value = "/rpc/stream-market-prices", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamMarketPrices(
            @RequestParam(defaultValue = "AAPL") String symbol,
            @RequestParam(defaultValue = "5") int count
    ) {
        SseEmitter emitter = new SseEmitter(60_000L);
        int safeCount = Math.min(Math.max(count, 1), 20);

        grpc.async().streamMarketPrices(
                MarketRequest.newBuilder().setSymbol(symbol).setCount(safeCount).build(),
                new StreamObserver<>() {
                    @Override
                    public void onNext(PriceUpdate update) {
                        send(emitter, SseEmitter.event()
                                .name("price")
                                .data(new PriceUpdateDto(
                                        update.getSymbol(),
                                        update.getPrice(),
                                        update.getTimestamp()
                                ), MediaType.APPLICATION_JSON));
                    }

                    @Override
                    public void onError(Throwable throwable) {
                        log.error("[SSE] StreamMarketPrices error", throwable);
                        send(emitter, SseEmitter.event()
                                .name("fail")
                                .data(throwable.getMessage() == null ? "stream error" : throwable.getMessage()));
                        emitter.completeWithError(throwable);
                    }

                    @Override
                    public void onCompleted() {
                        send(emitter, SseEmitter.event().name("done").data("{}"));
                        emitter.complete();
                    }
                }
        );

        return emitter;
    }

    @ExceptionHandler(StatusRuntimeException.class)
    public ResponseEntity<ErrorResponse> handleGrpc(StatusRuntimeException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(new ErrorResponse(e.getStatus().getCode() + ": " + e.getStatus().getDescription()));
    }

    private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException e) {
            emitter.completeWithError(e);
        }
    }
}
