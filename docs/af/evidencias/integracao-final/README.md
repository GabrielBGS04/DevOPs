# Integração final da AF · relatório de execução

**Data** · 30/11/2026  
**Branch** · `af/final-integration`  
**Base** · `706a5512536434ddde9eddb6d1aeedfd0023a319`  
**Situação** · Integração implementada e validada por partes. O aceite Docker está bloqueado no host atual.

## Estado inicial e alterações

O checkout estava em `af/higor-rf03-rf04`, SHA `3eaa0ce`, com uma exclusão local preexistente de arquivo temporário do Word em `docs/entrega/`. `git fetch origin` e o histórico de primeira linha de `origin/main` confirmaram os merges **#1** (`eca4a87`), **#2** (`8a8eb32`) e **#3** (`706a551`). A `main` local avançou por fast-forward. A branch de integração partiu desse ponto e preservou a exclusão local.

As páginas 1 a 3 de `AF_Facens_v3.pdf` foram lidas integralmente. Os guias individuais, contratos e evidências históricas permaneceram disponíveis.

| Área | Arquivos e alterações |
| --- | --- |
| Implantação | [Compose](../../../../docker-compose.yml), [gateway](../../../../infra/gateway/default.conf), [bootstrap](../../../../infra/af/), `.gitattributes` e Dockerfiles. Provisionamento automático de credenciais, PostgreSQL, pgvector, modelos Ollama e modelo inicial de ML. |
| Core | Sessão do laboratório em `AfLabSessionController` e escopo de classificação em `ClassificarCompetenciasUseCase`. `HttpMlClientAdapter` força HTTP/1.1 para o FastAPI. `AfLabSessionTest` e `AfCompetenciaTest` cobrem permissões, vínculo e negociação HTTP. |
| Spring AI | `InstitutionalCorpus` e `VectorConfig` conferem IDs do corpus persistido e tentam indexar ao iniciar em perfil pgvector. A configuração anterior em memória continua disponível em execução nativa. Empacotamento atualizado para assets compartilhados. |
| Python | Worker preserva jobs e eventos em SQLite. O log de conexão omite a URL AMQP. O script de carga foi adaptado para o gateway e para diagnósticos nativos separados. |
| Interface | [Assets estáticos](../../../../src/main/resources/static/), navegação e sessão comuns, cadastro e história do Core, classificação, treinamento e orientação. Os assets são locais. Os seletores HTML usam a interface nativa da plataforma. |
| QA e documentação | [Scripts de verificação](../../../../scripts/af/), [README da AF](../../../../README.md), [histórico AC1/AC2](../../../../README-AC1-AC2.md), [ADR-007](../../../adr/ADR-007.md), requisitos, contratos, demonstração e guia isolado para Gabriel. |

O Nginx é a entrada planejada em `127.0.0.1:8088`. O Core modular mantém cadastros, histórico, bônus, jobs e metas. O Spring AI usa REST para contexto e Ollama, e JDBC para ações e vetores. O worker e o Core trocam eventos duráveis pelo RabbitMQ. O Compose conserva os serviços de IA B1, notificações e MQTT. PostgreSQL 15 usa um volume novo com bancos e papéis separados. A migração lógica do volume Alpine anterior está descrita no guia.

## Ambiente e comandos

- Windows 11 build 26100, 12 CPUs lógicas e 7,71 GiB de RAM visível ao runtime. Java 25.0.4.1 para builds Maven com alvo 17. Temurin 17.0.21.1 nos ensaios nativos, Maven 3.9.16, Python 3.12.14 e Chrome 154.0.8037.93.
- `docker version`, `docker info` e `docker compose version` falharam porque o executável Docker não estava disponível. A instalação padrão do Docker Desktop, seu serviço e um ambiente WSL utilizável também estavam ausentes.
- O YAML foi lido com PyYAML. Contém **14 serviços**, incluindo três inicializadores. Só o gateway publica uma porta. `bash -n` aprovou os dois scripts de bootstrap.
- A API pública do Docker Registry retornou HTTP 200 para os nove manifestos usados, incluindo PG15/pgvector, Ollama, Nginx, RabbitMQ e Mosquitto. A consulta verifica as tags, enquanto o build real e os health checks em contêiner dependem do outro host.
- Os oito diagramas Mermaid do README foram analisados e renderizados em Chrome. Quatro fluxogramas e quatro sequências.
- O gateway, tempos de build/download em Docker, health checks em execução, consumo da pilha completa e hardware mínimo ficam pendentes. O [guia de validação](../../VALIDACAO-GABRIEL.md) descreve a coleta.

