package com.example.devops.af.treinamento.application;

import com.example.devops.af.shared.AfApiException;
import com.example.devops.af.shared.AfAuthService;
import com.example.devops.af.shared.ProblemResponse;
import com.example.devops.af.treinamento.adapter.RabbitMqTrainingAdapter;
import com.example.devops.af.treinamento.adapter.TrainingInboxRepository;
import com.example.devops.af.treinamento.adapter.TrainingJobRepository;
import com.example.devops.af.treinamento.adapter.TrainingOutboxRepository;
import com.example.devops.af.treinamento.domain.TrainingInboxEvent;
import com.example.devops.af.treinamento.domain.TrainingJob;
import com.example.devops.af.treinamento.domain.TrainingOutboxEvent;
import com.example.devops.af.treinamento.domain.TrainingStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class TreinamentoService {

    public static final String SCOPE_TRAIN = "ml:train";
    private static final Pattern IDEM_PATTERN = Pattern.compile("^[!-~]{1,128}$");
    private static final Set<String> DATASETS_PERMITIDOS = Set.of(
            "competencias-academico:1",
            "competencias-academico:2"
    );

    public record SolicitarComando(String datasetId, String datasetVersao) { }
    public record FalhaDto(String codigo, String mensagem) { }
    public record JobDto(
            UUID id,
            UUID correlationId,
            String datasetId,
            String datasetVersao,
            TrainingStatus status,
            String modeloVersao,
            FalhaDto falha,
            Instant criadoEm,
            Instant atualizadoEm
    ) { }
    public record ResultadoSolicitacao(boolean criado, JobDto job) { }
    public record PaginaJobsDto(List<JobDto> items, int page, int size, long total) { }

    private final TrainingJobRepository jobRepository;
    private final TrainingOutboxRepository outboxRepository;
    private final TrainingInboxRepository inboxRepository;
    private final JsonMapper mapper;

    public TreinamentoService(TrainingJobRepository jobRepository,
                              TrainingOutboxRepository outboxRepository,
                              TrainingInboxRepository inboxRepository,
                              JsonMapper mapper) {
        this.jobRepository = jobRepository;
        this.outboxRepository = outboxRepository;
        this.inboxRepository = inboxRepository;
        this.mapper = mapper;
    }

    @Transactional
    public ResultadoSolicitacao solicitar(SolicitarComando comando, String idempotencyKey, AfAuthService.Principal principal) {
        exigirEscopoTreinamento(principal);
        if (idempotencyKey == null || !IDEM_PATTERN.matcher(idempotencyKey).matches()) {
            throw new AfApiException(400, "IDEMPOTENCY_KEY_INVALIDA", "Cabeçalho Idempotency-Key obrigatório (1 a 128 caracteres ASCII visíveis)");
        }
        String datasetId = comando.datasetId();
        String datasetVersao = comando.datasetVersao();
        if (datasetId == null || datasetVersao == null || !DATASETS_PERMITIDOS.contains(datasetId + ":" + datasetVersao)) {
            throw new AfApiException(
                    422,
                    "DATASET_INVALIDO",
                    "Conjunto de dados não permitido",
                    List.of(new ProblemResponse.Violation("datasetId", "NAO_SUPORTADO"))
            );
        }

        Optional<TrainingJob> existente = jobRepository.findBySolicitanteSubAndIdempotencyKey(principal.sub(), idempotencyKey);
        if (existente.isPresent()) {
            TrainingJob job = existente.get();
            if (!job.correspondeAoCorpo(datasetId, datasetVersao)) {
                throw new AfApiException(409, "IDEMPOTENCIA_CONFLITANTE", "Idempotency-Key reutilizada com parâmetros diferentes");
            }
            return new ResultadoSolicitacao(false, toDto(job));
        }

        Instant agora = Instant.now();
        UUID jobId = UUID.randomUUID();
        UUID correlationId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        TrainingJob job = new TrainingJob(jobId, correlationId, principal.sub(), idempotencyKey, datasetId, datasetVersao, agora);
        jobRepository.save(job);

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("schemaVersion", 1);
        envelope.put("eventId", eventId.toString());
        envelope.put("type", RabbitMqTrainingAdapter.ROUTING_REQUESTED);
        envelope.put("jobId", jobId.toString());
        envelope.put("correlationId", correlationId.toString());
        envelope.put("occurredAt", agora.toString());
        envelope.put("payload", Map.of("datasetId", datasetId, "datasetVersao", datasetVersao));

        TrainingOutboxEvent outbox = new TrainingOutboxEvent(
                eventId, jobId, correlationId, RabbitMqTrainingAdapter.ROUTING_REQUESTED,
                mapper.writeValueAsString(envelope), agora
        );
        outboxRepository.save(outbox);

        return new ResultadoSolicitacao(true, toDto(job));
    }

    @Transactional(readOnly = true)
    public JobDto buscarPorId(String idTexto, AfAuthService.Principal principal) {
        exigirEscopoTreinamento(principal);
        UUID id = parseUuid(idTexto);
        TrainingJob job = jobRepository.findByIdAndSolicitanteSub(id, principal.sub())
                .orElseThrow(() -> new AfApiException(404, "TREINAMENTO_NAO_ENCONTRADO", "Solicitação de treinamento não encontrada"));
        return toDto(job);
    }

    @Transactional(readOnly = true)
    public PaginaJobsDto listar(int page, int size, String statusTexto, AfAuthService.Principal principal) {
        exigirEscopoTreinamento(principal);
        if (page < 0 || size < 1 || size > 100) {
            throw new AfApiException(400, "PAGINACAO_INVALIDA", "Parâmetros page (>=0) e size (1..100) inválidos");
        }
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Order.desc("criadoEm"), Sort.Order.desc("id")));
        Page<TrainingJob> resultado;
        if (statusTexto == null || statusTexto.isBlank()) {
            resultado = jobRepository.findBySolicitanteSub(principal.sub(), pageRequest);
        } else {
            TrainingStatus status = parseStatus(statusTexto);
            resultado = jobRepository.findBySolicitanteSubAndStatus(principal.sub(), status, pageRequest);
        }
        List<JobDto> items = resultado.getContent().stream().map(TreinamentoService::toDto).toList();
        return new PaginaJobsDto(items, page, size, resultado.getTotalElements());
    }

    @Transactional
    public boolean aplicarEventoStatus(String rawJson) {
        Map<?, ?> envelope;
        try {
            envelope = mapper.readValue(rawJson, Map.class);
        } catch (RuntimeException e) {
            return false;
        }

        UUID eventId = parseUuidSeguro(envelope.get("eventId"));
        UUID jobId = parseUuidSeguro(envelope.get("jobId"));
        UUID correlationId = parseUuidSeguro(envelope.get("correlationId"));
        if (eventId == null || jobId == null || correlationId == null || !(envelope.get("payload") instanceof Map<?, ?> payload)) {
            return false;
        }
        if (inboxRepository.existsById(eventId)) {
            return true;
        }

        Optional<TrainingJob> optJob = jobRepository.findById(jobId);
        if (optJob.isEmpty() || !optJob.get().getCorrelationId().equals(correlationId)) {
            return false;
        }
        TrainingJob job = optJob.get();
        if (!(payload.get("revision") instanceof Number revNum) || !(payload.get("status") instanceof String statusStr)) {
            return false;
        }
        int revision = revNum.intValue();
        TrainingStatus novoStatus = parseStatusSeguro(statusStr);
        if (novoStatus == null) {
            return false;
        }

        Instant agora = Instant.now();
        if (revision <= job.getRevision()) {
            boolean mesmaTransicao = revision == job.getRevision() && novoStatus == job.getStatus();
            if (mesmaTransicao) {
                inboxRepository.save(new TrainingInboxEvent(eventId, jobId, revision, rawJson, true, agora));
                return true;
            }
            return false;
        }

        if (revision > job.getRevision() + 1) {
            inboxRepository.save(new TrainingInboxEvent(eventId, jobId, revision, rawJson, false, agora));
            return true;
        }

        aplicarPayloadNoJob(job, novoStatus, revision, payload, agora);
        inboxRepository.save(new TrainingInboxEvent(eventId, jobId, revision, rawJson, true, agora));
        aplicarPendenciasOrdenadas(job, agora);
        jobRepository.save(job);
        return true;
    }

    private void aplicarPendenciasOrdenadas(TrainingJob job, Instant agora) {
        List<TrainingInboxEvent> pendentes = inboxRepository.findByJobIdAndAplicadoFalseOrderByRevisionAsc(job.getId());
        for (TrainingInboxEvent pendente : pendentes) {
            if (pendente.getRevision() == job.getRevision() + 1) {
                Map<?, ?> env = mapper.readValue(pendente.getPayloadJson(), Map.class);
                Map<?, ?> payload = (Map<?, ?>) env.get("payload");
                TrainingStatus status = TrainingStatus.valueOf((String) payload.get("status"));
                aplicarPayloadNoJob(job, status, pendente.getRevision(), payload, agora);
                pendente.marcarAplicado();
                inboxRepository.save(pendente);
            }
        }
    }

    private void aplicarPayloadNoJob(TrainingJob job, TrainingStatus novoStatus, int revision, Map<?, ?> payload, Instant agora) {
        String modeloVersao = payload.get("modeloVersao") instanceof String s ? s : null;
        String falhaCodigo = null;
        String falhaMensagem = null;
        if (payload.get("falha") instanceof Map<?, ?> falhaMap) {
            falhaCodigo = falhaMap.get("codigo") instanceof String c ? c : null;
            falhaMensagem = falhaMap.get("mensagem") instanceof String m ? m : null;
        }
        job.aplicarTransicao(novoStatus, revision, modeloVersao, falhaCodigo, falhaMensagem, agora);
    }

    private static void exigirEscopoTreinamento(AfAuthService.Principal principal) {
        if (!principal.hasScope(SCOPE_TRAIN)) {
            throw new AfApiException(403, "ESCOPO_INSUFICIENTE", "Escopo ml:train é obrigatório");
        }
    }

    private static UUID parseUuid(String texto) {
        try {
            return UUID.fromString(texto);
        } catch (IllegalArgumentException e) {
            throw new AfApiException(400, "UUID_INVALIDO", "Identificador de job inválido");
        }
    }

    private static TrainingStatus parseStatus(String texto) {
        try {
            return TrainingStatus.valueOf(texto);
        } catch (IllegalArgumentException e) {
            throw new AfApiException(400, "STATUS_INVALIDO", "Status de treinamento desconhecido");
        }
    }

    private static UUID parseUuidSeguro(Object obj) {
        if (!(obj instanceof String s)) {
            return null;
        }
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static TrainingStatus parseStatusSeguro(String s) {
        try {
            return TrainingStatus.valueOf(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static JobDto toDto(TrainingJob job) {
        FalhaDto falha = job.getFalhaCodigo() != null ? new FalhaDto(job.getFalhaCodigo(), job.getFalhaMensagem()) : null;
        return new JobDto(
                job.getId(),
                job.getCorrelationId(),
                job.getDatasetId(),
                job.getDatasetVersao(),
                job.getStatus(),
                job.getModeloVersao(),
                falha,
                job.getCriadoEm(),
                job.getAtualizadoEm()
        );
    }
}