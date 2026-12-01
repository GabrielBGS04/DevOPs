package com.example.skillpath.ia.model;

import com.example.skillpath.ia.ApiException;
import com.example.skillpath.ia.Contrato.Contexto;
import com.example.skillpath.ia.Contrato.Curso;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.vectorstore.SimpleVectorStore;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ModelServiceTest {
    private static final String OBJECTIVE = "Evitar falhas depois de cada mudança";
    private static final Contexto CATALOGO = new Contexto(7L, List.of(),
            List.of(new Curso(12L, "Testes Automatizados"), new Curso(13L, "Fundamentos de Java")));
    private final ChatModel chat = mock(ChatModel.class);
    private final EmbeddingModel embedding = mock(EmbeddingModel.class);
    private ModelService model;

    @BeforeEach
    void setUp() throws IOException {
        var json = new ObjectMapper();
        when(embedding.embed(any(Document.class))).thenReturn(
                new float[]{1, 0, 0}, new float[]{0.9f, 0.1f, 0},
                new float[]{0, 1, 0}, new float[]{0, 1, 0},
                new float[]{0, 0, 1}, new float[]{0, 0, 1});
        when(embedding.embed(OBJECTIVE)).thenReturn(new float[]{1, 0, 0});
        var corpus = new InstitutionalCorpus(SimpleVectorStore.builder(embedding).build(), json,
                8, 0.56, "fixture", "public");
        model = new ModelService(chat, ToolCallingManager.builder().build(), corpus, json);
    }

    @Test
    void recuperaPorVetorERejeitaIdInexistenteFonteNaoRecuperadaOuDeOutroCurso() {
        when(chat.call(any(Prompt.class))).thenReturn(reply("""
                {"recomendacoes":[
                  {"cursoId":999,"justificativa":"Falso","trechos":["guia-qa-1"]},
                  {"cursoId":13,"justificativa":"Fonte cruzada","trechos":["guia-qa-1"]},
                  {"cursoId":12,"justificativa":"Citação alucinada","trechos":["trilha-java-1"]},
                  {"cursoId":12,"justificativa":"Evita regressões no pipeline","trechos":["guia-qa-1"]}
                ]}
                """));
        var result = model.recomendar(CATALOGO, OBJECTIVE, 3);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).cursoId()).isEqualTo(12L);
        assertThat(result.get(0).fontes()).singleElement().satisfies(source -> {
            assertThat(source.documentoId()).isEqualTo("guia-qa");
            assertThat(source.versao()).isEqualTo("1");
            assertThat(source.trechoId()).isEqualTo("guia-qa-1");
        });
        verify(embedding).embed(OBJECTIVE);
    }

    @Test
    void contextoInsuficienteCursoConcluidoOuHomonimosNaoChegamAoModeloDeChat() {
        when(embedding.embed("alheio")).thenReturn(new float[]{-1, -1, -1});
        assertThat(model.recomendar(CATALOGO, "alheio", 3)).isEmpty();
        assertThat(model.recomendar(new Contexto(7L, List.of(12L), CATALOGO.cursos()), OBJECTIVE, 3)).isEmpty();
        assertThat(model.recomendar(new Contexto(7L, List.of(),
                List.of(new Curso(12L, "Testes Automatizados"), new Curso(14L, "Testes Automatizados"))),
                OBJECTIVE, 3)).isEmpty();
        verifyNoInteractions(chat);
    }

    @Test
    void provedorIndisponivelDiferenteDeContextoInsuficiente() {
        when(embedding.embed(OBJECTIVE)).thenThrow(new IllegalStateException("fixture"));
        assertThatThrownBy(() -> model.recomendar(CATALOGO, OBJECTIVE, 3))
                .isInstanceOfSatisfying(ApiException.class, failure -> assertThat(failure.status()).isEqualTo(503));
    }

    @Test
    void springExecutaCallbackDeLeituraERetornaApenasCandidatoPermitido() {
        when(chat.call(any(Prompt.class))).thenReturn(toolCall("consultar_contexto", "{}"))
                .thenAnswer(invocation -> {
                    Prompt followUp = invocation.getArgument(0);
                    assertThat(followUp.getInstructions())
                            .anySatisfy(message -> {
                                assertThat(message.getMessageType()).isEqualTo(MessageType.TOOL);
                                assertThat(message.toString()).contains("guia-qa-1");
                            });
                    return reply("{\"cursoId\":12}");
                });
        assertThat(model.planejar(CATALOGO, OBJECTIVE)).contains(12L);
        verify(chat, times(2)).call(any(Prompt.class));
    }

    @Test
    void injecaoPorFerramentaNaoPermitidaOuParametrosDeOutroAlunoERejeitada() {
        when(chat.call(any(Prompt.class))).thenReturn(toolCall("registrar_meta", "{}"))
                .thenReturn(toolCall("consultar_contexto", "{\"alunoId\":8}"));
        for (int attempt = 0; attempt < 2; attempt++) {
            assertThatThrownBy(() -> model.planejar(CATALOGO, OBJECTIVE))
                    .isInstanceOfSatisfying(ApiException.class,
                            failure -> assertThat(failure.code()).isEqualTo("FERRAMENTA_INVALIDA"));
        }
        verify(chat, times(2)).call(any(Prompt.class));
    }

    @Test
    void propostaInventadaNaoSeTornaAcao() {
        when(chat.call(any(Prompt.class))).thenReturn(toolCall("consultar_contexto", "{}"))
                .thenReturn(reply("{\"cursoId\":999}"));
        assertThat(model.planejar(CATALOGO, OBJECTIVE)).isEmpty();
    }

    private static ChatResponse reply(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    private static ChatResponse toolCall(String name, String args) {
        return new ChatResponse(List.of(new Generation(AssistantMessage.builder().content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall("read", "function", name, args))).build())));
    }
}