```text
git status --short --branch
git fetch origin
git branch -avv
git log --first-parent --oneline origin/main
docker version
docker info
docker compose version
mvn -o -B -ntp clean verify
mvn -o -B -ntp -f services/spring-ai/pom.xml clean verify
python -m pytest services/ia/tests services/integracoes/tests scripts/b1/tests -q
# Em services/ml, com requirements-dev.txt:
python -m pytest -q
node services/spring-ai/scripts/test_ui.cjs
python services/spring-ai/scripts/test_lab.py --ollama CAMINHO_OLLAMA --models CAMINHO_MODELOS
python scripts/af/diagnostico_nativo.py --browser
```

O diagnóstico nativo usa JARs já compilados, Python com as dependências de ML, Node e Playwright no Windows. Para reproduzir, configure `PYTHONPATH` para as dependências, `AF_QA_JAVA` para o Java 17, `AF_PLAYWRIGHT` e `AF_CHROME_EXECUTABLE` quando necessários. Use `AF_QA_OUTPUT` para manter a evidência original e `AF_QA_TOMCAT_THREADS=64` para o ensaio ajustado. O modo navegador envia o Bearer ao Core no ensaio nativo da mesma forma prevista no gateway.

## Testes e evidências

[Contagens das suítes e contadores do JaCoCo](testes.json)

| Execução | Resultado |
| --- | --- |
| Core `clean verify` | **104 testes**, zero falhas. JaCoCo por classe aprovou os limites originais de 100% de linhas, branches e instruções. |
| Spring AI `clean verify` | **14 testes**, zero falhas. |
| Python B1 | **19 testes** aprovados, incluindo as suítes de notificação e MQTT. |
| Python ML | **8 testes** aprovados. Sete avisos de depreciação e otimização de dependências. |
| Interface nativa | Início, login inválido e válido, cadastros, histórico, bônus, ranking, classificação real, solicitação e detalhe de job, repetição idempotente e logout em Chrome. [Resultado](interface-nativa.json) |
| Orientação no navegador | Oito chamadas controladas em Chrome a 1.280 e 390 px. Teclado, validação, carregamento, fonte, sucesso, retentativa com a mesma chave, recusa, vazio e 503. |
| Sessão e inferência nativas | Core e FastAPI retornaram `200` com `competencias-v1`, Java avançado e confiança 0,898. Troca de titular retornou `403`. [Resultado](rf02-nativo.jsonl) |
| RAG e agente nativos | Ollama 0.40.19, `qwen2.5:3b` e `bge-m3`. Recomendação fundamentada, fonte validada, tool calling, persistência H2 após reinícios, retomada idempotente, contexto insuficiente e indisponibilidade. BGE-M3 reportou 1.024 dimensões. [Resultado](rag-agente-nativo.jsonl) |

O scanner estático apontou oito ocorrências nas páginas, incluindo dois seletores nativos sem decisão no manifesto da ferramenta, botões conectados por JavaScript externo e uma regra de resize no CSS. As interações essenciais e o estilo efetivo do campo de orientação foram exercitados pelo navegador.

### Interfaces da aplicação

As capturas foram feitas no Core e FastAPI nativos com dados do laboratório.

[Início e gestão no desktop](telas/inicio-nativo-desktop.png) · [Classificação e treinamento no celular](telas/ml-nativo-mobile.png)

## RNF01 · diagnóstico e medições

Em todos os ensaios de carga da tabela foram usados **300 usuários simultâneos e 900 requisições**. As medições nativas usam quatro workers Uvicorn, backlog 1.024 e uma thread BLAS por processo. O relógio mede também as requisições com erro. A versão de inferência nas rodadas novas foi `competencias-v1`.

