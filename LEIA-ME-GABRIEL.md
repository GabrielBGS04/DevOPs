# SkillPath AI · entrega para Gabriel

O ZIP contém **53 arquivos de integração** e **2 arquivos de entrega**. Os caminhos partem da raiz do repositório. A referência é a `main` na SHA `706a5512536434ddde9eddb6d1aeedfd0023a319`. A branch de origem é `af/final-integration`.

**Contribuições.** Gabriel Baldi implementou RF02 e RF05. Higor Aranda implementou RF03 e RF04 e ficou responsável pela preparação inicial da integração do Prompt 05. Gabriel assumirá a validação no Docker, as correções dessa etapa e a publicação no GitHub. Preserve a autoria das contribuições já registradas no histórico e mantenha essa divisão na descrição do PR.

## 1. Atualize a main e prepare a branch

Guarde o ZIP em uma pasta fora do checkout. Na raiz do repositório, confirme que o estado de trabalho está limpo antes de trocar de branch.

```powershell
git status --short
git switch main
git pull --ff-only origin main
git rev-parse HEAD
git switch -c af/final-integration
```

Se `af/final-integration` já existir, confira a base e o trabalho que ela contém com `git branch -v` e `git log --oneline main..af/final-integration`. Use a branch existente somente depois de confirmar que ela está atualizada e apta a receber os arquivos. Preserve qualquer trabalho já presente.

## 2. Confira e aplique o pacote

Execute na raiz do repositório. O exemplo considera o ZIP na pasta Downloads. Ajuste o caminho conforme o local onde ele foi salvo.

```powershell
$zip = Join-Path $env:USERPROFILE 'Downloads/SkillPath-AI-Integracao-Final.zip'
$lab = Join-Path ([IO.Path]::GetTempPath()) ('skillpath-entrega-' + [guid]::NewGuid().ToString('N'))
Expand-Archive -LiteralPath $zip -DestinationPath $lab
$manifesto = Get-Content -LiteralPath (Join-Path $lab 'MANIFESTO-INTEGRACAO.json') -Raw -Encoding utf8 | ConvertFrom-Json
$repo = (git rev-parse --show-toplevel).Trim()

if ((git branch --show-current).Trim() -ne 'af/final-integration' -or (git status --porcelain)) {
    throw 'Abra a branch af/final-integration com o checkout limpo antes de aplicar.'
}

git merge-base --is-ancestor $manifesto.baseSha HEAD
if ($LASTEXITCODE -ne 0) { throw 'A base do pacote não está no histórico atual.' }

$afetados = @($manifesto.arquivos | ForEach-Object { $_.caminho })
$sobreposicoes = @(git diff --name-only $manifesto.baseSha HEAD -- $afetados)
if ($LASTEXITCODE -ne 0) { throw 'Falha ao comparar os caminhos com a base.' }
if ($sobreposicoes.Count -gt 0) {
    $sobreposicoes
    throw 'A main avançou nesses caminhos. Compare e reconcilie as alterações antes de copiar.'
}

foreach ($item in $manifesto.arquivos) {
    $origem = Join-Path $lab $item.caminho
    $hash = (Get-FileHash -LiteralPath $origem -Algorithm SHA256 -ErrorAction Stop).Hash
    if ($hash -ne $item.sha256) { throw "SHA-256 incorreto em $($item.caminho)" }
}

foreach ($item in $manifesto.arquivos) {
    $destino = Join-Path $repo $item.caminho
    New-Item -ItemType Directory -Path (Split-Path -Parent $destino) -Force -ErrorAction Stop | Out-Null
    Copy-Item -LiteralPath (Join-Path $lab $item.caminho) -Destination $destino -Force -ErrorAction Stop
}

git status --short --untracked-files=all
git -c core.safecrlf=false diff --check
git -c core.safecrlf=false diff --stat
```

A aplicação copia somente os caminhos de `arquivos` no manifesto. `LEIA-ME-GABRIEL.md` e `MANIFESTO-INTEGRACAO.json` servem para a entrega. A lista `removidos` está vazia. O temporário do Word que aparecia excluído no checkout de origem foi desconsiderado. Após concluir a revisão, descarte a pasta temporária de extração.

## 3. Revise e valide no Docker

1. Revise `docker-compose.yml`, `infra/gateway/default.conf`, os scripts de `infra/af/`, a sessão demonstrativa e o roteamento do Core, ML e Spring AI. Confira também os testes e as evidências enumerados pelo manifesto. `git diff` mostra os arquivos rastreados e `git status --short --untracked-files=all` lista os novos.
2. Use Docker Desktop com contêineres Linux. Execute `docker version` e `docker compose version`. Escolha um nome próprio de projeto Compose para separar redes e volumes da validação e confirme que a porta local 8088 está livre.
3. Execute `docker compose config --quiet` e `docker compose up --build`. Acesse [SkillPath AI](http://127.0.0.1:8088). Siga os passos de autenticação, PostgreSQL/pgvector, modelos, fluxos RF01–RF05 e coleta de evidências no guia `docs/af/VALIDACAO-GABRIEL.md`.
4. Meça RNF01 pelo gateway e execute as interrupções controladas de ML e RabbitMQ para RNF02. Registre o resultado de cada gate, incluindo falhas, tempos e uso de recursos. Revise o relatório `docs/af/evidencias/integracao-final/README.md` e as contagens em `docs/af/evidencias/integracao-final/testes.json` para comparar com o que já foi exercitado nativamente.
5. Faça os ajustes pertinentes na sua branch. Repita o cenário que falhou e os testes afetados, atualize os relatórios e encerre o projeto de validação com `docker compose down`. Preserve os volumes de que precisar para demonstrar persistência.

## 4. Publique depois da revisão

Na sua branch, selecione os arquivos da integração e os ajustes de validação. Confira `git diff --cached --check` e `git diff --cached --stat`. Faça o commit como autor do seu trabalho e publique a branch `af/final-integration`. Abra um Pull Request com base `main`, descreva as contribuições iniciais e as correções da validação e anexe as evidências Docker, RNF01 e RNF02. Use dados sintéticos e mantenha credenciais, cookies, bancos locais, modelos e caches fora do PR.
