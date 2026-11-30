# RF03 e RF04 — recomendações e orientação

O serviço [Spring AI](../../../services/spring-ai/pom.xml) recupera trechos institucionais e gera recomendações com fontes. O agente propõe uma meta de estudo. O Core registra o efeito após decisão explícita do titular.

## Executar e demonstrar

Na raiz do repositório, valide os dois projetos Maven.

```powershell
.\mvnw.cmd clean verify
.\mvnw.cmd -f services/spring-ai/pom.xml clean verify
```

Com o Ollama portátil e os modelos já baixados, execute o ensaio nativo. O script usa credenciais e bancos temporários e encerra os processos que inicia.

```powershell
python services/spring-ai/scripts/test_lab.py --ollama C:/caminho/ollama.exe --models C:/caminho/modelos
```

Para demonstrar manualmente, configure as variáveis do [guia de integração](INTEGRACAO-COMPOSE-GATEWAY.md), inicie Ollama e execute os JARs locais em terminais dedicados.

```powershell
java -jar target/devops-0.0.1-SNAPSHOT.jar --spring.profiles.active=lab --af.training.dispatch.enabled=false
$env:AF_IA_DATASOURCE_URL = 'jdbc:h2:file:./infra/.runtime/skillpath-ia'
java -jar services/spring-ai/target/spring-ai-1.0.0-SNAPSHOT.jar
```

Cadastre um aluno sintético em `POST /api/alunos` e o curso `Testes Automatizados` em `POST /api/cursos`, ambos no Core. Também há fontes para `Fundamentos de Java` e `DevOps e Integração Contínua`. Um operador que tenha configurado a chave de laboratório pode emitir um JWT para o aluno de teste. Substitua o ID e titular pelos da demonstração.

```powershell
.\services\spring-ai\scripts\New-LabToken.ps1 -AlunoId 1 -Titular aluno-1
```

Cole o JWT em `http://127.0.0.1:8081/af/ia/index.html`. Use **Melhorar práticas de testes automatizados com JUnit e cenários de regressão** como objetivo. Confira a fonte clicável, proponha um plano e registre a decisão na tela. Ao concluir a demonstração, encerre cada processo iniciado no seu terminal.

## Matriz de critérios

| Critério | Implementação e aceite |
| --- | --- |
| RF03 · Ingestão e recuperação | Corpus sintético de três documentos com dois trechos cada. Separação por parágrafos, embeddings Ollama e busca Spring AI por similaridade. |
| RF03 · Fontes e catálogo | IDs do Core, vínculo entre trecho e curso, exclusão de conclusões e consulta da referência versionada. |
| RF03 · Histórico legado | Conclusões novas registram ID. Nomes legados com um único correspondente são resolvidos. Nomes sem correspondência ou homônimos ficam sem ID inferido. |
| RF03 · Contexto e indisponibilidade | `200 SEM_EVIDENCIA` quando faltam trechos elegíveis. Erros de dependência em `application/problem+json`. |
| RF04 · Ferramenta de leitura | O Spring AI executa `consultar_contexto` com escopo e aluno validados. Uma rodada de ferramenta e uma chamada final do modelo. |
| RF04 · Decisão | Proposta durável por 15 minutos, decisão explícita com versão e chave, auditoria e registro de resultado. |
| RF04 · Idempotência | O Core valida HMAC e grava o efeito com chave única `acaoId`. A repetição legítima devolve a meta original. |
| Compatibilidade | APIs usam a identidade HS256 compartilhada. A emissão e navegação comuns exigem coordenação de integração. |
| Infraestrutura | Perfil de memória validado no ensaio nativo. Docker, PostgreSQL e pgvector aguardam execução integrada. |

## Segurança

- A API valida algoritmo, assinatura, emissor, audiência, validade, escopo e aluno. O token de laboratório carrega o vínculo assinado pelo emissor. O Core revalida o JWT delegado, a credencial técnica e a existência do aluno.
- O modelo recebe apenas catálogo elegível, trechos recuperados e total de conclusões na ferramenta. O servidor restringe o nome da ferramenta e exige argumentos vazios. O navegador insere a saída gerada como texto.
- O corpus é sintético e foi escrito para o exercício. A referência inclui documento, versão e parágrafo. A validação confirma a origem e elegibilidade de cada trecho. A adequação semântica da justificativa segue sujeita a revisão humana.
- O backend executa a escrita após persistir a decisão. O HMAC vincula titular, ação, versão, aluno, tipo, hash do parâmetro e expiração. Os parâmetros propostos são imutáveis. Ações de outro titular retornam `404`.
- `ia_acao` guarda proposta, titular, chave, decisão, horários e resultado. `af_meta_estudo` guarda a meta, a chave de execução e a impressão digital da autorização. Definir a política de retenção ao integrar.

Consulte a [arquitetura e ADR](ARQUITETURA.md), o [guia de integração](INTEGRACAO-COMPOSE-GATEWAY.md), as [evidências](evidencias/README.md) e o [roteiro de defesa](GUIA-DEFESA-ORAL.md). A referência acadêmica é o Estudo de Caso 1 de `AF_Facens_v3.pdf`, páginas 1 a 3, em conjunto com os [contratos da fundação](../CONTRACTS.md).
