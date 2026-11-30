# Evidências de RF03 e RF04

Execução em Windows, em 29/11/2026. Git confirmou o merge do PR #2 em `origin/main` no commit `8a8eb32063f0379565f01a26218c08226799f484`. O baseline do Core aprovou 90 testes e o gate JaCoCo antes das mudanças da fase individual.

## Suítes automatizadas

| Comando | Resultado |
| --- | --- |
| Maven 3.9.16, `clean verify`, na raiz | 102 testes aprovados. JaCoCo atingiu o gate original de 100% de linhas, branches e instruções por classe. |
| Maven 3.9.16, `-f services/spring-ai/pom.xml clean verify` | 14 testes aprovados. Versões Spring Boot 3.5.15 e Spring AI 1.1.8 resolvidas. |
| `python -m pytest services/ia/tests services/integracoes/tests scripts/b1/tests -q` | 19 testes aprovados. |
| `python -m pytest -q` em `services/ml`, com `requirements-dev.txt` | 8 testes aprovados. 7 advertências de dependências. |
| `node --check src/main/resources/static/af/ia/orientacao.js` | Sintaxe aprovada. |
| `node services/spring-ai/scripts/test_ui.cjs` | Chrome 154.0.8037.93 a 1280 e 390 px. Oito chamadas simuladas, com carregamento, JWT mascarado, teclado, validação do campo, fontes, autorização, recusa, mesma chave após falha transitória, vazio e indisponibilidade. |

As suítes Maven executaram no JDK 25.0.4.1 com alvo Java 17. Os testes do Spring AI usam embeddings controlados e respostas de chat simuladas. Exercitam busca vetorial, filtro de curso existente e elegível, fontes recuperadas, contexto insuficiente, falha do provedor, execução da ferramenta Spring AI, rejeição de chamada indevida e o contrato HTTP. Os testes de decisão e Core verificam titularidade, parâmetros alterados, expiração, recusa, concorrência, idempotência e retomada.

O teste de interface usa Playwright e aceita `AF_PLAYWRIGHT` para indicar o caminho da biblioteca e `AF_CHROME_EXECUTABLE` para indicar uma instalação de Chrome. A auditoria estática estrita sinalizou oito itens nas páginas legadas e dois falsos positivos na nova página. O navegador confirmou que **Mostrar** alterna a visibilidade do JWT e que a folha de estilo aplica `resize: none` ao objetivo.

## Ensaio nativo com modelos reais

Core e Spring AI rodaram no Temurin 17.0.21.1, com Ollama 0.40.19 em loopback e bancos H2 em arquivo temporário. A [saída JSON Lines](ensaio-nativo-java17.jsonl) contém dados sintéticos, resultados e portas. O teste confirma que a ferramenta de leitura foi solicitada, pois o backend só retorna proposta depois de validar e executar o tool call.

```powershell
python services/spring-ai/scripts/test_lab.py --ollama C:/caminho/ollama.exe --models C:/caminho/modelos
```

- Com `bge-m3` e `qwen2.5:3b`, a recomendação retornou `FUNDAMENTADO` para `Testes Automatizados`. A referência `guia-qa/1/guia-qa-1` foi conferida pela API de fontes.
- O agente propôs uma ação pendente. A autorização foi persistida durante a indisponibilidade do Core. Após reiniciar Core e Spring AI, a repetição com a mesma chave registrou uma meta e consultas seguintes devolveram o mesmo `metaId`.
- Depois da conclusão do curso, o aluno recebeu `SEM_EVIDENCIA`. Com Ollama interrompido, a recomendação devolveu `503 MODELO_INDISPONIVEL`. O Core ainda respondeu ao catálogo após a parada do Ollama e do Spring AI.
- O ensaio fecha os processos que iniciou e verifica as portas temporárias.

A avaliação integrada com Docker, PostgreSQL e pgvector segue pendente. A execução de worker e broker durante falhas e a medição RNF01 sob carga pelo gateway estão no [guia de integração](../INTEGRACAO-COMPOSE-GATEWAY.md).
