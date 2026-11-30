# Integração de RF03 e RF04

## Build e saúde

Use a raiz do checkout como contexto. O Dockerfile copia o módulo Maven e os arquivos da interface.

```powershell
docker build -f services/spring-ai/Dockerfile -t skillpath-spring-ai:rf03-rf04 .
```

O serviço local escuta em `127.0.0.1:8081`. A imagem escuta em `0.0.0.0:8081` na rede interna. Use `/actuator/health/liveness` para o processo e `/actuator/health/readiness` para verificar também a conexão com o banco de decisões. O estado do modelo aparece nas chamadas de IA, com `503` para indisponibilidade ou `504` por prazo excedido.

## Configuração

| Variável | Uso e valor de laboratório |
| --- | --- |
| `AF_IA_BIND`, `AF_IA_PORT` | `127.0.0.1` e `8081` no host. |
| `AF_IA_CORE_URL` | `http://127.0.0.1:8080` local ou `http://app:8080` no Compose. |
| `AF_AUTH_JWT_SECRET` | Chave HS256 aleatória de pelo menos 32 bytes. Compartilhar entre emissor, Core e Spring AI. |
| `AF_AUTH_ISSUER`, `AF_AUTH_AUDIENCE` | Padrões `skillpath-af` e `skillpath-api`. Configuração igual no emissor e nos dois serviços. |
| `AF_IA_INTERNAL_TOKEN` | Credencial técnica privada aleatória de pelo menos 32 bytes. Mesmo valor no Core e no Spring AI. |
| `AF_IA_APPROVAL_SECRET` | Chave de HMAC exclusiva de pelo menos 32 bytes. Mesmo valor no Core e no Spring AI. |
| `AF_IA_DATASOURCE_URL`, `AF_IA_DATASOURCE_USERNAME`, `AF_IA_DATASOURCE_PASSWORD` | Banco do Spring AI. Por padrão H2 em arquivo `./data/skillpath-ia`, usuário `sa`. Usar PostgreSQL com credenciais próprias no Compose. |
| `OLLAMA_BASE_URL` | `http://127.0.0.1:11434` local ou `http://ollama:11434` no Compose. |
| `OLLAMA_CHAT_MODEL`, `OLLAMA_EMBEDDING_MODEL` | `qwen2.5:3b` para chat e ferramentas e `bge-m3` para 1.024 dimensões. |
| `AF_IA_MODEL_TIMEOUT` | Leitura por chamada do provedor. Padrão `75s`. |
| `SPRING_PROFILES_ACTIVE` | `pgvector` ativa persistência vetorial. O perfil padrão usa memória. |
| `AF_RAG_PGVECTOR_DIMENSIONS`, `AF_RAG_PGVECTOR_SCHEMA`, `AF_RAG_PGVECTOR_INITIALIZE_SCHEMA` | Padrões `1024`, `public`, `false`. Tabela `af_corpus_vectors`. |
| `AF_RAG_TOP_K`, `AF_RAG_SIMILARITY_THRESHOLD` | Padrões `8` e `0.56`. |

Provisionar o esquema da IA, extensões PostgreSQL necessárias ao pgvector e permissões específicas. Usar `currentSchema` no JDBC para `ia_acao` e alinhar `AF_RAG_PGVECTOR_SCHEMA` se as tabelas usarem o mesmo esquema. A inicialização automática do pgvector exige usuário autorizado. No perfil local da imagem, montar `/app/data` para preservar ações. Em PostgreSQL, usar volume e provisionamento próprios.

```powershell
ollama pull bge-m3
ollama pull qwen2.5:3b
```

Persistir modelos em `/root/.ollama` no contêiner e testar a inicialização após o download. Os artefatos baixados ocuparam cerca de 3,1 GB. O ensaio usou CPU em host de 7,7 GiB, heap de 256 MiB no Spring AI e um modelo carregado por vez no Ollama. Medir pico de RAM e tempo de inicialização com a pilha completa. Ao trocar o modelo de embeddings, alinhar dimensões e indexar em esquema compatível.

## Gateway e navegação

| Superfície | Destino |
| --- | --- |
| `/af/ia/index.html` e arquivos adjacentes | Core. O JAR Spring AI também serve a tela para a demonstração direta. |
| `POST /api/af/recomendacoes` | `spring-ai:8081`. |
| `POST /api/af/agente/planejar` e `POST /api/af/agente/acoes/{id}/autorizar` | `spring-ai:8081`. |
| `GET /api/af/fontes/{documentoId}/{versao}/{trechoId}` | `spring-ai:8081`. Corpus público sintético. |
| Competências e treinamentos | Core conforme contratos de RF02/RF05. |
| `/internal/` | Resposta `404` no gateway. Acesso por rede interna e credencial própria. |

Adicionar **Orientação de estudos** na página inicial com destino `/af/ia/index.html`. Encaminhar `Authorization` e `Idempotency-Key` e gerar `X-Request-Id` na entrada. Descartar cabeçalhos técnicos vindos do navegador. Alinhar o timeout das rotas de IA aos tempos medidos. Restringir publicação das portas internas.

## Pendências

- Coordenar a troca do gerador de tokens legado da interface ML por emissão fora do navegador. A chave demonstrativa publicada no HTML é rejeitada. A tela permite colar um JWT válido com escopo RF02/RF05.
- Definir o emissor e o vínculo `sub` → aluno definitivos. No laboratório, o vínculo é certificado pelo emissor no JWT. O Core verifica a existência do aluno.
- Integrar gateway, Compose raiz, RabbitMQ, worker, Ollama, PostgreSQL, pgvector e volumes. Testar reinícios e persistência no ambiente integrado.
- Medir RNF01 no gateway sob 300 usuários. O PR #2 registra p95 de **9.600,96 ms**, acima da meta de 2.000 ms.
- Comprovar RNF02 com parada real de worker e broker, aceitação do treinamento e retomada sem duplicidade.
- Fechar README C4 definitivo e servir Vue legado localmente quando viável. A tela RF03/RF04 usa arquivos locais.
