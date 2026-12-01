# SkillPath AI

Plataforma acadêmica de formação corporativa para a Avaliação Final de DevOps e QA da FACENS, em **1º de dezembro de 2026**. Colaboradores avaliam competências, consultam recomendações de estudo com fontes e decidem se autorizam o registro de metas. A equipe acompanha treinamentos dos modelos sem interromper os cadastros.

[Execução](#executar-o-laboratório) · [C4](#arquitetura-c4) · [Fluxos](#fluxos-de-integração) · [Demonstração](docs/af/apresentacao/DEMONSTRACAO.md) · [Evidências](docs/af/evidencias/integracao-final/README.md) · [AC1 e AC2](README-AC1-AC2.md)

| Integrante | RA | Entrega |
| --- | --- | --- |
| Gabriel Baldi | A preencher | RF02 · Classificação de competências. RF05 · Acompanhamento de treinamentos. |
| Higor Aranda | A preencher | RF03 · Recomendações RAG. RF04 · Agente orientador com autorização humana. |
| Equipe | — | RF01 · Evolução dos cadastros existentes, fundação, integração e documentação. |

## Executar o laboratório

Com Docker Engine em modo Linux, plugin Compose v2 e acesso ao Docker Hub, Maven Central, PyPI e ao registro do Ollama, execute na raiz:

```sh
docker compose up --build
```

Acesse [SkillPath AI no gateway](http://127.0.0.1:8088). O Compose provisiona os bancos, as credenciais, as contas sintéticas, o catálogo, o modelo ML inicial e os modelos Ollama. Na primeira execução, o download dos dois modelos Ollama é a etapa de maior volume. Os artefatos locais dos modelos somaram aproximadamente 3,09 GB. A orientação pode ficar temporariamente indisponível enquanto o download e a indexação terminam.

As contas `ana` e `bia` usam senhas independentes geradas na inicialização. A conta `ana` também opera os cadastros e fluxos legados. Consulte a senha **de login** no terminal local e use-a na página inicial:

```sh
docker compose exec -T app cat /run/af/af.lab.ana-password
```

A sessão expira em uma hora. A página usa cookie HttpOnly e o gateway entrega o JWT aos serviços. Use somente registros fictícios neste laboratório em HTTP e loopback. Ao terminar, execute `docker compose down` para encerrar os serviços e preservar seus volumes. Consulte o [ensaio isolado e o procedimento para dados do Compose antigo](docs/af/VALIDACAO-GABRIEL.md).

## Situação-problema e requisitos

O Estudo de Caso 1 de `AF_Facens_v3.pdf`, páginas 1 a 3, descreve uma equipe pequena que precisa preservar o custo operacional e permitir que a IA evolua separadamente. A proposta mantém cadastros e gamificação no Core, integra inferência em Python, orientação com Spring AI e treinamento assíncrono com RabbitMQ.

| ID | Requisito | Implementação |
| --- | --- | --- |
| RF01 | Cadastrar e consultar colaboradores e cursos | Core, PostgreSQL e telas de gestão. |
| RF02 | Classificar competências com ML | Core valida o escopo e o aluno. FastAPI infere níveis, confiança e versão do modelo. |
| RF03 | Recomendar cursos com RAG | Spring AI busca trechos do corpus, filtra pelo catálogo elegível e retorna fontes. |
| RF04 | Orientar e acompanhar com autorização | Ferramenta de leitura com contexto reduzido. Proposta persistida e decisão explícita antes de registrar meta. |
| RF05 | Acompanhar treinamentos | Solicitação persistida, worker assíncrono e consulta de estados, versão ou falha. |
| RNF01 | Responder a 95% das consultas em até 2 s, com 300 usuários simultâneos | Orçamento de 1,5 s no Core→ML. Evidência integrada pendente. |
| RNF02 | Aceitar treinamento com ML indisponível | O Core grava job e outbox em transação. O worker retoma pelo RabbitMQ e pelo SQLite. |
| RNF03 | Proteger dados e controlar ferramentas | JWT com escopos e vínculo, segregação de segredos, controle de titularidade e efeito técnico assinado. |
| RNF04 | Evoluir IA sem comprometer cadastro e consulta | Executáveis separados e nenhum requisito de prontidão de ML ou IA para o Core iniciar. |
| RNF05 | Manter custo e operação compatíveis com a equipe | Um host local, um PostgreSQL com dois bancos e modelos locais. Consumo da pilha pendente de medição. |

O histórico da AC1 e da AC2 inclui conclusão com bônus, ranking, notificação por outbox, MQTT, automação Jenkins e observabilidade. A AF acrescenta avaliação com um modelo treinado e versionado, treinamento assíncrono acompanhado pelo usuário, recuperação vetorial e um agente com autorização humana. [Histórico AC1 e AC2](README-AC1-AC2.md) · [Contratos AF](docs/af/CONTRACTS.md)

## Tecnologias e decisão arquitetural

| Tecnologia | Papel |
| --- | --- |
| Java 17, Spring Boot, Hibernate e Maven | Core de negócio, consultas e transações dos alunos, cursos, metas e jobs. |
| Spring AI e Ollama | Busca vetorial e tool calling. `bge-m3` produz vetores com 1.024 dimensões e `qwen2.5:3b` gera respostas e chamadas de ferramenta. |
| Python 3.12, FastAPI, scikit-learn, Joblib e SQLite | Inferência de regressão logística, treinamento, artefatos versionados e estado persistente do worker. FastAPI e SQLite também integram o B1. |
| PostgreSQL 15 e pgvector | Core em `devops_db`. Ações e corpus em `skillpath_ai`, esquema `rag`, com tabela vetorial e índice HNSW cosseno. |
| Nginx, RabbitMQ e Mosquitto | Entrada REST, fila durável de treinamento e integração MQTT do B1. |
| Compose, JUnit, JaCoCo, pytest e Playwright | Execução local, regressão Java/Python e ensaios de navegador. |

O monólito modular híbrido mantém transações de cadastro e conclusão locais e preserva as regras da AC1 e da AC2. As cargas de inferência, treinamento e RAG têm executáveis próprios e podem evoluir em ritmos diferentes. O [ADR-007](docs/adr/ADR-007.md) compara as alternativas e registra os custos de coordenação e operação.

## Arquitetura C4

### Nível 1 · Contexto

```mermaid
flowchart LR
  P["Colaborador sintético<br/>Avalia competências e decide sobre metas"]
  G["Operador acadêmico<br/>Gerencia cadastros e demonstra os fluxos"]
  D["Dispositivo de laboratório<br/>Envia conclusão de curso"]
  S["SkillPath AI<br/>Sistema de formação corporativa"]
  P -->|"Usa no navegador"| S
  G -->|"Usa no navegador"| S
  D -->|"Envia eventos MQTT na rede de laboratório"| S
```

### Nível 2 · Contêineres

```mermaid
flowchart LR
  U["Pessoa · Navegador"]
  subgraph H["Host avaliador · projeto Docker Compose"]
    GW["Gateway · Nginx"]
    APP["Core · Spring Boot<br/>Sites estáticos, negócio e jobs"]
    AI["Orientação · Spring AI"]
    OL["Ollama · chat e embeddings"]
    DB[("PostgreSQL 15 + pgvector<br/>devops_db e skillpath_ai")]
    Q["RabbitMQ · exchanges, filas e DLQs"]
    ML["Inferência · FastAPI"]
    W["Treinamento · Worker Python"]
    A[("Artefatos Joblib<br/>Volume compartilhado")]
    SQ[("SQLite do worker")]
    B["IA B1 · FastAPI"]
    I["Integrações B1 · FastAPI"]
    M["Mosquitto · broker MQTT"]
    X[("SQLite de integrações")]
    U -->|"HTTP loopback :8088"| GW
    GW -->|"REST, HTML e sessão"| APP
    GW -->|"REST de orientação"| AI
    APP -->|"JDBC · papel Core"| DB
    AI -->|"JDBC · papel IA, esquema rag"| DB
    AI -->|"REST de contexto e efeito assinado"| APP
    AI -->|"REST de chat e embeddings"| OL
    APP -->|"REST técnico de classificação"| ML
    APP <-->|"AMQP · solicitação e status"| Q
    Q <-->|"AMQP · consumo e atualização"| W
    ML -->|"Lê a versão ativa"| A
    W -->|"Treina e publica"| A
    W -->|"Inbox e outbox"| SQ
    APP -->|"REST · recomendações e assistente B1"| B
    APP -->|"REST · notificações"| I
    I -->|"REST · conclusão IoT"| APP
    I <-->|"MQTT"| M
    I -->|"Spool e notificações"| X
  end
```

### Nível 3 · Componentes

```mermaid
flowchart TB
  subgraph APP["Core Spring Boot"]
    AUTH["AfAuthService e sessão de laboratório"]
    CC["CompetenciaController"]
    UC["ClassificarCompetenciasUseCase"]
    CL["HttpMlClientAdapter"]
    TC["TreinamentoController"]
    TS["TreinamentoService"]
    SCH["TrainingSyncScheduler"]
    BROKER["RabbitMqTrainingAdapter"]
    CTX["AfIaController e AfIaService"]
    DOMAIN["Alunos, cursos, conclusão, metas, bônus e ranking"]
    STORE["Repositórios JPA, jobs, outbox e inbox"]
    CC --> AUTH
    CC --> UC --> CL
    TC --> AUTH
    TC --> TS --> STORE
    SCH --> TS
    SCH --> BROKER
    CTX --> AUTH
    CTX --> DOMAIN --> STORE
  end
  subgraph AI["Spring AI · Higor"]
    AC["AfController e AfIdentity"]
    MOD["ModelService e ferramenta de leitura"]
    RAG["InstitutionalCorpus e PgVectorStore"]
    AS["ActionService"]
    CLI["CoreClient"]
    AC --> CLI
    AC --> MOD --> RAG
    AC --> AS --> CLI
  end
  subgraph PY["Serviços Python · Gabriel"]
    API["FastAPI de inferência"]
    P["Pipeline de treinamento e ModelRegistry"]
    WK["TrainingProcessor"]
    WS["WorkerStore"]
    API --> P
    WK --> P
    WK --> WS
  end
  CL --> API
  CLI --> CTX
  BROKER -. "AMQP via RabbitMQ" .-> WK
```

### Implantação Docker

```mermaid
flowchart LR
  USER["Navegador no host"] -->|"127.0.0.1:8088"| N["gateway"]
  subgraph DOCKER["Projeto Compose · volumes privados e rede de serviços"]
    N --> C["app"]
    N --> S["spring-ai"]
    P["credentials · inicializador isolado"] --> V1[("Volumes privados por serviço")]
    V1 --> DB["db"]
    V1 --> C
    V1 --> S
    V1 --> R["rabbitmq"]
    V1 --> L["ml"]
    V1 --> W["ml-worker"]
    C --> DB
    C --> R
    C --> L
    W --> R
    S --> DB
    DB --> VP[("PostgreSQL")]
    R --> VR[("RabbitMQ")]
    O["ollama"] --> VO[("Modelos Ollama")]
    S --> O
    O --> OI["ollama-init"]
    OI --> S
    MI["ml-init · treinamento inicial isolado"] --> VM[("Modelos ML")]
    L --> VM
    W --> VM
    W --> VS[("SQLite worker")]
    C --> IA["ia"]
    C --> I["integracoes"]
    I --> M["mqtt"]
    I --> VI[("Integrações SQLite")]
    M --> VQ[("Mosquitto")]
  end
```

## Gateway e arquitetura hexagonal

| Rota | Destino |
| --- | --- |
| Páginas, assets e APIs legadas | Core. APIs de gestão exigem o escopo de operador no gateway. |
| `/api/af/sessao`, `/api/af/sessao/sair` | Core. Emissão, consulta e encerramento da sessão. |
| `/api/af/competencias/classificar`, `/api/af/treinamentos[/{id}]` | Core. |
| `/api/af/recomendacoes`, `/api/af/agente/...`, `/api/af/fontes/...` | Spring AI. |
| `/internal` e subcaminhos | Bloqueados no gateway. |

O gateway define `X-Request-Id` e encaminha `Authorization` e `Idempotency-Key`. Ele descarta os cabeçalhos técnicos de aprovação antes de encaminhar as requisições do navegador.

No RF02, `CompetenciaController` adapta HTTP para `ClassificarCompetenciasUseCase`, que acessa ML por `MlClientPort`. O adaptador HTTP configura conexão, timeout e contrato de resposta. No RF05, `TrainingBrokerPort` separa a sincronização do adapter AMQP. Na orientação, `CorePort` e `VectorStore` delimitam contexto, efeito e recuperação vetorial. Domínio e persistência de negócio permanecem no Core.

## Fluxos de integração

REST atende interações que precisam de resposta imediata, como cadastro, classificação, RAG, consulta de status e decisão. RabbitMQ desacopla a aceitação do treinamento da disponibilidade do worker e do tempo de processamento. O ID de correlação liga eventos, job e consulta.

### Classificação · RF02

```mermaid
sequenceDiagram
  participant U as Navegador
  participant G as Nginx
  participant C as Core
  participant M as FastAPI
  U->>G: POST competências
  G->>C: Sessão e X-Request-Id
  C->>C: Valida escopo, aluno e dados
  C->>M: POST interno autenticado
  M->>M: Infere com a versão ativa
  M-->>C: Modelo, níveis e confiança
  C-->>G: HTTP 200
  G-->>U: Classificações
```

### Treinamento · RF05

```mermaid
sequenceDiagram
  participant U as Navegador
  participant C as Core via gateway
  participant D as PostgreSQL
  participant Q as RabbitMQ
  participant W as Worker Python
  U->>C: POST treinamento e Idempotency-Key
  C->>D: Grava job QUEUED e outbox
  C-->>U: HTTP 202 e Location
  C->>Q: Publica solicitação persistente
  Q-->>C: Confirma publicação
  Q->>W: Entrega solicitação
  W->>W: Persiste inbox e confirma consumo
  W->>W: Treina e atualiza o ponteiro ativo
  W->>Q: Eventos de status
  Q->>C: Entrega atualizações
  C->>D: Grava inbox e nova revisão do job
  U->>C: GET treinamento
  C-->>U: Estado e versão do modelo
```

### Recuperação aumentada · RF03

```mermaid
sequenceDiagram
  participant U as Navegador
  participant S as Spring AI via gateway
  participant C as Core
  participant O as Ollama
  participant V as pgvector
  U->>S: POST objetivo de estudo
  S->>C: Consulta contexto elegível
  S->>O: Gera embedding BGE-M3
  S->>V: Busca trechos do corpus
  S->>O: Solicita recomendação com contexto
  S->>S: Valida curso e referências recuperadas
  S-->>U: Cursos com fontes ou contexto insuficiente
```

### Agente orientador · RF04

```mermaid
sequenceDiagram
  participant U as Navegador
  participant S as Spring AI via gateway
  participant C as Core
  participant O as Ollama
  U->>S: POST planejar
  S->>C: Consulta dados mínimos do aluno
  S->>O: Solicita chamada de ferramenta
  O-->>S: Sugestão de ferramenta de leitura
  S->>S: Valida chamada e persiste proposta
  S-->>U: Efeito, versão e expiração
  U->>S: Autoriza ou recusa com chave de idempotência
  alt Autorização válida
    S->>C: Efeito assinado vinculado à proposta
    C->>C: Persiste a meta com ID de ação único
    C-->>S: ID da meta
    S-->>U: EXECUTADA
  else Recusa
    S-->>U: RECUSADA
  end
```

## Três ASRs

| ASR | Influência e verificação |
| --- | --- |
| RNF01 · Desempenho | REST com cliente HTTP reutilizado, inferência aquecida e sem fila assíncrona no caminho da classificação. Teste pelo gateway inclui latência de ponta a ponta, requisições com erro e 300 usuários. |
| RNF02 · Resiliência | O Core responde após job e outbox serem gravados, antes de publicar. Filas duráveis, confirms, inbox e chave de idempotência dão suporte à retomada. O teste interrompe ML e depois o broker. |
| RNF03 · Segurança | JWT com algoritmo, emissor, audiência, escopo, expiração e titular. O agente recebe somente o contexto autorizado e o efeito passa por aprovação humana, credencial interna e HMAC dedicado. O teste troca de titular e tenta aprovar fora do vínculo. |

## Estrutura do repositório

```text
src/main/java/                   Core modular e adaptadores AF
src/main/resources/static/       Início, cadastros, ML e orientação
services/spring-ai/              RAG, ações, corpus e Spring AI
services/ml/                     Inferência, worker, testes e carga
services/ia/                     Assistente e recomendações do B1
services/integracoes/            Notificações e ponte MQTT do B1
infra/af/                        Credenciais e bootstrap PostgreSQL
infra/gateway/                   Rotas, sessão e fronteira do Nginx
scripts/af/                      Verificação da interface e da integração
docs/af/                         Contratos, demonstração e evidências
```

## Demonstração e testes

1. Entre como `ana` e cadastre colaborador e curso sintéticos. Consulte o histórico e o ranking.
2. Classifique JAVA 84, DOCKER 42 e SQL 68. Confira a versão do modelo e a confiança.
3. Em Orientação, use **Estruturar testes automatizados de regressão com JUnit**. Abra uma fonte e proponha um plano. Autorize uma meta e consulte a mesma decisão.
4. Solicite treinamento do dataset acadêmico versão 2. Abra o detalhe e acompanhe o estado.
5. Consulte os ensaios de falha de ML e RabbitMQ no [roteiro de validação](docs/af/VALIDACAO-GABRIEL.md).

| Verificação | Resultado local |
| --- | --- |
| Maven `clean verify` do Core | 104 testes aprovados. Gate JaCoCo por classe aprovado com 100% de linhas, branches e instruções. |
| Maven `clean verify` do Spring AI | 14 testes aprovados. |
| pytest do B1 e ML | 19 testes B1 e 8 testes ML aprovados. |
| Playwright | Início, sessão, cadastros, classificação e treinamento em Chrome a 1.280 e 390 px. Orientação testada separadamente com respostas controladas em cenários de interface. |
| Ensaios nativos | RF02 com FastAPI real. RAG, fonte, tool calling, aprovação e retomada após reinício com Ollama real e H2. |
| Compose e resiliência integrada | Bloqueados neste host, onde Docker Engine e CLI estão indisponíveis. |

[Resultados, imagens e matriz de aceite](docs/af/evidencias/integracao-final/README.md) · [Roteiro técnico](docs/af/apresentacao/DEMONSTRACAO.md)

## Limitações e conclusão

A pilha nativa verifica os fluxos de aplicação e os testes de contrato. Com 64 threads do Tomcat, quatro rodadas nativas de 900 consultas com 300 usuários tiveram p95 entre 387 e 790 ms. Três rodadas terminaram sem erros e uma registrou um HTTP 504. O aceite da implantação depende da inicialização limpa do Compose, dos cenários com RabbitMQ, do pgvector com BGE-M3 e da medição pelo gateway.

O Core modular preserva as transações acadêmicas e permite ajustar os executáveis de IA pela carga de cada um. Os custos de infraestrutura e a recuperação distribuída devem ser demonstrados na mesma pilha usada na avaliação.

[PR #1 · Fundação](https://github.com/GabrielBGS04/DevOPs/pull/1) · [PR #2 · RF02 e RF05](https://github.com/GabrielBGS04/DevOPs/pull/2) · [PR #3 · RF03 e RF04](https://github.com/GabrielBGS04/DevOPs/pull/3)
