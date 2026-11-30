package com.example.skillpath.ia;

import com.example.skillpath.ia.AfIdentity.User;
import com.example.skillpath.ia.model.ModelService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

import static com.example.skillpath.ia.Contrato.*;

@RestController
@RequestMapping("/api/af")
final class AfController {
    private final AfIdentity identity;
    private final CorePort core;
    private final ModelService model;
    private final ActionService actions;

    AfController(AfIdentity identity, CorePort core, ModelService model, ActionService actions) {
        this.identity = identity;
        this.core = core;
        this.model = model;
        this.actions = actions;
    }

    @PostMapping("/recomendacoes")
    Recomendacoes recommend(@RequestBody PedidoRecomendacoes input, HttpServletRequest request) {
        User user = student(request, AfIdentity.RECOMENDACOES, input.alunoId());
        String objective = objective(input.objetivo());
        int limit = input.limite() == null ? 3 : input.limite();
        if (limit < 1 || limit > 10) {
            throw new ApiException(422, "LIMITE_INVALIDO", "O limite deve estar entre 1 e 10");
        }
        var context = core.context(user, AfIdentity.RECOMENDACOES, AfProblems.requestId(request));
        var recommendations = model.recomendar(context, objective, limit);
        return new Recomendacoes(recommendations.isEmpty() ? "SEM_EVIDENCIA" : "FUNDAMENTADO", recommendations);
    }

    @PostMapping("/agente/planejar")
    @ResponseStatus(HttpStatus.CREATED)
    Plano plan(@RequestBody PedidoPlano input, HttpServletRequest request) {
        User user = student(request, AfIdentity.PLAN, input.alunoId());
        String objective = objective(input.objetivo());
        var context = core.context(user, AfIdentity.PLAN, AfProblems.requestId(request));
        Long course = model.planejar(context, objective).orElse(null);
        return actions.propose(user, course);
    }

    @PostMapping("/agente/acoes/{id}/autorizar")
    Decidida decide(@PathVariable UUID id, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                    @RequestBody PedidoDecisao input, HttpServletRequest request) {
        User user = identity.authenticate(request.getHeader("Authorization"), AfIdentity.APPROVE);
        return actions.decide(user, id, key, input, AfProblems.requestId(request));
    }

    private User student(HttpServletRequest request, String scope, Long id) {
        User user = identity.authenticate(request.getHeader("Authorization"), scope);
        if (id == null) {
            throw new ApiException(400, "ALUNO_OBRIGATORIO", "Informe o aluno");
        }
        if (!AfIdentity.validId(id)) {
            throw new ApiException(422, "ALUNO_INVALIDO", "Informe um identificador de aluno válido");
        }
        if (!user.alunoId().equals(id)) {
            throw new ApiException(403, "ALUNO_NAO_AUTORIZADO", "O aluno não pertence ao titular");
        }
        return user;
    }

    private static String objective(String raw) {
        if (raw == null) {
            throw new ApiException(400, "OBJETIVO_OBRIGATORIO", "Informe o objetivo");
        }
        String value = raw.strip();
        if (value.isEmpty() || value.codePointCount(0, value.length()) > 1000) {
            throw new ApiException(422, "OBJETIVO_INVALIDO", "O objetivo deve ter de 1 a 1000 caracteres");
        }
        return value;
    }
}
