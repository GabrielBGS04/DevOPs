package com.example.devops.af.treinamento.api;

import com.example.devops.af.shared.AfAuthService;
import com.example.devops.af.shared.AfExceptionHandler;
import com.example.devops.af.treinamento.application.TreinamentoService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/af/treinamentos")
public class TreinamentoController {

    private final AfAuthService authService;
    private final TreinamentoService treinamentoService;

    public TreinamentoController(AfAuthService authService, TreinamentoService treinamentoService) {
        this.authService = authService;
        this.treinamentoService = treinamentoService;
    }

    @PostMapping
    public ResponseEntity<TreinamentoService.JobDto> solicitar(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody TreinamentoService.SolicitarComando comando,
            HttpServletRequest request) {
        String requestId = AfExceptionHandler.resolveRequestId(request);
        AfAuthService.Principal principal = authService.autenticar(authorization);
        TreinamentoService.ResultadoSolicitacao res = treinamentoService.solicitar(comando, idempotencyKey, principal);
        int status = res.criado() ? 202 : 200;
        return ResponseEntity.status(status)
                .header("Location", "/api/af/treinamentos/" + res.job().id())
                .header("X-Request-Id", requestId)
                .body(res.job());
    }

    @GetMapping
    public ResponseEntity<TreinamentoService.PaginaJobsDto> listar(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String status,
            HttpServletRequest request) {
        String requestId = AfExceptionHandler.resolveRequestId(request);
        AfAuthService.Principal principal = authService.autenticar(authorization);
        return ResponseEntity.ok()
                .header("X-Request-Id", requestId)
                .body(treinamentoService.listar(page, size, status, principal));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TreinamentoService.JobDto> buscarPorId(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String id,
            HttpServletRequest request) {
        String requestId = AfExceptionHandler.resolveRequestId(request);
        AfAuthService.Principal principal = authService.autenticar(authorization);
        return ResponseEntity.ok()
                .header("X-Request-Id", requestId)
                .body(treinamentoService.buscarPorId(id, principal));
    }
}
