# Gabriel Baldi — classificação e treinamento

Responsável por RF02 e RF05. A implementação fica em `services/ml/`, nos módulos de competência e treinamento do Core e em `src/main/resources/static/af/ml/`. Seguir os [contratos propostos](../CONTRACTS.md) e registrar aqui as necessidades de gateway, Compose, persistência e identidade antes da integração.

As [evidências](evidencias/README.md) cobrem a inferência, carga, falha e recuperação de treinamento.

# Entrega Individual — Gabriel Baldi (RF02 e RF05)

## Escopo implementado
- **RF02 — Classificação de competências por Machine Learning:** serviço Python independente (`services/ml/`) com FastAPI e Scikit-learn (`ColumnTransformer` + `OneHotEncoder` + `StandardScaler` + `LogisticRegression`), dataset sintético acadêmico reproduzível, versionamento atômico de artefatos (`.joblib` + `active_model.json`), validação rigorosa de contrato e integração REST autenticada a partir do Core Spring Boot (`POST /api/af/competencias/classificar`).
- **RF05 — Acompanhamento de solicitações de treinamento:** API assíncrona no Core (`POST /api/af/treinamentos`, `GET /api/af/treinamentos`, `GET /api/af/treinamentos/{id}`) com `Idempotency-Key`, persistência transacional com Outbox/Inbox, mensageria durável via RabbitMQ (`skillpath.af.training.v1` + DLQ) e worker Python (`services/ml/app/worker.py`) com estado durável em SQLite, controle de lease e idempotência por `jobId`.
- **RNF01 — Desempenho:** script reproduzível em `services/ml/scripts/load_test_rnf01.py` para 300 usuários simultâneos, com evidências reais em `docs/af/gabriel/evidencias/`.
- **RNF02 — Resiliência:** o Core persiste o job e o evento na outbox mesmo com o serviço de ML ou RabbitMQ indisponíveis, retomando a publicação e o processamento automaticamente após a recuperação.
- **Front-end:** página isolada `src/main/resources/static/ml.html` para classificação de competências, solicitação de treinamento e acompanhamento de status.

## Estratégia de Machine Learning (RF02)
- **Dataset acadêmico:** gerado de forma determinística (`seed` fixa por versão: `v1=42`, `v2=2026`) sobre o catálogo de 12 competências técnicas (`JAVA`, `PYTHON`, `SPRING_BOOT`, `DEVOPS`, `DOCKER`, `KUBERNETES`, `SQL`, `TESTES_AUTOMATIZADOS`, `ARQUITETURA`, `MACHINE_LEARNING`, `RABBITMQ`, `SEGURANCA`).
- **Rotulação:** cada competência possui limiares próprios de corte (`INICIANTE`, `INTERMEDIARIO`, `AVANCADO`) com ruído gaussiano controlado para simular variabilidade real de avaliações.
- **Avaliação:** divisão estratificada 80/20 (`train_test_split`), medindo `accuracy` e `f1Macro` (superiores a 0.85 nos testes automatizados).
- **Troca segura de modelo:** gravação em arquivo temporário + `os.replace` atômico do `.joblib` e do ponteiro `active_model.json`, evitando leitura de artefatos parciais.

## Evidências de testes executados
- **Python (`pytest`):** 8/8 testes aprovados (`services/ml/tests/test_ml.py` e `services/ml/tests/test_worker.py`).
- **Java (`mvnw verify`):** 90/90 testes aprovados, incluindo regressão completa da AC1/AC2, RF02, RF05 e gate **JaCoCo 100%** (linhas, branches e instruções) em 65 classes.
- **Carga (RNF01):** resultados brutos registrados em `docs/af/gabriel/evidencias/rnf01-antes.json` e `docs/af/gabriel/evidencias/rnf01-load-test.json`.

## Documentos desta pasta
- `C4-ML-COMPONENTES.md` — Diagrama C4 nível 3 e diagramas de sequência REST e RabbitMQ.
- `ADR-MENSAGERIA-ASSINCRONA.md` — Decisão arquitetural sobre RabbitMQ, Outbox e Inbox.
- `INTEGRACAO-COMPOSE-GATEWAY.md` — Configurações necessárias para a fase de integração final (Prompt 05).
- `GUIA-DEFESA-ORAL.md` — Roteiro técnico para apresentação dos códigos e diagramas.