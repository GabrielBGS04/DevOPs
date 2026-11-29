# Guia Rápido para Defesa Oral — Gabriel Baldi

## Arquivos-chave para mostrar na tela
1. **RF02 (ML Python):** `services/ml/app/ml_pipeline.py` (dataset sintético, `Pipeline` Scikit-learn, métricas e gravação atômica) e `services/ml/app/main.py` (`POST /internal/v1/classificacoes`).
2. **RF02 (Core Java):** `ClassificarCompetenciasUseCase.java` e `HttpMlClientAdapter.java` (Ports & Adapters, timeout de 1,5 s).
3. **RF05 (RabbitMQ + Outbox):** `TreinamentoService.java` (gravação transacional Job + Outbox, idempotência e Inbox ordenada), `RabbitMqTrainingAdapter.java` (exchange durável + DLQ) e `services/ml/app/worker.py` (consumo durável + lease).
4. **QA e Carga:** `AfCompetenciaTest.java`, `AfTreinamentoTest.java` (JaCoCo 100%) e `docs/af/gabriel/evidencias/rnf01-load-test.json`.

## Limitações conhecidas para citar com transparência
- Dataset sintético acadêmico (não usa dados reais de colaboradores).
- Autenticação JWT HS256 demonstrativa com emissor local (sem IdP corporativo externo).
- Teste de carga inicial executado localmente no host Windows; medição final via gateway Nginx será feita na fase de integração com Docker Compose.