# Demonstração técnica preliminar

1. Na raiz, execute `docker compose up --build`. Em outro terminal, confirme no `docker compose ps -a` que o gateway e os serviços estão disponíveis e que os inicializadores terminaram com código 0. Acesse [SkillPath AI](http://127.0.0.1:8088).
2. Consulte a senha de `ana` com `docker compose exec -T app cat /run/af/af.lab.ana-password` fora da gravação. Entre pela página inicial. A conta `bia` usa `/run/af/af.lab.bia-password`. Ela permite demonstrar separação entre titulares sem acesso à gestão.
3. **RF01.** Cadastre um colaborador sintético e o curso **Laboratório QA**. Registre nota 8,5 no plano Básico, confira três cursos extras, histórico e ranking. Mantenha **Testes Automatizados**, **Fundamentos de Java** e **DevOps e Integração Contínua** no catálogo para a orientação.
4. **RF02.** Na área de competências, use **JAVA 84**, **DOCKER 42** e **SQL 68** com `ana`. Aponte os níveis, a confiança e a versão ativa devolvida.
5. **RF03.** Use o objetivo **Estruturar testes automatizados de regressão com JUnit** com `ana`. Abra a fonte de **Testes Automatizados** e leia o trecho devolvido. Se o curso já estiver concluído para esse titular, use `bia` ou uma instância de demonstração isolada.
6. **RF04.** Proponha um plano com o mesmo objetivo. Leia a ação, os parâmetros e a expiração. Autorize, confira o ID de meta e consulte a mesma decisão. Em outro plano, recuse e confira o estado. Mostre a verificação de expiração e de acesso de outro titular nas evidências.
7. **RF05.** Solicite treinamento em **Competências e treinamentos**, versão 2 do dataset. Observe o aceite, abra o detalhe e atualize a lista até ver a versão final. Em seguida, repita a classificação para conferir a versão ativa.
8. **RNF02.** Use o [procedimento isolado de recuperação](../VALIDACAO-GABRIEL.md#cenários-rnf02) e as saídas registradas. Mostre exchanges e filas com `docker compose exec -T rabbitmq rabbitmqctl list_queues name durable messages_ready messages_unacknowledged`. Mostre as transições do job e a linha de outbox antes e depois da recuperação.
9. **Arquitetura.** Abra o [C4 de contêineres](../../../README.md#nível-2--contêineres) e o [C4 de componentes](../../../README.md#nível-3--componentes). Passe pelo diagrama Docker e pelas sequências de classificação, treinamento, RAG e agente. Associe os [ASRs](../../../README.md#três-asrs) ao [ADR](../../adr/ADR-007.md).

Arquivos para abrir durante a apresentação:

- [Compose](../../../docker-compose.yml), [gateway](../../../infra/gateway/default.conf), [PostgreSQL](../../../infra/af/postgres-init.sh) e [contratos](../CONTRACTS.md).
- [Caso de uso de classificação](../../../src/main/java/com/example/devops/af/competencia/application/ClassificarCompetenciasUseCase.java), [serviço de treinamento](../../../src/main/java/com/example/devops/af/treinamento/application/TreinamentoService.java) e [worker](../../../services/ml/app/worker.py).
- [Recuperação e modelo](../../../services/spring-ai/src/main/java/com/example/skillpath/ia/model/ModelService.java), [autorização](../../../services/spring-ai/src/main/java/com/example/skillpath/ia/ActionService.java) e [evidências da fase](../evidencias/integracao-final/README.md).
- [Relatório RNF01](../evidencias/integracao-final/README.md#rnf01--diagnóstico-e-medições) e [validação pelo gateway](../VALIDACAO-GABRIEL.md).

Finalize o laboratório com `docker compose down`. Preserve os volumes da demonstração.
