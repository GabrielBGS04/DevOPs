package com.example.devops.af.competencia.api;

import com.example.devops.af.competencia.application.ClassificarCompetenciasUseCase;
import com.example.devops.af.shared.AfAuthService;
import com.example.devops.af.shared.AfExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/af/competencias")
public class CompetenciaController {

    private final AfAuthService authService;
    private final ClassificarCompetenciasUseCase useCase;

    public CompetenciaController(AfAuthService authService, ClassificarCompetenciasUseCase useCase) {
        this.authService = authService;
        this.useCase = useCase;
    }

    @PostMapping("/classificar")
    public ResponseEntity<ClassificarCompetenciasUseCase.Resposta> classificar(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody ClassificarCompetenciasUseCase.Comando comando,
            HttpServletRequest request) {
        String requestId = AfExceptionHandler.resolveRequestId(request);
        AfAuthService.Principal principal = authService.autenticar(authorization);
        ClassificarCompetenciasUseCase.Resposta resposta = useCase.executar(comando, principal, requestId);
        return ResponseEntity.ok()
                .header("X-Request-Id", requestId)
                .body(resposta);
    }
}