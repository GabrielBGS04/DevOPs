# Componentes e fluxos de RF03 e RF04

## C4 nível 3

```mermaid
flowchart LR
    U["Colaborador"] --> UI["Orientação de estudos"]
    UI -->|HTTPS, integração final| GW["Gateway Nginx"]
    GW --> API
    subgraph S["Serviço Spring AI"]
        API["API REST AF<br/>JWT e contrato"]
        RAG["Recuperação semântica<br/>e validação das fontes"]
        AG["Agente<br/>ferramenta de leitura"]
        H["Decisões humanas<br/>estado e retentativa"]
        F["Corpus sintético<br/>documentos e trechos"]
    end
    API --> RAG
    API --> AG
    API --> H
    API --> F
    API -->|REST e delegação| C["Core<br/>contexto e efeitos"]
    F --> RAG
    AG --> RAG
    RAG --> V[("Vetores<br/>memória ou pgvector")]
    RAG --> O["Ollama<br/>chat e embeddings"]
    AG --> O
    H --> A[("Banco da IA<br/>propostas, decisões e resultados")]
    H -->|REST e autorização assinada| C
    C --> DB[("Banco do Core<br/>histórico e metas")]
```

O [C4 nível 2 da fundação](../ARCHITECTURE.md) inclui RF02, RF05 e os limites de implantação. O ensaio individual acessa os serviços em loopback.

## Sequência RAG

```mermaid
sequenceDiagram
    participant U as Navegador
    participant A as Spring AI
    participant C as Core
    participant V as Índice vetorial
    participant O as Ollama
    U->>A: POST /api/af/recomendacoes com Bearer
    A->>A: Valida escopo, aluno, objetivo e limite
    A->>C: Consulta contexto com credencial técnica e Bearer delegado
    C-->>A: Catálogo e IDs de conclusões
    opt Primeira consulta após inicialização
        A->>O: Calcula embeddings dos trechos
        A->>V: Indexa documentos por ID determinístico
    end
    A->>V: Busca por similaridade do embedding do objetivo
    V->>O: Calcula embedding da consulta
    V-->>A: Trechos acima do limiar
    A->>A: Confere catálogo e exclui conclusões
    alt Evidência elegível
        A->>O: Gera justificativas e referências
        O-->>A: Candidatos estruturados
        A->>A: Valida curso, limite e referências
        A-->>U: FUNDAMENTADO ou SEM_EVIDENCIA
    else Sem evidência
        A-->>U: 200 SEM_EVIDENCIA
    end
    U->>A: Consulta trecho sintético pela referência
```

## Sequência de autorização humana

```mermaid
sequenceDiagram
    participant U as Colaborador
    participant A as Spring AI
    participant O as Ollama
    participant P as Banco da IA
    participant C as Core
    U->>A: POST /api/af/agente/planejar
    A->>C: Lê contexto com delegação
    A->>O: Oferece consultar_contexto
    O-->>A: Tool call
    A->>A: Valida nome e argumentos
    A->>O: Entrega contexto reduzido da ferramenta
    O-->>A: Sugere curso
    A->>P: Persiste proposta elegível e expiração
    A-->>U: 201 com proposta pendente
    U->>A: POST decisão, versão e Idempotency-Key
    A->>P: Valida titular e registra decisão atomicamente
    alt Recusa
        A-->>U: RECUSADA
    else Autorização
        A->>C: POST efeito com delegação, HMAC e acaoId
        C->>C: Valida autorização e grava efeito com chave única
        C-->>A: metaId estável
        A->>P: Registra resultado e instante
        A-->>U: EXECUTADA
    end
```

Se o Core falhar, a decisão permanece `AUTORIZADA`. A mesma chave retoma a execução ou recupera um efeito já confirmado. O Core só cria efeitos dentro da validade e revalida o titular e a assinatura em cada chamada.

## ADR — serviço de IA e controle de efeitos

**Contexto.** O Estudo de Caso 1 pede RAG e orientação com autorização. Cadastro, catálogo e histórico pertencem ao Core, e o runtime de modelos tem latência e ciclo de falha próprios.

**Decisão.** Isolar Spring AI 1.1.8 em Spring Boot 3.5.15. Usar BGE-M3 e Qwen2.5 no Ollama, com corpus sintético permitido. Chamar o Core por REST. Persistir decisões no Spring AI e efeitos no Core, vinculados por uma autorização assinada.

**Justificativa.** A combinação resolve a compatibilidade do BOM sem trocar a versão do Core. O isolamento permite que o Core continue disponível quando a IA cair. O backend confere a saída do modelo contra o catálogo e os trechos recuperados e controla a execução após autorização.

**Consequências.** A solução opera dois bancos lógicos. O índice local é recomposto no primeiro uso. A persistência vetorial requer PostgreSQL com pgvector. Recuperação de uma execução interrompida depende da retentativa com a mesma chave. Ver [ADR da fundação](../../adr/ADR-007.md).
