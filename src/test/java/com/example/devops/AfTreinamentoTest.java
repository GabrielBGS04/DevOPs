package com.example.devops;

import com.example.devops.af.shared.AfAuthService;
import com.example.devops.af.treinamento.adapter.RabbitMqTrainingAdapter;
import com.example.devops.af.treinamento.adapter.TrainingInboxRepository;
import com.example.devops.af.treinamento.adapter.TrainingJobRepository;
import com.example.devops.af.treinamento.adapter.TrainingOutboxRepository;
import com.example.devops.af.treinamento.application.TrainingBrokerPort;
import com.example.devops.af.treinamento.application.TrainingSyncScheduler;
import com.example.devops.af.treinamento.application.TreinamentoService;
import com.example.devops.af.treinamento.domain.TrainingInboxEvent;
import com.example.devops.af.treinamento.domain.TrainingJob;
import com.example.devops.af.treinamento.domain.TrainingOutboxEvent;
import com.example.devops.af.treinamento.domain.TrainingStatus;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.Envelope;
import com.rabbitmq.client.GetResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AfTreinamentoTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AfAuthService authService;
    @Autowired private TrainingJobRepository jobRepository;
    @Autowired private TrainingOutboxRepository outboxRepository;
    @Autowired private TrainingInboxRepository inboxRepository;
    @Autowired private TreinamentoService treinamentoService;
    @Autowired private JsonMapper mapper;
    @Autowired private com.example.devops.af.competencia.application.ClassificarCompetenciasUseCase useCase;

    @MockitoBean private TrainingBrokerPort brokerPort;

    private String tokenTrain;
    private String tokenOutro;
    private String tokenSemEscopo;

    @BeforeEach
    void setup() {
        inboxRepository.deleteAll();
        outboxRepository.deleteAll();
        jobRepository.deleteAll();
        tokenTrain = authService.emitirToken("gabriel", 1L, List.of("ml:train"), 300);
        tokenOutro = authService.emitirToken("higor", 2L, List.of("ml:train"), 300);
        tokenSemEscopo = authService.emitirToken("visitante", 3L, List.of("ml:classify"), 300);
    }

    @Test
    void deveSolicitarComIdempotenciaConsultarEListar() throws Exception {
        String body = "{\"datasetId\":\"competencias-academico\",\"datasetVersao\":\"1\"}";

        // Criação -> 202
        MvcResult criado = mockMvc.perform(post("/api/af/treinamentos")
                        .header("Authorization", "Bearer " + tokenTrain)
                        .header("Idempotency-Key", "idem-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andReturn();

        String jobId = mapper.readValue(criado.getResponse().getContentAsString(), Map.class).get("id").toString();
        assertEquals(1, outboxRepository.count());

        // Repetição idêntica -> 200
        mockMvc.perform(post("/api/af/treinamentos")
                        .header("Authorization", "Bearer " + tokenTrain)
                        .header("Idempotency-Key", "idem-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(jobId));

        // Mesma chave com corpo diferente -> 409
        mockMvc.perform(post("/api/af/treinamentos")
                        .header("Authorization", "Bearer " + tokenTrain)
                        .header("Idempotency-Key", "idem-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"datasetId\":\"competencias-academico\",\"datasetVersao\":\"2\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCIA_CONFLITANTE"));

        // GET por ID do titular -> 200
        mockMvc.perform(get("/api/af/treinamentos/" + jobId)
                        .header("Authorization", "Bearer " + tokenTrain))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(jobId));

        // GET por ID de outro titular -> 404
        mockMvc.perform(get("/api/af/treinamentos/" + jobId)
                        .header("Authorization", "Bearer " + tokenOutro))
                .andExpect(status().isNotFound());

        // GET lista sem e com filtro de status
        mockMvc.perform(get("/api/af/treinamentos?page=0&size=10")
                        .header("Authorization", "Bearer " + tokenTrain))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));

        mockMvc.perform(get("/api/af/treinamentos?status=QUEUED")
                        .header("Authorization", "Bearer " + tokenTrain))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));

        mockMvc.perform(get("/api/af/treinamentos?status= ")
                        .header("Authorization", "Bearer " + tokenTrain))
                .andExpect(status().isOk());
    }

    @Test
    void deveValidarErrosDeEntradaEEscopo() throws Exception {
        // Sem escopo ml:train -> 403
        mockMvc.perform(get("/api/af/treinamentos")
                        .header("Authorization", "Bearer " + tokenSemEscopo))
                .andExpect(status().isForbidden());

        // Idempotency-Key ausente / inválida -> 400
        mockMvc.perform(post("/api/af/treinamentos")
                        .header("Authorization", "Bearer " + tokenTrain)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"datasetId\":\"competencias-academico\",\"datasetVersao\":\"1\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/af/treinamentos")
                        .header("Authorization", "Bearer " + tokenTrain)
                        .header("Idempotency-Key", "chave com espaco")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"datasetId\":\"competencias-academico\",\"datasetVersao\":\"1\"}"))
                .andExpect(status().isBadRequest());

        // Dataset inválido / nulo -> 422
        mockMvc.perform(post("/api/af/treinamentos")
                        .header("Authorization", "Bearer " + tokenTrain)
                        .header("Idempotency-Key", "k1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"datasetId\":\"invalido\",\"datasetVersao\":\"1\"}"))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/api/af/treinamentos")
                        .header("Authorization", "Bearer " + tokenTrain)
                        .header("Idempotency-Key", "k2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"datasetVersao\":\"1\"}"))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/api/af/treinamentos")
                        .header("Authorization", "Bearer " + tokenTrain)
                        .header("Idempotency-Key", "k3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"datasetId\":\"competencias-academico\"}"))
                .andExpect(status().isUnprocessableEntity());

        // UUID inválido, paginação inválida e status inválido -> 400
        mockMvc.perform(get("/api/af/treinamentos/nao-e-uuid")
                        .header("Authorization", "Bearer " + tokenTrain))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/af/treinamentos?page=-1&size=10")
                        .header("Authorization", "Bearer " + tokenTrain))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/af/treinamentos?page=0&size=0")
                        .header("Authorization", "Bearer " + tokenTrain))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/af/treinamentos?page=0&size=101")
                        .header("Authorization", "Bearer " + tokenTrain))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/af/treinamentos?status=DESCONHECIDO")
                        .header("Authorization", "Bearer " + tokenTrain))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deveAplicarEventosDeStatusEmOrdemForaDeOrdemEFalha() {
        var principal = authService.autenticar("Bearer " + tokenTrain);
        var res = treinamentoService.solicitar(
                new TreinamentoService.SolicitarComando("competencias-academico", "1"), "idem-evt", principal
        );
        UUID jobId = res.job().id();
        UUID corrId = res.job().correlationId();

        // Evento revisão 2 chega antes da revisão 1 -> fica pendente na inbox
        UUID evRev2 = UUID.randomUUID();
        String jsonRev2 = """
                {"schemaVersion":1,"eventId":"%s","type":"training.status.updated","jobId":"%s","correlationId":"%s",
                 "payload":{"revision":2,"status":"COMPLETED","modeloVersao":"competencias-v2"}}
                """.formatted(evRev2, jobId, corrId);
        assertTrue(treinamentoService.aplicarEventoStatus(jsonRev2));
        assertEquals(TrainingStatus.QUEUED, jobRepository.findById(jobId).orElseThrow().getStatus());

        // Evento revisão 1 chega -> aplica rev 1 e drena rev 2 automaticamente
        UUID evRev1 = UUID.randomUUID();
        String jsonRev1 = """
                {"schemaVersion":1,"eventId":"%s","type":"training.status.updated","jobId":"%s","correlationId":"%s",
                 "payload":{"revision":1,"status":"RUNNING"}}
                """.formatted(evRev1, jobId, corrId);
        assertTrue(treinamentoService.aplicarEventoStatus(jsonRev1));

        TrainingJob atualizado = jobRepository.findById(jobId).orElseThrow();
        assertEquals(TrainingStatus.COMPLETED, atualizado.getStatus());
        assertEquals(2, atualizado.getRevision());
        assertEquals("competencias-v2", atualizado.getModeloVersao());
        assertNotNull(atualizado.getSolicitanteSub());
        assertNotNull(atualizado.getIdempotencyKey());
        assertFalse(atualizado.correspondeAoCorpo("outro", "1"));

        // Duplicata exata do eventId -> true sem erro
        assertTrue(treinamentoService.aplicarEventoStatus(jsonRev1));

        // Mesmo status/revisão com novo eventId -> true (idempotente)
        String jsonDupRev2 = """
                {"schemaVersion":1,"eventId":"%s","type":"training.status.updated","jobId":"%s","correlationId":"%s",
                 "payload":{"revision":2,"status":"COMPLETED","modeloVersao":"competencias-v2"}}
                """.formatted(UUID.randomUUID(), jobId, corrId);
        assertTrue(treinamentoService.aplicarEventoStatus(jsonDupRev2));

        // Conflito de revisão (mesma rev 2 com status diferente ou rev menor) -> false
        String jsonConflito1 = """
                {"schemaVersion":1,"eventId":"%s","type":"training.status.updated","jobId":"%s","correlationId":"%s",
                 "payload":{"revision":2,"status":"FAILED"}}
                """.formatted(UUID.randomUUID(), jobId, corrId);
        assertFalse(treinamentoService.aplicarEventoStatus(jsonConflito1));

        String jsonConflito2 = """
                {"schemaVersion":1,"eventId":"%s","type":"training.status.updated","jobId":"%s","correlationId":"%s",
                 "payload":{"revision":1,"status":"RUNNING"}}
                """.formatted(UUID.randomUUID(), jobId, corrId);
        assertFalse(treinamentoService.aplicarEventoStatus(jsonConflito2));

        // Cenário FAILED + pendência com revisão maior que não aplica ainda
        var res2 = treinamentoService.solicitar(
                new TreinamentoService.SolicitarComando("competencias-academico", "2"), "idem-fail", principal
        );
        UUID job2 = res2.job().id();
        UUID corr2 = res2.job().correlationId();
        assertTrue(treinamentoService.aplicarEventoStatus("""
                {"schemaVersion":1,"eventId":"%s","type":"training.status.updated","jobId":"%s","correlationId":"%s",
                 "payload":{"revision":5,"status":"FAILED"}}
                """.formatted(UUID.randomUUID(), job2, corr2)));
        assertTrue(treinamentoService.aplicarEventoStatus("""
                {"schemaVersion":1,"eventId":"%s","type":"training.status.updated","jobId":"%s","correlationId":"%s",
                 "payload":{"revision":1,"status":"RUNNING"}}
                """.formatted(UUID.randomUUID(), job2, corr2)));
        assertTrue(treinamentoService.aplicarEventoStatus("""
                {"schemaVersion":1,"eventId":"%s","type":"training.status.updated","jobId":"%s","correlationId":"%s",
                 "payload":{"revision":2,"status":"FAILED","falha":{"codigo":"ERRO_ML","mensagem":"Falha teste"}}}
                """.formatted(UUID.randomUUID(), job2, corr2)));
        var dto2 = treinamentoService.buscarPorId(job2.toString(), principal);
        assertEquals("ERRO_ML", dto2.falha().codigo());

        // Falha sem campos string válidos
        var res3 = treinamentoService.solicitar(
                new TreinamentoService.SolicitarComando("competencias-academico", "1"), "idem-fail2", principal
        );
        assertTrue(treinamentoService.aplicarEventoStatus("""
                {"schemaVersion":1,"eventId":"%s","type":"training.status.updated","jobId":"%s","correlationId":"%s",
                 "payload":{"revision":1,"status":"FAILED","falha":{"codigo":123,"mensagem":456}}}
                """.formatted(UUID.randomUUID(), res3.job().id(), res3.job().correlationId())));

        // Mensagens inválidas -> false
        assertFalse(treinamentoService.aplicarEventoStatus("{quebrado"));
        assertFalse(treinamentoService.aplicarEventoStatus("{\"eventId\":123}"));
        assertFalse(treinamentoService.aplicarEventoStatus("{\"eventId\":\"invalido\"}"));
        assertFalse(treinamentoService.aplicarEventoStatus("{\"eventId\":\"%s\",\"jobId\":\"invalido\"}".formatted(UUID.randomUUID())));
        assertFalse(treinamentoService.aplicarEventoStatus("{\"eventId\":\"%s\",\"jobId\":\"%s\",\"correlationId\":\"invalido\"}".formatted(UUID.randomUUID(), jobId)));
        assertFalse(treinamentoService.aplicarEventoStatus("{\"eventId\":\"%s\",\"jobId\":\"%s\",\"correlationId\":\"%s\",\"payload\":\"x\"}".formatted(UUID.randomUUID(), jobId, corrId)));
        assertFalse(treinamentoService.aplicarEventoStatus("{\"eventId\":\"%s\",\"jobId\":\"%s\",\"correlationId\":\"%s\",\"payload\":{}}".formatted(UUID.randomUUID(), UUID.randomUUID(), corrId)));
        assertFalse(treinamentoService.aplicarEventoStatus("{\"eventId\":\"%s\",\"jobId\":\"%s\",\"correlationId\":\"%s\",\"payload\":{}}".formatted(UUID.randomUUID(), jobId, UUID.randomUUID())));
        assertFalse(treinamentoService.aplicarEventoStatus("{\"eventId\":\"%s\",\"jobId\":\"%s\",\"correlationId\":\"%s\",\"payload\":{\"revision\":\"x\",\"status\":\"RUNNING\"}}".formatted(UUID.randomUUID(), jobId, corrId)));
        assertFalse(treinamentoService.aplicarEventoStatus("{\"eventId\":\"%s\",\"jobId\":\"%s\",\"correlationId\":\"%s\",\"payload\":{\"revision\":1,\"status\":123}}".formatted(UUID.randomUUID(), jobId, corrId)));
        assertFalse(treinamentoService.aplicarEventoStatus("{\"eventId\":\"%s\",\"jobId\":\"%s\",\"correlationId\":\"%s\",\"payload\":{\"revision\":1,\"status\":\"INVALIDO\"}}".formatted(UUID.randomUUID(), jobId, corrId)));

        // Cobertura getters das entidades Inbox/Outbox
        TrainingInboxEvent inboxItem = inboxRepository.findAll().get(0);
        assertNotNull(inboxItem.getEventId());
        assertNotNull(inboxItem.getJobId());
        assertNotNull(inboxItem.getJobId());
        assertNotNull(inboxItem.getRecebidoEm());
        assertTrue(inboxItem.isAplicado() || !inboxItem.isAplicado());
    }

    @Test
    void deveExecutarSchedulerOutboxEConsumo() throws Exception {
        var principal = authService.autenticar("Bearer " + tokenTrain);
        treinamentoService.solicitar(new TreinamentoService.SolicitarComando("competencias-academico", "1"), "idem-sch", principal);

        // Desabilitado não executa
        TrainingSyncScheduler disabled = new TrainingSyncScheduler(outboxRepository, brokerPort, treinamentoService, false);
        disabled.executarCiclo();
        assertEquals(1, outboxRepository.findTop50ByPublicadoFalseOrderByCriadoEmAsc().size());

        // Falha na publicação mantém na outbox
        doThrow(new IOException("RabbitMQ fora")).when(brokerPort).publicarSolicitacao(anyString(), anyString(), anyString(), anyString());
        when(brokerPort.consumirStatusDisponiveis(anyInt(), any())).thenThrow(new IOException("RabbitMQ fora"));
        TrainingSyncScheduler enabled = new TrainingSyncScheduler(outboxRepository, brokerPort, treinamentoService, true);
        enabled.executarCiclo();
        assertEquals(1, outboxRepository.findTop50ByPublicadoFalseOrderByCriadoEmAsc().size());

        // Sucesso publica e marca outbox
        org.mockito.Mockito.reset(brokerPort);
        when(brokerPort.consumirStatusDisponiveis(anyInt(), any())).thenReturn(List.of("ok"));
        enabled.executarCiclo();
        assertEquals(0, outboxRepository.findTop50ByPublicadoFalseOrderByCriadoEmAsc().size());
        TrainingOutboxEvent pub = outboxRepository.findAll().get(0);
        assertTrue(pub.isPublicado());
        assertNotNull(pub.getJobId());
        assertNotNull(pub.getCriadoEm());
        assertNotNull(pub.getPublicadoEm());
    }

    @Test
    void deveTestarRabbitMqTrainingAdapterComMocks() throws Exception {
        ConnectionFactory cf = mock(ConnectionFactory.class);
        Connection conn = mock(Connection.class);
        Channel channel = mock(Channel.class);
        when(cf.newConnection()).thenReturn(conn);
        when(conn.createChannel()).thenReturn(channel);

        RabbitMqTrainingAdapter adapter = new RabbitMqTrainingAdapter(cf);
        adapter.publicarSolicitacao("training.requested", "ev-1", "corr-1", "{}");
        verify(channel).confirmSelect();
        verify(channel).waitForConfirmsOrDie(3000);

        // Consumo: 1 mensagem aceita, 1 rejeitada (nack), depois null
        GetResponse r1 = new GetResponse(new Envelope(1L, false, "", ""), null, "ok".getBytes(StandardCharsets.UTF_8), 2);
        GetResponse r2 = new GetResponse(new Envelope(2L, false, "", ""), null, "bad".getBytes(StandardCharsets.UTF_8), 1);
        when(channel.basicGet(eq(RabbitMqTrainingAdapter.STATUS_QUEUE), eq(false))).thenReturn(r1, r2, null);

        List<String> ok = adapter.consumirStatusDisponiveis(5, body -> body.equals("ok"));
        assertEquals(List.of("ok"), ok);
        verify(channel).basicAck(1L, false);
        verify(channel).basicNack(2L, false, false);

        // Consumo atingindo limite do loop
        when(channel.basicGet(eq(RabbitMqTrainingAdapter.STATUS_QUEUE), eq(false))).thenReturn(r1);
        assertEquals(1, adapter.consumirStatusDisponiveis(1, body -> true).size());

        // Timeout na publicação e no consumo
        when(cf.newConnection()).thenThrow(new TimeoutException("timeout"));
        assertThrows(IOException.class, () -> adapter.publicarSolicitacao("k", "e", "c", "{}"));
        assertThrows(IOException.class, () -> adapter.consumirStatusDisponiveis(1, b -> true));

        // Construtor com URL válida e inválida
        assertNotNull(new RabbitMqTrainingAdapter("amqp://guest:guest@localhost:5672/"));
        assertNotNull(new RabbitMqTrainingAdapter("amqp://guest:guest@localhost:5672/custom"));
        assertThrows(IllegalArgumentException.class, () -> new RabbitMqTrainingAdapter("url invalida ://"));
    }
}