| Cenário | Duração | Reqs/s | p50 ms | p95 ms | p99 ms | Erros |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| [Baseline histórica ML direta](../../gabriel/evidencias/rnf01-antes.json) | 16,968 s | 53,04 | 3.684,28 | 10.242,40 | 12.251,46 | 0 |
| Vetorização histórica relatada na especificação da integração | — | — | — | ~10.370 | — | — |
| [Quatro workers históricos ML direta](../../gabriel/evidencias/rnf01-load-test.json) | 18,576 s | 48,45 | 2.967,98 | 9.600,96 | 11.638,53 | 7 |
| [FastAPI nativo, gerador histórico](rnf01-nativo-ml-gerador-historico.json) | 6,057 s | 148,59 | 1.059,96 | 4.836,80 | 5.375,44 | 0 |
| [Mesmo FastAPI, gerador por conexão](rnf01-nativo-ml.json) | 0,237 s | 3.796,61 | 50,07 | 140,04 | 181,71 | 0 |
| [Core nativo, Tomcat com 200 threads](rnf01-nativo-core.json) | 2,076 s | 433,56 | 215,23 | 664,35 | 1.883,73 | 39 |
| [Core nativo, 64 threads](rnf01-nativo-core-64.json) | 0,885 s | 1.017,41 | 250,33 | 415,87 | 508,61 | 0 |
| [Core nativo, 64 threads, repetição](rnf01-nativo-core-64-repeticao.json) | 0,719 s | 1.251,26 | 158,21 | 387,41 | 658,55 | 0 |
| [Verificação final, 64 threads](rnf01-nativo-core-64-verificacao.json) | 1,691 s | 532,28 | 417,58 | 789,44 | 1.019,29 | 1 |
| [Repetição final, 64 threads](rnf01-nativo-core-64-verificacao-repeticao.json) | 0,931 s | 966,73 | 206,37 | 501,36 | 637,62 | 0 |

A diferença com o FastAPI idêntico mostra que a metodologia do gerador tem impacto material. O gerador atualizado usa uma barreira para iniciar usuários e uma conexão HTTP reutilizada por usuário. Durante o ensaio inicial, o Core tentou negociar h2c com o Uvicorn, que rejeitou o upgrade. O caso falhou em teste de contrato antes da correção. O adapter agora usa HTTP/1.1 e mantém o orçamento de 1,5 s. O ajuste de 64 threads reduziu os timeouts nas rodadas nativas e foi aplicado no Compose. A última verificação ainda teve um HTTP 504 em uma das rodadas. **RNF01 segue BLOCKED no gateway**. Nenhuma linha da tabela é ensaio definitivo via Compose.

## RNF02 · aceitação e recuperação

