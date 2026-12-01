# Validação da AF no computador do Gabriel

Execute a partir da raiz em PowerShell, com Docker Desktop iniciado e configurado para contêineres Linux. O projeto de validação deve ter volumes próprios e a porta local 8088 livre. Combine a disponibilização do conteúdo de integração com Higor antes do checkout.

```powershell
git fetch origin
git switch af/final-integration
git status --short --branch
git rev-parse HEAD
docker version
docker info
docker compose version
```

Se a branch existir apenas no remoto, use `git switch -c af/final-integration --track origin/af/final-integration`. Enquanto a integração estiver sem publicação, será necessário obter o patch autorizado com os arquivos novos. O SHA sozinho identifica a base e o status deve identificar qualquer patch local aplicado.

## Inicialização limpa

Em um terminal, escolha um nome único, por exemplo `skillpath-af-qa-20261130`. Use o mesmo nome em um segundo terminal para todos os comandos de diagnóstico.

```powershell
$env:COMPOSE_PROJECT_NAME = "skillpath-af-qa-20261130"
docker compose config --quiet
docker compose up --build
```

A validação do requisito de execução começa no comando `up --build`. Nenhum build, seed, treinamento inicial ou pull de modelo deve ser feito manualmente. Cronometre do início do comando até o gateway responder e até Spring AI estar saudável. Registre build, download e indexação conforme os timestamps. Os inicializadores `credentials`, `ml-init` e `ollama-init` devem terminar com código 0.

No segundo terminal:

```powershell
$env:COMPOSE_PROJECT_NAME = "skillpath-af-qa-20261130"
docker compose ps -a
docker compose images
docker stats --no-stream $(docker compose ps -q)
docker compose exec -T ollama ollama list
docker compose exec -T rabbitmq rabbitmqctl list_exchanges name type durable
docker compose exec -T rabbitmq rabbitmqctl list_queues name durable messages_ready messages_unacknowledged
docker compose exec -T db psql -X -U postgres -d skillpath_ai -c "SELECT extname, extversion FROM pg_extension WHERE extname='vector'; SELECT vector_dims(embedding), count(*) FROM rag.af_corpus_vectors GROUP BY 1;"
docker compose exec -T app cat /run/af/af.lab.ana-password
docker compose exec -T app cat /run/af/af.lab.bia-password
```

Use a saída dos dois últimos comandos apenas no login. Guarde as demais saídas em arquivos de evidência, com amostras de recursos durante startup, repouso, RAG e carga. Registre CPU, RAM reservada ao Docker, espaço em disco e uso dos contêineres. Valide que só o gateway publica porta e que o tamanho do vetor é **1.024**.

## Aplicação e persistência

1. Abra [SkillPath AI](http://127.0.0.1:8088), autentique como `ana` e siga o [roteiro RF01–RF05](apresentacao/DEMONSTRACAO.md). Teste também com `bia`, que acessa os próprios fluxos AF e recebe `403` nas APIs de gestão.
2. Rode o ensaio de API e recuperação abaixo. O script usa loopback e um projeto QA explicitamente indicado. As senhas são lidas do terminal sem eco. O arquivo registra estados sintéticos e resultados conforme cada etapa completa.
3. Na interface, consulte um curso cadastrado, um job concluído e uma decisão autorizada. Capture telas com dados sintéticos e credenciais fora do quadro.
4. Encerre com `docker compose down` e inicie novamente com `docker compose up --build` com o mesmo nome. Anote o tempo com cache, confirme estado dos jobs e histórico, confira vetores e compare a saída de `ollama list`. Repita uma aprovação com a chave anterior antes de recarregar a página ou use a repetição automatizada. Os volumes devem sobreviver ao encerramento.

```powershell
python scripts/af/validar_gateway.py --project skillpath-af-qa-20261130 --output docs/af/evidencias/integracao-final/gateway-e-rnf02.json
python services/ml/scripts/load_test_rnf01.py --output docs/af/evidencias/integracao-final/rnf01-gateway.json
```

### Cenários RNF02

O script interrompe primeiro `ml` e `ml-worker`, solicita treinamento, registra HTTP 202, o job e `QUEUED`, e restabelece ambos. Ele acompanha o estado até `COMPLETED`, confere a nova versão pela inferência, repete a mesma chave e verifica a quantidade de modelos. Depois repete com RabbitMQ parado, consulta a outbox ainda pendente no PostgreSQL e confirma a publicação e a conclusão após a retomada. Os serviços interrompidos são religados após cada cenário, inclusive se uma asserção falhar.

Para ver os estados ao vivo, use a página de treinamentos e `docker compose exec -T rabbitmq rabbitmqctl list_queues name messages_ready messages_unacknowledged`. Consulte apenas as tabelas acadêmicas de job e outbox ao coletar evidências. Ante uma falha, anote o comando, etapa, status, horário e a mensagem sanitizada.

### Carga RNF01

Execute com os demais serviços estáveis, sem outra carga concorrendo pelo CPU. O script aquece a classificação com uma chamada autenticada, inicia 300 usuários por barreira e envia 900 requisições de inferência real. Ele mede p50, p95, p99, duração, throughput, erros e versão do modelo. Confirme o alvo `http://127.0.0.1:8088/api/af/competencias/classificar` e anexe os recursos do Docker e do gerador. Repita sob as mesmas condições se ajustar workers, heap ou recursos do Docker. A meta é de pelo menos 95% de respostas bem-sucedidas em até 2 s. O critério do script também exige zero erros no ensaio.

### Encerramento e compartilhamento

```powershell
docker compose ps -a
docker compose down
docker compose ps
Get-NetTCPConnection -LocalPort 8088 -State Listen -ErrorAction SilentlyContinue
```

Compartilhe SHA, estágio, evidências sanitizadas, tempos, recursos, códigos HTTP, IDs sintéticos e resultados. Exclua saídas dos comandos de senhas, `Set-Cookie`, tokens Bearer, AMQP URLs, dumps e conteúdo pessoal.

## Banco da AC2

O Compose anterior usava PostgreSQL 15 Alpine em `postgres_data`. A AF provisiona um volume dedicado `af_postgres_data` sobre PostgreSQL 15 Debian com pgvector. Um checkout limpo usa o volume novo. Para levar dados de um laboratório anterior, preserve o volume de origem, exporte logicamente as tabelas da aplicação em uma instância funcional do Compose antigo, verifique o dump e restaure em banco isolado da AF usando o papel `skillpath_core`, com ownership e ACL antigos omitidos. Preserve as seeds da AF apenas se não houver colisão com IDs no backup. Valide sequências, collation e totais antes de selecionar os dados para a avaliação. Evite reutilizar diretamente o diretório físico de Alpine em Debian. A restauração do legado requer autorização própria e ensaio com cópia.
