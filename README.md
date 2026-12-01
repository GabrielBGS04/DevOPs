# SkillPath AI

Plataforma acadêmica de formação corporativa apresentada na Avaliação Final de DevOps e QA da FACENS, em **1º de dezembro de 2026**. Colaboradores avaliam competências, recebem recomendações de estudo com fontes e decidem se autorizam o registro de metas. O treinamento de novos modelos pode ser acompanhado sem interromper o cadastro e a consulta.

[C4 de contêineres](#nível-2--contêineres) · [Execução Docker](#executar-o-laboratório) · [Evidências](#evidências) · [Histórico AC1 e AC2](README-AC1-AC2.md)

## Equipe

| Nome completo | RA | Responsabilidade |
| --- | --- | --- |
| Gabriel Baldi Gomes dos Santos | 235452 | RF02 · Classificação de competências. RF05 · Acompanhamento de treinamentos. Validação Docker prevista no roteiro de integração. |
| Higor Bertinotti Aranda | 235332 | RF03 · Recomendações RAG. RF04 · Agente com autorização humana. Preparação inicial da integração final. |
| Equipe | — | RF01 · Evolução de cadastros, fundação, integração e documentação. |

## Sumário

- [Situação-problema](#situação-problema) · [Objetivos](#objetivos) · [Requisitos funcionais](#requisitos-funcionais) · [Requisitos não funcionais](#requisitos-não-funcionais)
- [Divisão de responsabilidades](#divisão-de-responsabilidades) · [Evolução da AC1 e AC2 para a AF](#evolução-da-ac1-e-ac2-para-a-af)
- [Arquitetura C4](#arquitetura-c4) · [Serviços e módulos](#serviços-e-módulos-implementados) · [Arquitetura híbrida e microsserviços](#arquitetura-híbrida-e-microsserviços)
- [API Gateway](#api-gateway) · [Arquitetura hexagonal](#arquitetura-hexagonal) · [Comunicação síncrona e assíncrona](#comunicação-síncrona-e-assíncrona) · [Fluxos de integração](#fluxos-de-integração)
- [Três ASRs](#três-asrs) · [ADRs](#adrs) · [Tecnologias](#tecnologias) · [Estrutura do repositório](#estrutura-do-repositório)
- [Execução Docker](#executar-o-laboratório) · [Demonstração funcional](#demonstração-funcional) · [Testes e QA](#testes-e-qa) · [Evidências](#evidências)
- [Limitações](#limitações) · [Considerações finais](#considerações-finais) · [Referências](#referências) · [Pull Requests e contribuições](#pull-requests-e-contribuições)

## Situação-problema

O Estudo de Caso 1 de `AF_Facens_v3.pdf` descreve uma empresa de educação corporativa com equipe técnica reduzida. A plataforma deve apoiar a formação com avaliação de competências, recomendações personalizadas e acompanhamento. A equipe precisa acomodar crescimento e mudanças nos componentes de IA enquanto mantém os cadastros disponíveis e a operação compatível com o laboratório.

## Objetivos

- Preservar cadastros, conclusão, histórico e gamificação no Core.
- Entregar classificação imediata com versão do modelo, recomendações verificáveis e orientação sujeita à decisão do usuário.
- Aceitar treinamentos sem depender da disponibilidade do ML e expor o progresso por consulta.
- Manter uma entrada local e serviços especializados com contratos explícitos e ciclos de evolução independentes.

## Requisitos funcionais

| ID | Requisito | Implementação |
| --- | --- | --- |
| RF01 | Cadastrar e consultar colaboradores e cursos | Core, telas de gestão e banco `devops_db`. |
| RF02 | Classificar o nível de competência com ML | Core valida aluno e escopo. FastAPI retorna níveis, confiança e versão. |
| RF03 | Recomendar cursos a partir de documentos institucionais | Spring AI consulta o corpus vetorial e valida cursos e referências. |
| RF04 | Coordenar orientação e acompanhamento com autorização | Ferramenta de leitura, proposta persistida e decisão explícita antes da meta. |
| RF05 | Acompanhar solicitações de treinamento | Job consultável por titular, worker e eventos com estado, versão ou falha. |

## Requisitos não funcionais

| ID | Requisito |
| --- | --- |
| RNF01 | Responder a 95% das consultas de classificação em até 2 s com 300 usuários simultâneos. |
| RNF02 | Aceitar solicitações de treinamento com o serviço de ML temporariamente indisponível. |
| RNF03 | Proteger dados pessoais e controlar o acesso dos agentes a informações e ferramentas. |
| RNF04 | Evoluir os componentes de IA preservando cadastro e consulta. |
| RNF05 | Manter infraestrutura e operação compatíveis com uma equipe técnica reduzida. |

## Divisão de responsabilidades

| Área | Código e documentação |
| --- | --- |
| Gabriel · RF02/RF05 | [Competência no Core](src/main/java/com/example/devops/af/competencia), [treinamento no Core](src/main/java/com/example/devops/af/treinamento), [ML Python](services/ml), [interface](src/main/resources/static/ml.html) e [entrega individual](docs/af/gabriel/README.md). |
| Higor · RF03/RF04 | [Spring AI](services/spring-ai), [contexto e metas no Core](src/main/java/com/example/devops/af/ia), [interface](src/main/resources/static/af/ia) e [entrega individual](docs/af/higor/README.md). |
| Equipe · RF01 e integração | [Core](src/main/java/com/example/devops), [Compose](docker-compose.yml), [gateway](infra/gateway/default.conf) e [contratos AF](docs/af/CONTRACTS.md). |

## Evolução da AC1 e AC2 para a AF

O laboratório anterior já incluía cadastro, conclusão com bônus, ranking, assistente, notificações por outbox e ingestão MQTT. Jenkins, Prometheus e Grafana documentam a automação e a observabilidade do B1. A AF reaproveita o Core e as integrações legadas, acrescenta inferência e treinamento versionados, recuperação vetorial e registro de metas com autorização humana. O gateway unifica o acesso à interface servida pelo Core. A versão Vue e os ensaios originais permanecem no histórico. [README AC1/AC2](README-AC1-AC2.md) · [Decisões B1](docs/arquitetura/README.md) · [Baseline AF](docs/af/BASELINE.md)

## Arquitetura C4

As vistas estruturais aprofundam o mesmo sistema do contexto ao código. O diagrama de implantação mostra o limite físico do laboratório e as dependências de inicialização. As sequências mostram o comportamento ao longo do tempo. [Modelo C4 e notação](https://c4model.com/diagrams/notation)

### Nível 1 · Contexto

**Escopo.** SkillPath AI no laboratório acadêmico. O dispositivo representa um publicador MQTT com acesso à rede do laboratório. O registro de modelos Ollama apoia o provisionamento quando os modelos ainda precisam ser baixados.

```mermaid
flowchart TB
  U["Pessoa · Colaborador<br/>Avalia competências e decide sobre metas"]:::person
  G["Pessoa · Operador acadêmico<br/>Gerencia cadastros e opera a demonstração"]:::person
  D["Sistema externo · Dispositivo de laboratório<br/>Publica uma conclusão de curso"]:::external
  subgraph B["Fronteira do sistema"]
    S["Sistema · SkillPath AI<br/>Formação, classificação e orientação"]:::system
  end
  R["Sistema externo · Registro Ollama<br/>Distribui modelos de geração e embeddings"]:::external
  U -->|"HTTP no navegador · avalia, consulta e decide"| S
  G -->|"HTTP no navegador · cadastra e consulta"| S
  D -->|"MQTT · envia evento de conclusão"| S
  S -->|"HTTPS · baixa modelos ausentes na inicialização"| R
  classDef person fill:#dcfce7,stroke:#15803d,color:#14532d
  classDef system fill:#dbeafe,stroke:#1e40af,color:#172554,stroke-width:2px
  classDef external fill:#e2e8f0,stroke:#475569,color:#0f172a
```

**Legenda.** verde = pessoa ou cliente · azul escuro = sistema · cinza = sistema externo. As setas indicam a direção da interação ou dependência rotulada.

### Nível 2 · Contêineres

**Escopo.** Aplicações, brokers e armazenamentos do SkillPath AI. O front-end é uma aplicação cliente C4 executada no navegador, com os arquivos estáticos servidos pelo Core através do gateway. Os dois bancos lógicos estão no mesmo servidor PostgreSQL. O limite físico, a rede, os volumes e o bootstrap estão na [implantação Docker](#implantação-docker).

```mermaid
flowchart TB
  P["Pessoas · Colaborador e operador"]:::person
  D["Sistema externo · Dispositivo de laboratório"]:::external
  X["Sistema externo · Registro Ollama"]:::external
  subgraph S["Sistema SkillPath AI · contêineres lógicos"]
    UI["Aplicação cliente · Front-end<br/>HTML, CSS e JavaScript no navegador"]:::container
    G["Contêiner · API Gateway Nginx<br/>Roteia páginas e APIs"]:::container
    C["Contêiner · Core Spring Boot<br/>Cadastros, gamificação, metas e jobs"]:::container
    I["Contêiner · Serviço Spring AI<br/>Recomendações, fontes e autorização"]:::container
    F["Contêiner · FastAPI de inferência<br/>Pontua competências com scikit-learn"]:::container
    W["Contêiner · Worker Python<br/>Treina com scikit-learn e emite status"]:::container
    O["Contêiner · Ollama<br/>Gera texto e embeddings"]:::container
    Q["Broker · RabbitMQ<br/>Filas de treinamento, status e DLQ"]:::broker
    CD[("Armazenamento · devops_db<br/>PostgreSQL · domínio e jobs")]:::store
    AD[("Armazenamento · skillpath_ai<br/>PostgreSQL · decisões e vetores pgvector")]:::store
    A[("Armazenamento · Artefatos ML<br/>Joblib, metadados e ponteiro ativo")]:::store
    SQ[("Armazenamento · SQLite do worker<br/>Inbox, lease e outbox")]:::store
    L["Contêiner · IA legada<br/>FastAPI · recomendações e assistente"]:::container
    N["Contêiner · Integrações legadas<br/>FastAPI · notificações e ponte IoT"]:::container
    M["Broker · Mosquitto<br/>Recebe eventos MQTT"]:::broker
    NS[("Armazenamento · SQLite legado<br/>Notificações e spool IoT")]:::store
  end
  P -->|"Usa no navegador"| UI
  UI -->|"HTTP · carrega páginas e chama REST"| G
  G -->|"HTTP · estáticos, sessão e REST"| C
  G -->|"REST · orientação e fontes"| I
  C -->|"JDBC · persiste domínio e jobs"| CD
  I -->|"JDBC · persiste decisões e consulta vetores"| AD
  I -->|"REST · busca contexto e envia efeito assinado"| C
  I -->|"HTTP · chat e embeddings"| O
  O -.->|"HTTPS · obtém modelos via inicializador"| X
  C -->|"REST HTTP/1.1 · classifica"| F
  C -->|"AMQP · publica pedidos e consulta status"| Q
  W -->|"AMQP · consulta pedidos e publica status"| Q
  F -->|"Sistema de arquivos · lê versão ativa"| A
  W -->|"Sistema de arquivos · grava e ativa Joblib"| A
  W -->|"SQLite · recupera fila local e status"| SQ
  C -->|"REST · consulta assistente e recomendações B1"| L
  C -->|"REST · entrega notificações"| N
  N -->|"REST · entrega conclusão IoT"| C
  D -->|"MQTT QoS 1 · publica atividade"| M
  N -->|"MQTT QoS 1 · assina atividades"| M
  N -->|"SQLite · persiste e retoma entregas"| NS
  classDef person fill:#dcfce7,stroke:#15803d,color:#14532d
  classDef external fill:#e2e8f0,stroke:#475569,color:#0f172a
  classDef container fill:#dbeafe,stroke:#1d4ed8,color:#172554
  classDef store fill:#ffedd5,stroke:#c2410c,color:#7c2d12
  classDef broker fill:#cffafe,stroke:#0e7490,color:#164e63
```

**Legenda.** verde = pessoa ou cliente · cinza = sistema externo · azul = aplicação · laranja = armazenamento · ciano = broker. As setas indicam a direção da interação ou dependência rotulada.

### Nível 3 · Componentes

Cada vista aprofunda um único contêiner. Os elementos fora da fronteira são as dependências diretamente relacionadas ao recorte.

#### C3.1 · Core Spring Boot

```mermaid
flowchart TB
  G["Contêiner · API Gateway Nginx"]:::container
  AI["Contêiner · Serviço Spring AI"]:::container
  ML["Contêiner · FastAPI de inferência"]:::container
  Q["Broker · RabbitMQ"]:::broker
  DB[("Armazenamento · devops_db")]:::store
  subgraph C["Contêiner em foco · Core Spring Boot"]
    CC["Componente · CompetenciaController<br/>Recebe POST e identifica o titular"]:::component
    AU["Componente · AfAuthService e AfLabSessionController<br/>Valida JWT e escopos, emite sessão"]:::component
    UC["Componente · ClassificarCompetenciasUseCase<br/>Valida aluno e pedido"]:::component
    MP["Porta de saída · MlClientPort<br/>Contrato de classificação"]:::component
    HA["Componente · HttpMlClientAdapter<br/>Adapta ao contrato REST"]:::component
    TC["Componente · TreinamentoController<br/>Cria e consulta jobs"]:::component
    TS["Componente · TreinamentoService<br/>Persiste pedido e aplica eventos ordenados"]:::component
    SC["Componente · TrainingSyncScheduler<br/>Despacha outbox e consulta status"]:::component
    TP["Porta de saída · TrainingBrokerPort<br/>Contrato de solicitação e status"]:::component
    MQ["Componente · RabbitMqTrainingAdapter<br/>Publica com confirm e consome com ack"]:::component
    AC["Componente · AfIaController e AfIaService<br/>Contexto reduzido e efeito autorizado"]:::component
    DO["Domínio · Aluno, Curso, MetaEstudo, PoliticaBonus e TrainingJob<br/>Regras de formação e transições de job"]:::component
    RP["Componente · Spring Data JPA<br/>AlunoRepository, CursoRepository, MetaEstudoRepository<br/>TrainingJobRepository, TrainingOutboxRepository e TrainingInboxRepository"]:::component
  end
  G -->|"REST · classifica"| CC
  G -->|"REST · solicita e consulta"| TC
  G -->|"HTTP · sessão e gestão"| AU
  AI -->|"REST interno · contexto e meta"| AC
  CC -->|"Java · verifica identidade"| AU
  TC -->|"Java · verifica identidade"| AU
  AC -->|"Java · valida titular e escopo"| AU
  CC -->|"Java · executa caso de uso"| UC
  UC -->|"JPA · verifica aluno"| RP
  UC -->|"Java · chama porta"| MP
  HA -.->|"Java · implementa"| MP
  HA -->|"REST HTTP/1.1 · solicita inferência"| ML
  TC -->|"Java · executa operações do job"| TS
  AC -->|"Java · monta contexto e registra meta"| RP
  AC -->|"Java · aplica regras de elegibilidade"| DO
  TS -->|"Java · valida transições"| DO
  TS -->|"JPA · grava job, outbox e inbox"| RP
  SC -->|"JPA · lê e marca outbox"| RP
  SC -->|"Java · delega aplicação de status"| TS
  SC -->|"Java · despacha e consulta"| TP
  MQ -.->|"Java · implementa"| TP
  MQ -->|"AMQP · publica pedido e consulta status"| Q
  RP -->|"JDBC · lê e grava"| DB
  classDef container fill:#dbeafe,stroke:#1d4ed8,color:#172554
  classDef component fill:#f3e8ff,stroke:#7e22ce,color:#2e1065
  classDef store fill:#ffedd5,stroke:#c2410c,color:#7c2d12
  classDef broker fill:#cffafe,stroke:#0e7490,color:#164e63
```

**Legenda.** azul = aplicação · violeta = componente, porta ou domínio · laranja = armazenamento · ciano = broker. As setas indicam a direção da interação ou dependência rotulada.

#### C3.2 · Serviço Spring AI

```mermaid
flowchart TB
  G["Contêiner · API Gateway Nginx"]:::container
  C["Contêiner · Core Spring Boot"]:::container
  O["Contêiner · Ollama"]:::container
  D[("Armazenamento · skillpath_ai<br/>ia_acao e rag.af_corpus_vectors")]:::store
  subgraph S["Contêiner em foco · Serviço Spring AI"]
    A["Componente · AfController<br/>Orquestra recomendação, plano e decisão"]:::component
    I["Componente · AfIdentity<br/>Valida JWT, escopo e titular"]:::component
    M["Componente · ModelService<br/>Recupera evidências, valida fontes e permite tool calling de leitura"]:::component
    F["Componente · CorpusController<br/>Expõe trecho identificado do corpus institucional"]:::component
    U["Componente · InstitutionalCorpus<br/>Carrega, indexa e recupera trechos do catálogo"]:::component
    VC["Componente · VectorConfig<br/>Seleciona implementação e agenda indexação pgvector"]:::component
    V["Interface · VectorStore<br/>PgVectorStore no Compose ou SimpleVectorStore local"]:::component
    AS["Componente · ActionService<br/>Persiste proposta e autorização, recusa ou execução"]:::component
    P["Porta de saída · CorePort<br/>Contexto e execução"]:::component
    H["Componente · CoreClient<br/>Adapta REST e assina autorização"]:::component
  end
  G -->|"REST · recomendação, plano e decisão"| A
  G -->|"REST · consulta fonte"| F
  A -->|"Java · autentica"| I
  F -->|"Java · localiza trecho"| U
  A -->|"Java · consulta contexto"| P
  A -->|"Java · recomenda ou planeja"| M
  M -->|"Java · busca evidência e verifica fontes"| U
  M -->|"HTTP · solicita geração ou tool call"| O
  A -->|"Java · registra proposta ou decisão humana"| AS
  AS -->|"JDBC · lê e atualiza ia_acao"| D
  AS -->|"Java · solicita efeito aprovado"| P
  H -.->|"Java · implementa"| P
  H -->|"REST · lê contexto e envia efeito assinado"| C
  VC -->|"Java · configura"| V
  VC -->|"Java · inicia indexação"| U
  U -->|"Java · indexa e recupera"| V
  V -->|"HTTP · embeddings via EmbeddingModel"| O
  V -->|"JDBC · indexa e busca vetores no Compose"| D
  classDef container fill:#dbeafe,stroke:#1d4ed8,color:#172554
  classDef component fill:#f3e8ff,stroke:#7e22ce,color:#2e1065
  classDef store fill:#ffedd5,stroke:#c2410c,color:#7c2d12
```

**Legenda.** azul = aplicação · violeta = componente, porta ou domínio · laranja = armazenamento. As setas indicam a direção da interação ou dependência rotulada.

#### C3.3 · FastAPI de inferência

```mermaid
flowchart TB
  C["Contêiner · Core Spring Boot"]:::container
  D[("Armazenamento · Artefatos ML<br/>active_model.json e versões Joblib")]:::store
  subgraph M["Contêiner em foco · FastAPI de inferência"]
    A["Componente · app.main<br/>FastAPI · autentica, recebe JSON e monta resposta"]:::component
    V["Componente · app.domain<br/>Python · validar_competencias verifica catálogo e escores"]:::component
    R["Componente · ModelRegistry<br/>Python · lê e recarrega versão ativa com cache"]:::component
    L["Estrutura · ModeloCarregado<br/>Pipeline scikit-learn, catálogo e metadados"]:::component
    P["Componente · ModelRegistry.classificar<br/>Infere níveis e confiança, retorna versão"]:::component
  end
  C -->|"REST · POST /internal/v1/classificacoes"| A
  A -->|"Python · pré-carrega e consulta modelo"| R
  A -->|"Python · valida entrada"| V
  A -->|"Python · executa inferência"| P
  P -->|"Python · solicita modelo atual"| R
  R -->|"Sistema de arquivos · lê ponteiro e desserializa"| D
  R -->|"Python · carrega pipeline e versão"| L
  P -->|"Python · usa pipeline ou caminho rápido equivalente"| L
  classDef container fill:#dbeafe,stroke:#1d4ed8,color:#172554
  classDef component fill:#f3e8ff,stroke:#7e22ce,color:#2e1065
  classDef store fill:#ffedd5,stroke:#c2410c,color:#7c2d12
```

**Legenda.** azul = aplicação · violeta = componente, porta ou domínio · laranja = armazenamento. As setas indicam a direção da interação ou dependência rotulada.

#### C3.4 · Worker Python

```mermaid
flowchart TB
  Q["Broker · RabbitMQ"]:::broker
  F["Contêiner · FastAPI de inferência"]:::container
  DB[("Armazenamento · SQLite do worker")]:::store
  ART[("Armazenamento · Artefatos ML<br/>Joblib e active_model.json")]:::store
  subgraph W["Contêiner em foco · Worker Python"]
    A["Componente · executar_worker<br/>Pika · consulta fila, confirma entrega e publica status"]:::component
    T["Componente · TrainingProcessor<br/>Valida mensagem, processa pedido e despacha status"]:::component
    S["Componente · WorkerStore<br/>SQLite · deduplica, concede lease e registra inbox/outbox"]:::component
    R["Componente · ModelRegistry<br/>Versiona, grava artefato e troca ponteiro ativo"]:::component
    P["Componente · ml_pipeline<br/>Gera dados sintéticos e treina pipeline scikit-learn"]:::component
  end
  A -->|"AMQP · consulta e confirma pedidos"| Q
  A -->|"AMQP · publica status persistente com confirm"| Q
  A -->|"Python · recebe, executa e despacha"| T
  T -->|"Python · persiste recebimento, lease e status"| S
  S -->|"SQLite · lê e grava estado"| DB
  T -->|"Python · treina e publica versão"| R
  R -->|"Python · gera dataset e ajusta pipeline"| P
  R -->|"Sistema de arquivos · grava Joblib e ativa versão"| ART
  F -->|"Sistema de arquivos · recarrega versão ativa"| ART
  classDef container fill:#dbeafe,stroke:#1d4ed8,color:#172554
  classDef component fill:#f3e8ff,stroke:#7e22ce,color:#2e1065
  classDef store fill:#ffedd5,stroke:#c2410c,color:#7c2d12
  classDef broker fill:#cffafe,stroke:#0e7490,color:#164e63
```

**Legenda.** azul = aplicação · violeta = componente, porta ou domínio · laranja = armazenamento · ciano = broker. As setas indicam a direção da interação ou dependência rotulada.

### Nível 4 · Código

#### Gabriel · Porta de classificação RF02

**Escopo e legenda.** Componente de classificação do Core, em Java. A seta tracejada indica dependência e o triângulo tracejado, implementação de interface. O caso de uso valida o comando e delega a inferência pela porta. [Código RF02](src/main/java/com/example/devops/af/competencia)

```mermaid
classDiagram
  class ClassificarCompetenciasUseCase {
    +executar(Comando comando, Principal principal, String requestId) Resposta
  }
  class MlClientPort {
    <<interface>>
    +classificar(List~CompetenciaEntrada~ competencias, String requestId) ResultadoMl
  }
  class HttpMlClientAdapter {
    +classificar(List~CompetenciaEntrada~ competencias, String requestId) ResultadoMl
  }
  ClassificarCompetenciasUseCase ..> MlClientPort : solicita classificação
  HttpMlClientAdapter ..|> MlClientPort : implementa
```

#### Higor · Autorização de ações RF04

**Escopo e legenda.** Componente de autorização no Serviço Spring AI, em Java. As setas indicam dependência, e o triângulo tracejado indica implementação de interface. `ActionService` registra a decisão em JDBC antes de usar `CorePort` para enviar o efeito assinado pelo adaptador. [Código RF04](services/spring-ai/src/main/java/com/example/skillpath/ia)

```mermaid
classDiagram
  class AfController {
    ~decide(UUID id, String key, PedidoDecisao input, HttpServletRequest request) Decidida
  }
  class ActionService {
    ~propose(User user, Long course) Plano
    ~decide(User user, UUID id, String key, PedidoDecisao request, String requestId) Decidida
  }
  class CorePort {
    <<interface>>
    +execute(User user, Efeito effect, String requestId) Resultado
  }
  class CoreClient {
    +execute(User user, Efeito effect, String requestId) Resultado
  }
  class JdbcTemplate
  AfController --> ActionService : encaminha a decisão autenticada
  ActionService --> JdbcTemplate : persiste e consulta ia_acao
  ActionService --> CorePort : aplica o efeito autorizado
  CoreClient ..|> CorePort : implementa
```

### Implantação Docker

**Escopo.** Projeto Compose da AF em um host com Docker Engine. A rede padrão conecta os serviços internos, com resolução por nome. O navegador fica no host e acessa a única porta publicada. `credentials` e `ml-init` executam sem rede. `ollama-init` usa HTTP para pedir ao Ollama que baixe modelos ausentes do registro. [Compose](docker-compose.yml) · [Inicialização de banco](infra/af/postgres-init.sh)

```mermaid
flowchart TB
  subgraph HOST["Computador do usuário · laboratório local"]
    U["Cliente · navegador"]:::person
    subgraph E["Docker Engine · projeto Compose"]
      subgraph INIT["Inicializadores de execução única"]
        CR["credentials · Alpine<br/>Gera credenciais · sem rede"]:::init
        MI["ml-init · Python<br/>Treina versão inicial se ausente · sem rede"]:::init
      end
      subgraph NET["Rede default do Compose · DNS por serviço"]
        OI["ollama-init · Ollama CLI<br/>Confere e solicita pull remoto"]:::init
        G["gateway · Nginx :80<br/>Única publicação no host"]:::container
        C["app · Core :8080"]:::container
        I["spring-ai · Serviço Spring AI :8081"]:::container
        D["db · PostgreSQL 15 e pgvector :5432<br/>devops_db e skillpath_ai"]:::store
        O["ollama · chat e embeddings :11434"]:::container
        Q["rabbitmq · AMQP :5672"]:::broker
        F["ml · FastAPI :8000"]:::container
        W["ml-worker · processo Python"]:::container
        L["ia · IA legada :8001"]:::container
        B["integracoes · FastAPI :8002"]:::container
        M["mqtt · Mosquitto :1883"]:::broker
      end
      V[("Volumes nomeados<br/>af_postgres_data · ollama_models · rabbitmq_data<br/>ml_models · ml_worker_state · integracoes_data · mqtt_data")]:::store
      K[("Volumes de credenciais separados<br/>af_db_credentials · af_core_credentials · af_ai_credentials<br/>af_ml_credentials · af_worker_credentials · af_broker_credentials")]:::store
    end
  end
  U -->|"HTTP · 127.0.0.1:8088"| G
  G -->|"HTTP · páginas e API"| C
  G -->|"REST · orientação"| I
  C -->|"JDBC"| D
  I -->|"JDBC"| D
  I -->|"REST"| C
  I -->|"HTTP"| O
  C -->|"REST"| F
  C -->|"AMQP"| Q
  W -->|"AMQP"| Q
  C -->|"REST"| L
  C -->|"REST"| B
  B -->|"MQTT"| M
  OI -->|"HTTP · confere e baixa"| O
  CR -->|"Grava montagens privadas"| K
  MI -->|"Grava modelo em ml_models"| V
  F -->|"Lê ml_models"| V
  W -->|"Grava ml_models e ml_worker_state"| V
  D -->|"Grava af_postgres_data"| V
  O -->|"Grava ollama_models"| V
  Q -->|"Grava rabbitmq_data"| V
  B -->|"Grava integracoes_data"| V
  M -->|"Grava mqtt_data"| V
  classDef person fill:#dcfce7,stroke:#15803d,color:#14532d
  classDef container fill:#dbeafe,stroke:#1d4ed8,color:#172554
  classDef store fill:#ffedd5,stroke:#c2410c,color:#7c2d12
  classDef broker fill:#cffafe,stroke:#0e7490,color:#164e63
  classDef init fill:#fef9c3,stroke:#a16207,color:#713f12
```

**Legenda.** verde = pessoa ou cliente · azul = aplicação · laranja = armazenamento · ciano = broker · amarelo = inicializador. As setas indicam a direção da interação ou dependência rotulada.

**Ordem definida em `depends_on`.** A coluna do meio indica a condição verificada pelo Compose antes de iniciar o serviço da última coluna.

| Pré-requisito | Condição | Serviço liberado |
| --- | --- | --- |
| `credentials` | Concluiu com sucesso | `db`, `rabbitmq`, `ml` |
| `db` | Saudável | `app`, `spring-ai` |
| `ollama` | Saudável | `ollama-init` |
| `ollama-init` | Concluiu com sucesso | `spring-ai` |
| `ml-init` | Concluiu com sucesso | `ml`, `ml-worker` |
| `rabbitmq` | Saudável | `ml-worker` |
| `app` | Saudável | `gateway` |
| `mqtt` | Saudável | `integracoes` |

Os volumes de credenciais são montados somente para os consumidores correspondentes. No primeiro start de um volume PostgreSQL novo, o entrypoint cria papéis, banco de IA, extensão e tabela vetorial. O gateway depende da prontidão do Core. A orientação, a inferência, o treinamento e os serviços legados podem atingir prontidão em momentos diferentes.

## Serviços e módulos implementados

| Módulo ou serviço | Fronteira e responsabilidade |
| --- | --- |
| Front-end e gateway | As páginas estáticas ficam no Core e executam no navegador. O gateway entrega esses arquivos e roteia as chamadas de mesma origem. |
| Core Spring Boot | Alunos, cursos, conclusão, política de bônus e ranking. Na AF concentra sessão, autorização de negócio, classificação, jobs, contexto e persistência de metas. |
| Serviço Spring AI e Ollama | O serviço expõe fontes, RAG, propostas e decisões. Ollama serve chat e embeddings locais por HTTP. |
| FastAPI de inferência e Worker Python | A API entrega a classificação com o artefato ativo. O worker recebe treinamento via RabbitMQ, persiste o processamento e publica uma nova versão. Compartilham código e volume de modelos, com processos distintos. |
| PostgreSQL 15 com pgvector | Um servidor executa dois bancos lógicos e papéis segregados. `devops_db` armazena o domínio e os jobs. `skillpath_ai` armazena `ia_acao` e o índice vetorial em `rag.af_corpus_vectors`. |
| IA legada e integrações legadas | Assistente e recomendações B1, notificações HTTP, ponte IoT e spool SQLite. Mosquitto recebe a atividade publicada por MQTT. |

## Arquitetura híbrida e microsserviços

O Core é um monólito modular. Alunos, cursos e gamificação têm responsabilidades próprias e mantêm as transações de negócio na mesma aplicação e no mesmo banco. Separar cada módulo em um microsserviço ampliaria o número de contratos, implantações, pontos de falha e operações que exigem consistência eventual. Para dois integrantes, esse custo pesa especialmente nos fluxos de cadastro e conclusão que compartilham regras e dados.

O Serviço Spring AI e o FastAPI de inferência são serviços especializados com runtimes, dependências e contratos próprios. O Worker Python usa eventos e executa em um processo separado, com seu próprio estado operacional. Essa divisão permite evoluir modelos, ajustar concorrência de inferência e dimensionar RAG e treinamento por demanda. O Compose atual reúne tudo em um host. O potencial de escala independente decorre das fronteiras de processo e requer coordenação adicional de estado e recursos em uma implantação distribuída. RabbitMQ, Mosquitto e PostgreSQL sustentam esses fluxos como infraestrutura compartilhada do laboratório.

## API Gateway

O Nginx publica `127.0.0.1:8088`, propaga `Authorization` explícito ou constrói Bearer a partir do cookie HttpOnly da sessão. Ele gera `X-Request-Id`, o devolve na resposta, encaminha `Idempotency-Key` e limpa os cabeçalhos técnicos `X-AF-Servico`, `X-AF-Finalidade` e `X-AF-Autorizacao` antes do proxy. O limite do corpo é 256 KiB. A conexão com upstream tem timeout de 2 s e a leitura padrão de 10 s. [Configuração Nginx](infra/gateway/default.conf)

| Caminho | Destino e controle |
| --- | --- |
| Páginas, assets e `/api/af/sessao[/sair]` | Core. POST de login limitado a 10 requisições/minuto por IP, com burst de 10 e retorno 429. |
| APIs de alunos, cursos, ranking, notificações, assistente e IoT | Core. Subrequisição interna `/_af_gestao` verifica o escopo de gestão. |
| `/api/af/competencias/classificar` | Core. Leitura de upstream em até 2 s. |
| `/api/af/treinamentos` e detalhe | Core. O serviço verifica escopo e titularidade. |
| Recomendações, planejamento, autorização e fontes AF | Serviço Spring AI. Leitura de upstream em até 165 s. |
| `/internal` e subcaminhos | HTTP 404 na borda. As chamadas técnicas seguem pela rede de serviços. |
| Demais rotas em `/api/af` e indisponibilidade do proxy | Resposta `application/problem+json` com 503 no fallback configurado. |

## Arquitetura hexagonal

**Escopo e legenda.** Recorte do Core em Java com RF02, RF05 e conclusão de curso. Caixas violetas mostram código e contratos internos, caixas azuis mostram adaptadores externos ao núcleo e cinza indica dependência externa. As setas apontam para a dependência de código ou a integração identificada.

```mermaid
flowchart TB
  H["Adaptadores de entrada · Spring MVC<br/>CompetenciaController e TreinamentoController"]:::container
  subgraph C["Núcleo de aplicação e domínio"]
    U["Entrada de aplicação · métodos públicos<br/>ClassificarCompetenciasUseCase e TreinamentoService"]:::component
    D["Domínio<br/>TrainingJob, PoliticaBonus e regras de conclusão"]:::component
    B["Aplicação · ConclusaoDeCurso"]:::component
    S["Aplicação · TrainingSyncScheduler"]:::component
    M["Porta de saída · MlClientPort"]:::component
    T["Porta de saída · TrainingBrokerPort"]:::component
    P["Porta de saída · ConclusaoPort"]:::component
  end
  HTTP["Adaptador HTTP · HttpMlClientAdapter"]:::container
  MQ["Adaptador AMQP · RabbitMqTrainingAdapter"]:::container
  JPA["Adaptador de persistência · JpaConclusaoAdapter"]:::container
  X["Dependências · FastAPI, RabbitMQ e PostgreSQL"]:::external
  H -->|"Java · chama casos de uso"| U
  U -->|"Java · aplica regras"| D
  B -->|"Java · calcula bônus"| D
  U -->|"Java · classificação"| M
  S -->|"Java · eventos"| T
  B -->|"Java · conclusão"| P
  HTTP -.->|"Java · implementa"| M
  MQ -.->|"Java · implementa"| T
  JPA -.->|"Java · implementa"| P
  HTTP -->|"REST"| X
  MQ -->|"AMQP"| X
  JPA -->|"JPA e JDBC"| X
  classDef component fill:#f3e8ff,stroke:#7e22ce,color:#2e1065
  classDef container fill:#dbeafe,stroke:#1d4ed8,color:#172554
  classDef external fill:#e2e8f0,stroke:#475569,color:#0f172a
```

Os controllers adaptam HTTP, e os métodos públicos dos casos de uso formam a entrada deste recorte. São as portas de saída que o código de aplicação chama e que os adaptadores concretos implementam. Isso permite testar a classificação com um substituto de `MlClientPort` e sincronizar estados sem depender de um broker real em cada teste. No Serviço Spring AI, `CoreClient` implementa `CorePort` para contexto e efeito autorizado. A adoção é seletiva. O treinamento depende diretamente de repositórios Spring Data JPA, e `ActionService` usa `JdbcTemplate`.

## Comunicação síncrona e assíncrona

REST atende operações interativas com resultado imediato, inclusive inferência e autorização. O custo de treinar ou aguardar um worker torna adequado aceitar o pedido em uma transação local e concluí-lo em segundo plano. A consulta do estado continua síncrona.

| Origem → destino | Operação | Protocolo e tipo | Justificativa | Tratamento de falhas |
| --- | --- | --- | --- | --- |
| Front-end → API Gateway → Core | Sessão, gestão, RF02 e envio/consulta RF05 | HTTP/REST síncrono | Retorno imediato do resultado ou aceite | Validação, escopo e titularidade, problem JSON e correlação. |
| Core → FastAPI de inferência | Classificação autenticada | HTTP/1.1 REST síncrono | A classificação integra a resposta ao usuário | Orçamento de 1,5 s, erros de timeout, indisponibilidade e contrato. |
| Front-end → API Gateway → Serviço Spring AI | RAG, fontes, proposta e decisão | HTTP/REST síncrono | O usuário precisa ver a evidência e decidir | Valida escopo no RAG e no agente, com controle de versão na decisão. A tentativa autorizada pode ser retomada com a mesma chave. |
| Serviço Spring AI → Core | Contexto mínimo e efeito | HTTP/REST síncrono | Core controla elegibilidade e efeito no domínio | Credencial técnica e JWT, HMAC para efeito, conflitos e deduplicação no Core. |
| Serviço Spring AI → Ollama e PostgreSQL | Chat, embeddings, recuperação e decisões | HTTP e JDBC síncronos | Geração fundamentada e estado recuperável | Resultado `SEM_EVIDENCIA` para suporte insuficiente e erro de dependência quando indisponível. |
| Core → RabbitMQ → Worker Python | Pedido de treinamento | AMQP assíncrono | Aceite independente do tempo de treino | Job + outbox atômicos, publicação confirmada, ACK após inbox SQLite, lease e DLQ para mensagens inválidas. |
| Worker Python → RabbitMQ → Core | Eventos de estado e versão | AMQP assíncrono | Atualiza o histórico consultável por etapas | Outbox SQLite, confirm, inbox Core, ordenação por revisão e ACK após aplicar ou registrar. |
| Worker Python → Artefatos ML ← FastAPI | Publicar e ler modelo ativo | Sistema de arquivos local | Troca de versão sem chamada direta ao worker | Escrita temporária e substituição atômica. A API recarrega o ponteiro periodicamente. |
| Core → IA legada e integrações | Assistente, recomendações e notificações | REST, com notificação despachada em segundo plano | Reuso dos contratos B1 | Fallback do assistente/recomendação e outbox local para notificações. |
| Dispositivo → Mosquitto → Integrações → Core | Atividade de laboratório | MQTT QoS 1 assíncrono e REST na entrega ao Core | Ingestão IoT legada | Spool SQLite e inbox de IoT no Core. |

No RF05, o Core responde após persistir job e outbox. `TrainingSyncScheduler` marca a publicação após confirm e volta a tentar itens pendentes. No worker, `WorkerStore` registra recebimentos de forma idempotente, concede lease e persiste eventos. O Core usa a inbox para deduplicar e aplicar revisões em ordem. Exchanges e filas são duráveis, pedidos e estados trafegam como mensagens persistentes, e rejeições seguem a topologia de DLQ. A garantia é entrega pelo menos uma vez. A recuperação no intervalo entre publicação do artefato e conclusão do job SQLite ainda precisa de evidência. MQTT permanece no fluxo IoT do B1. [Contratos e topologia](docs/af/CONTRACTS.md) · [Evidência de resiliência](docs/af/evidencias/integracao-final/README.md#rnf02--aceitação-e-recuperação)

## Fluxos de integração

As sequências são complementares ao C4 estrutural. As setas contínuas indicam chamadas ou publicações e as tracejadas, respostas ou confirmações.

### Classificação · RF02

```mermaid
sequenceDiagram
  participant U as Front-end
  participant G as API Gateway Nginx
  participant C as Core Spring Boot
  participant M as FastAPI de inferência
  U->>G: HTTP POST classificar com sessão
  G->>C: REST com Bearer e X-Request-Id
  C->>C: Valida JWT, escopo, aluno e competências
  alt Requisição autorizada e válida
    C->>M: REST POST classificações com credencial técnica
    M->>M: Valida contrato e infere com o modelo ativo
    M-->>C: Níveis, confiança e versão
    C-->>G: HTTP 200 com classificações
  else Falha de autorização ou validação
    C-->>G: HTTP 4xx com problem JSON
  end
  G-->>U: Resultado ou erro
```

### Recuperação aumentada · RF03

```mermaid
sequenceDiagram
  participant U as Front-end
  participant S as Serviço Spring AI via Nginx
  participant C as Core Spring Boot
  participant O as Ollama
  participant V as PgVectorStore em skillpath_ai
  U->>S: REST POST recomendações com objetivo e sessão
  S->>S: Valida identidade, escopo e titularidade
  S->>C: REST GET contexto mínimo e cursos elegíveis
  C-->>S: Contexto de estudo autorizado
  S->>O: HTTP gera embedding BGE-M3 do objetivo
  O-->>S: Vetor de consulta
  S->>V: JDBC busca por similaridade
  V-->>S: Trechos candidatos
  S->>S: Filtra trechos pelo catálogo e cursos elegíveis
  opt Evidência elegível
    S->>O: HTTP gera recomendação com trechos recuperados
    O-->>S: Sugestões de cursos e referências
    S->>S: Confere curso e identidade dos trechos retornados
  end
  S-->>U: FUNDAMENTADO com fontes ou SEM_EVIDENCIA
```

### Agente orientador · RF04

```mermaid
sequenceDiagram
  participant U as Front-end
  participant S as Serviço Spring AI via Nginx
  participant C as Core Spring Boot
  participant O as Ollama
  participant D as skillpath_ai
  U->>S: REST POST planejar com objetivo
  S->>C: REST GET contexto mínimo para planejamento
  S->>S: Recupera trechos e delimita evidência elegível
  S->>O: HTTP solicita tool call de leitura
  O-->>S: Solicitação de leitura
  S->>S: Valida ferramenta e executa leitura do contexto autorizado
  S->>O: HTTP devolve resultado da leitura ao modelo
  O-->>S: Sugestão de curso
  opt Curso elegível e sustentado
    S->>D: JDBC persiste proposta e expiração
  end
  S-->>U: HTTP 201 com propostas disponíveis
  U->>S: REST POST decisão com versão e Idempotency-Key
  S->>D: JDBC valida vínculo, versão, validade e grava decisão
  alt Decisão autorizada
    S->>C: REST POST efeito com assinatura e ID da ação
    C->>C: Confere autorização e persiste meta por ID único
    C-->>S: ID da meta criada ou já registrada
    S->>D: JDBC marca ação EXECUTADA
    S-->>U: EXECUTADA com resultado
  else Recusa válida
    S-->>U: RECUSADA
  else Decisão inválida ou conflitante
    S-->>U: Erro de validação ou conflito
  end
```

### Treinamento · RF05

```mermaid
sequenceDiagram
  participant U as Front-end
  participant C as Core Spring Boot via Nginx
  participant D as devops_db
  participant Q as RabbitMQ
  participant W as Worker Python
  U->>C: REST POST treinamento com Idempotency-Key
  C->>C: Valida escopo, pedido e identidade
  C->>D: JDBC grava job QUEUED e outbox na mesma transação
  C-->>U: HTTP 202 com Location
  C->>Q: Scheduler publica solicitação persistente por AMQP
  Q-->>C: Confirm para marcar outbox publicada
  W->>Q: Consulta pedido por AMQP
  Q-->>W: Entrega solicitação
  W->>W: Valida e deduplica no SQLite
  W->>Q: ACK após persistir recebimento
  W->>W: Adquire lease e grava RUNNING
  W->>W: Treina e grava COMPLETED ou FAILED na outbox SQLite
  W->>Q: Despacha RUNNING e estado terminal com confirm
  C->>Q: Scheduler consulta fila de status
  Q-->>C: Entrega eventos com revisão e correlação
  C->>D: Grava inbox e aplica revisões em ordem
  C->>Q: ACK após registrar processamento
  U->>C: REST GET treinamento
  C-->>U: Estado e versão do modelo ou falha
```

## Três ASRs

| ASR e contexto | Decisão e componentes | Critério mensurável | Evidência e limitação residual |
| --- | --- | --- | --- |
| RNF01 · Desempenho. O colaborador aguarda a classificação. | REST com cliente HTTP/1.1 reutilizável, timeout de 1,5 s no Core → ML, orçamento de 2 s no Nginx e modelo pré-carregado no FastAPI. | Pelo menos 95% das consultas de classificação bem-sucedidas em até 2 s com 300 usuários. Registrar duração, percentis e erros no gateway. | Quatro rodadas nativas com Core e ML entre 387 e 790 ms de p95, um HTTP 504. Aceite pelo gateway pendente. |
| RNF02 · Resiliência. O treinamento pode atrasar ou perder a conexão com a infraestrutura. | Transação job + outbox no Core, RabbitMQ durável, processamento com SQLite e publicação de estados de forma recuperável. | Com ML e worker parados, receber `202` e consultar `QUEUED`. Após retomada, observar estado terminal e testar repetição sem duplicar job. Repetir com broker parado e verificar outbox. | Aceite nativo com despacho desabilitado e testes por componente. Falha e retomada com broker, worker e gateway reais pendentes. |
| RNF03 · Segurança. O agente consulta contexto e pode propor efeito ligado a uma pessoa. | JWT e escopos no Core e no Serviço Spring AI, contexto reduzido, ferramenta de leitura, decisão humana vinculada e efeito validado por credencial técnica e HMAC. | Acesso cruzado recebe 403 ou 404 conforme o contrato, versão ou expiração inválida recebe 409, recusa gera zero metas e repetição autorizada preserva um único efeito. Payloads de treinamento sem dados pessoais. | Testes de proteção, contrato e ensaio nativo de autorização e retomada. Fronteira Nginx e execução integrada ainda pendentes. |

## ADRs

**ADR-007 · Core modular com serviços especializados.** O contexto é uma equipe de dois integrantes com necessidades distintas de latência, resiliência e proteção de dados. Foram avaliados monólito puro, monólito modular híbrido e microsserviços distribuídos. A decisão adota o híbrido para preservar a consistência local de cadastro e conclusão, permitir evolução separada de ML e RAG e aproveitar REST para operações interativas e AMQP para treino. O Core continua sendo uma unidade de implantação. Em troca da autonomia dos serviços de IA, a equipe passa a operar contratos, filas, consistência eventual, volumes e modelos locais. [ADR-007 completo](docs/adr/ADR-007.md) · [ADRs 001–006 da AC1 e AC2](README-AC1-AC2.md#arquitetura-do-b1)

## Tecnologias

| Tecnologia | Papel |
| --- | --- |
| Java 17, Spring Boot, Hibernate e Maven | Core de negócio e transações. |
| Spring AI e Ollama | `qwen2.5:3b` para chat e tool calling, `bge-m3` para embeddings de 1.024 dimensões. |
| Python, FastAPI, scikit-learn, Joblib e SQLite | API de inferência, treino e persistência do worker. FastAPI e SQLite também são usados no B1. |
| PostgreSQL 15 e pgvector | Bancos e papéis separados. Índice HNSW com distância cosseno no corpus. |
| Nginx, RabbitMQ e Mosquitto | Borda HTTP, mensageria de treinamento e integração MQTT de laboratório. |
| HTML, CSS e JavaScript | Aplicação cliente servida pelo Core e executada no navegador. |
| Docker Compose, JUnit, JaCoCo, pytest e Playwright | Implantação local, regressão, cobertura e ensaios de navegador. |

## Estrutura do repositório

| Caminho | Conteúdo |
| --- | --- |
| [src/main/java](src/main/java) e [src/main/resources/static](src/main/resources/static) | Core, adaptadores AF e telas. |
| [services/spring-ai](services/spring-ai) e [services/ml](services/ml) | Orientação, inferência e treinamento. |
| [services/ia](services/ia) e [services/integracoes](services/integracoes) | IA B1, notificações e ponte MQTT. |
| [infra/af](infra/af), [infra/gateway](infra/gateway) e [docker-compose.yml](docker-compose.yml) | Bootstrap, borda e ambiente AF. |
| [scripts/af](scripts/af) e [docs/af](docs/af) | Validação, contratos, apresentação e evidências. |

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

## Demonstração funcional

1. Entre como `ana` e cadastre colaborador e curso sintéticos. Consulte histórico e ranking.
2. Classifique JAVA 84, DOCKER 42 e SQL 68. Mostre nível, confiança e versão.
3. Em Orientação, use **Estruturar testes automatizados de regressão com JUnit** e abra uma fonte. Proponha um plano, demonstre uma recusa e autorize uma nova proposta. Compare o resultado de repetir a mesma decisão.
4. Solicite treinamento do dataset acadêmico versão 2. Abra o detalhe e acompanhe o estado até o resultado. Classifique novamente para conferir a versão ativa.
5. Consulte os ensaios de falha de ML e RabbitMQ no [roteiro de validação](docs/af/VALIDACAO-GABRIEL.md) e mostre apenas resultados registrados.

[Passos completos e verificações](docs/af/apresentacao/DEMONSTRACAO.md)

## Testes e QA

A baseline histórica de 30/11/2026 registra 104 testes no Core e 14 no Spring AI via Maven `clean verify`, além de 27 via pytest, com 19 no B1 e 8 em ML. O gate JaCoCo do Core registrou 100% de linhas, branches e instruções nas classes avaliadas. Esses resultados pertencem aos ensaios registrados antes do merge, sem nova execução das suítes para esta revisão documental. [Contagens e cobertura](docs/af/evidencias/integracao-final/testes.json)

| Categoria | Cobertura registrada |
| --- | --- |
| Unitários | Regras de domínio, validações ML e transições de jobs. |
| Contrato | Endpoints e respostas Core, FastAPI e Spring AI, com escopos, titularidade e erros. |
| Mocks e respostas controladas | Dependências substituídas nas suítes e cenários de orientação no navegador. |
| Integração nativa | Persistência com H2, Core → FastAPI real, orientação com Ollama real e recuperação de decisão após reinício. |
| Navegador | Início, sessão, gestão e ML em desktop e mobile, com orientação exercitada separadamente sob respostas controladas. |
| Carga | Ensaios diretos do Gabriel e medições nativas da integração. Medição via gateway pendente. |
| Resiliência | Aceite por partes, testes de outbox/inbox e worker. Interrupções reais pelo Compose pendentes. |
| Integração completa | Build e execução em Docker, gateway, PostgreSQL/pgvector e RabbitMQ aguardam evidência da pilha completa. |

## Evidências

A matriz diferencia o que foi observado do aceite integrado previsto. Os nomes das suítes apontam para o código ou o diretório de testes correspondente.

| Requisito | Componentes | Testes e evidências | Aceite integrado |
| --- | --- | --- | --- |
| RF01 | Controllers de alunos e cursos, Core, PostgreSQL | [ApiIntegrationTest](src/test/java/com/example/devops/ApiIntegrationTest.java), [resultado de interface](docs/af/evidencias/integracao-final/interface-nativa.json) | Gestão nativa observada. Gateway e PostgreSQL pendentes. |
| RF02 | `ClassificarCompetenciasUseCase`, `HttpMlClientAdapter`, FastAPI | [AfCompetenciaTest](src/test/java/com/example/devops/AfCompetenciaTest.java), [pytest de ML](services/ml/tests/test_ml.py), [inferência nativa](docs/af/evidencias/integracao-final/rf02-nativo.jsonl) | Inferência real em ambiente nativo. Gateway pendente. |
| RF03 | `ModelService`, `InstitutionalCorpus`, `VectorStore` e Ollama | [ModelServiceTest](services/spring-ai/src/test/java/com/example/skillpath/ia/model/ModelServiceTest.java), [recomendação nativa e fontes](docs/af/evidencias/integracao-final/rag-agente-nativo.jsonl) | Recomendação nativa com Ollama. Perfil pgvector e gateway pendentes. |
| RF04 | `AfIdentity`, `ActionService`, `CoreClient` e `AfIaService` | [ActionServiceTest](services/spring-ai/src/test/java/com/example/skillpath/ia/ActionServiceTest.java), [proteções do Core](src/test/java/com/example/devops/af/ia/AfIaProtecoesTest.java), [ensaios do Higor](docs/af/higor/evidencias/README.md) | Tool calling e persistência em H2 observados. PostgreSQL e gateway pendentes. |
| RF05 | `TreinamentoService`, scheduler, RabbitMQ e worker | [AfTreinamentoTest](src/test/java/com/example/devops/AfTreinamentoTest.java), [pytest do worker](services/ml/tests/test_worker.py), [aceitação nativa](docs/af/evidencias/integracao-final/README.md#rnf02--aceitação-e-recuperação) | Aceite e consulta por partes. Ciclo com broker real pendente. |
| RNF01 | Gateway, Core e FastAPI | [Antes de ajustes](docs/af/gabriel/evidencias/rnf01-antes.json), [ensaio posterior do Gabriel](docs/af/gabriel/evidencias/rnf01-load-test.json), [comparação nativa](docs/af/evidencias/integracao-final/README.md#rnf01--diagnóstico-e-medições) | P95 de 10.242,40 e 9.600,96 ms nos dois ensaios diretos históricos, com 0 e 7 erros. Aceite pelo gateway pendente. |
| RNF02 | Job/outbox Core, RabbitMQ, SQLite e scheduler | [Testes Core](src/test/java/com/example/devops/AfTreinamentoTest.java), [testes worker](services/ml/tests/test_worker.py), [roteiro de falhas](docs/af/VALIDACAO-GABRIEL.md#cenários-rnf02) | Aceite com despacho desativado evidenciado. Queda e retomada reais pendentes. |
| RNF03 | Nginx, `AfAuthService`, `AfIdentity`, `AfIaCredenciais` e decisão humana | [Sessão](src/test/java/com/example/devops/af/shared/AfLabSessionTest.java), [contrato Spring AI](services/spring-ai/src/test/java/com/example/skillpath/ia/AfHttpContractTest.java), [ensaio nativo](docs/af/evidencias/integracao-final/rag-agente-nativo.jsonl) | Controles em código e ensaios parciais. Verificação de borda pendente. |
| RNF04 | Core, Serviço Spring AI e executáveis de ML | [Relatório de integração](docs/af/evidencias/integracao-final/README.md#resultado-por-gate) | Continuidade do Core observada na parada nativa de IA. Compose pendente. |
| RNF05 | Compose, PostgreSQL compartilhado e Ollama local | [Roteiro para medir tempo, CPU, RAM e disco](docs/af/VALIDACAO-GABRIEL.md#inicialização-limpa) | Dimensionamento e custo operacional da pilha pendentes. |

[Relatório completo](docs/af/evidencias/integracao-final/README.md) · [Tela desktop nativa](docs/af/evidencias/integracao-final/telas/inicio-nativo-desktop.png) · [Tela mobile nativa](docs/af/evidencias/integracao-final/telas/ml-nativo-mobile.png)

## Limitações

- A evidência disponível cobre integrações nativas e testes por parte. Ainda é necessário registrar execução limpa, reinício e operação da pilha Docker com Nginx, PostgreSQL/pgvector e RabbitMQ.
- Os dados de ML são sintéticos e o corpus é acadêmico e limitado. A primeira execução pode depender de downloads volumosos e de indexação. As medições com gateway e o dimensionamento de CPU, RAM e disco ainda aguardam ensaio.
- O RF05 usa consistência eventual. O worker despacha status no ciclo após processar o job, de modo que um treinamento pode terminar antes de o usuário observar `RUNNING`. A janela de falha entre atualização do modelo ativo e registro da conclusão SQLite ainda requer teste.
- As contas e a sessão são de laboratório em HTTP e loopback. A consulta de trecho identificado do corpus institucional é pública na borda local, conforme `CorpusController` e Nginx. Dados reais ficam fora do cenário de demonstração.

## Considerações finais

O SkillPath AI preserva as transações de cadastro e conclusão e usa executáveis especializados para inferência, treinamento e orientação. A classificação retorna na própria consulta. O treinamento mantém o aceite independente do processamento. O agente limita a leitura ao contexto autorizado e delega o registro de metas ao Core após decisão humana. O aceite final da implantação depende de evidências coletadas na topologia demonstrada.

## Referências

- FACENS, DevOps e QA. `AF_Facens_v3.pdf`, Estudo de Caso 1, p. 1–3, 01/12/2026.
- [C4 Model](https://c4model.com/) · [Diagramas](https://c4model.com/diagrams) · [Notação](https://c4model.com/diagrams/notation)
- [Contêineres](https://c4model.com/diagrams/container) · [Componentes](https://c4model.com/diagrams/component) · [Código](https://c4model.com/diagrams/code) · [Implantação](https://c4model.com/diagrams/deployment)
- [Arquitetura da fundação](docs/af/ARCHITECTURE.md) · [Requisitos](docs/af/REQUIREMENTS.md) · [Contratos](docs/af/CONTRACTS.md) · [Roadmap](docs/af/ROADMAP.md)

## Pull Requests e contribuições

| PR | Escopo | Merge em `main` |
| --- | --- | --- |
| [#1](https://github.com/GabrielBGS04/DevOPs/pull/1) | Fundação da AF, gateway e contratos | `eca4a87` |
| [#2](https://github.com/GabrielBGS04/DevOPs/pull/2) | Gabriel · RF02 e RF05 | `8a8eb32` |
| [#3](https://github.com/GabrielBGS04/DevOPs/pull/3) | Higor · RF03 e RF04 | `706a551` |
| [#4](https://github.com/GabrielBGS04/DevOPs/pull/4) | Preparação e publicação da integração final | `5558cd2`, com conteúdo de `a2a659b` |

O merge registra a integração no Git. Os resultados de execução constam na [matriz de evidências](#evidências).