- Com despacho desligado no ensaio nativo, o navegador recebeu o aceite do job, consultou `QUEUED`, abriu detalhe e repetiu a mesma chave sem criar outro job.
- As suítes do Core exercitaram outbox, inbox, confirmação, correlação e deduplicação. O pytest exercitou o processamento e publicação de estados pelo worker. A pilha integrada ainda precisa demonstrar as duas falhas reais.
- [Validador de integração](../../../../scripts/af/validar_gateway.py) e [roteiro](../../VALIDACAO-GABRIEL.md#cenários-rnf02) instruem a parar ML/worker e, em cenário separado, RabbitMQ. O ensaio confere `202`, outbox pendente com o broker parado, retomada, versão ativa, unicidade do job e um único artefato novo por solicitação.
- O cenário de interrupção exatamente entre a troca do ponteiro ativo e a confirmação do job SQLite segue sem comprovação. A entrega do broker é pelo menos uma vez e as deduplicações existentes se aplicam ao recebimento e aos estados.

## Resultado por gate

| Gate | Status | Evidência ou pendência |
| --- | --- | --- |
| 01 · Docker Engine | **BLOCKED** | CLI e engine indisponíveis. |
| 02 · Compose completo | **PARTIAL** | YAML, dependências, serviços e manifestos verificados. Build e execução pendentes. |
| 03 · PostgreSQL e pgvector | **BLOCKED** | Provisionamento e perfil implementados. Inicialização, dimensões na tabela e reinício pendentes. |
| 04 · Ollama e Spring AI | **PARTIAL** | Modelos e fluxos reais no host. Pull automático, indexação pgvector e consumo da pilha pendentes. |
| 05 · RabbitMQ e ML | **PARTIAL** | Inferência real e testes de worker aprovados. Broker e troca de versão integrada pendentes. |
| 06 · Gateway | **BLOCKED** | Regras Nginx configuradas. Validação em runtime e fluxo completo pendentes. |
| 07 · Autenticação | **PARTIAL** | Emissão, escopos, cookie, gestão e vínculo verificados no Core. Encaminhamento e bloqueios no Nginx pendentes. |
| 08 · Front-end | **PASS** | Navegação e fluxos nativos exercitados no desktop e mobile. Implantação acompanhada no gate 06. |
| 09 · RNF01 | **BLOCKED** | Diagnóstico nativo registrado. Ensaio definitivo pelo gateway pendente. |
| 10 · RNF02 | **BLOCKED** | Evidência nativa de aceite e suítes. Interrupções reais e retomada pelo gateway pendentes. |
| 11 · Regressão | **PARTIAL** | Testes existentes, navegador e E2E nativos aprovados. E2E Docker pendente. |
| 12 · Um comando | **BLOCKED** | `docker compose up --build` em projeto isolado pendente. |
| 13 · Documentação | **PASS** | README, histórico AC1/AC2, C4, sequências, ADR, ASRs e reprodução documentados. |

## Matriz final de aceite

| Item | Status | Evidência ou condição de fechamento |
| --- | --- | --- |
| RF01 | **PARTIAL** | Cadastros, consulta, bônus e ranking no Core e navegador. Verificação pelo gateway pendente. |
| RF02 | **PARTIAL** | Inferência real e versão no ambiente nativo. Gateway pendente. |
| RF03 | **PARTIAL** | Recomendação real e fonte válida. Índice persistente em pgvector pendente. |
| RF04 | **PARTIAL** | Tool calling, decisão e retomada nativos. Recusa, expiração e titularidade cobertas nas suítes. Persistência integrada pendente. |
| RF05 | **PARTIAL** | Pedido, consulta, deduplicação e worker verificados por partes. Processamento integrado pendente. |
| RNF01 | **BLOCKED** | Baseline histórica fora da meta. Sem medição definitiva pelo gateway. |
| RNF02 | **BLOCKED** | Sem ensaio real de parada e retomada do broker e do ML no Compose. |
| RNF03 | **PARTIAL** | Escopos, titularidade, assinatura e HMAC verificados no Core e IA. Fronteira Nginx pendente. |
| RNF04 | **PARTIAL** | Core respondeu durante parada nativa do Ollama e Spring AI. Independência no Compose pendente. |
| RNF05 | **BLOCKED** | Tempo, RAM, armazenamento total e operação integrada aguardam Docker. |
| Spring Boot | **PASS** | Compilação, testes, cobertura e execução nativa. |
| Spring AI | **PASS** | Compilação, testes e Ollama real em perfil nativo. Perfil pgvector avaliado à parte. |
| FastAPI | **PASS** | Inferência real, contratos e suítes Python. |
| RabbitMQ | **BLOCKED** | Topologia e configurações presentes. Execução real pendente. |
| API Gateway | **BLOCKED** | Configuração presente. Execução real pendente. |
| PostgreSQL | **BLOCKED** | Bootstrap presente. Execução real pendente. |
| pgvector | **BLOCKED** | Tabela e perfil presentes. Consulta e persistência reais pendentes. |
| Front-end | **PASS** | Teste de contrato de navegador e telas nativas. |
| Autenticação compartilhada | **PARTIAL** | Sessão e controles no Core. Tradução do cookie no gateway pendente. |
| Docker em um comando | **BLOCKED** | Primeira inicialização e reinício pendentes. |
| Arquitetura C4 | **PASS** | Níveis 1 a 3, implantação e renderização Mermaid. |
| Arquitetura hexagonal | **PASS** | Casos de uso, portas e adaptadores documentados e exercitados nos contratos. |
| ADR | **PASS** | Três alternativas, decisão e consequências registradas. |
| ASRs | **PASS** | RNF01, RNF02 e RNF03 mapeados a decisões verificáveis. |
| Testes automatizados | **PASS** | Suítes Java e Python, navegador e cobertura executados. |
| Evidências | **PARTIAL** | Resultados nativos e históricos registrados. Evidências de Docker e falhas distribuídas pendentes. |
| Autoria e histórico Git | **PASS** | Branch solicitada, histórico existente preservado e alterações locais sem publicação. |

## Encerramento

O ensaio de RAG fechou as portas temporárias 63673–63675. A verificação final nativa fechou 49265–49266. Os processos do navegador foram encerrados pelos scripts. O arquivo de relatório e o checkout permanecem disponíveis para revisão. [Demonstração preliminar](../../apresentacao/DEMONSTRACAO.md) · [Procedimento no computador do Gabriel](../../VALIDACAO-GABRIEL.md)
