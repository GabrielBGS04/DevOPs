const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const { chromium } = require(process.env.AF_PLAYWRIGHT || "playwright");
const root = path.resolve(__dirname, "../../../src/main/resources/static/af/ia");
const origin = "http://127.0.0.1:32765";
const acaoId = "826bda15-cb69-4126-b242-2d8b5fe4e95c";
const metaId = "9a6afe07-01e5-429c-a001-fac1f9be1c9e";
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));

(async () => {
  const browser = await chromium.launch({ executablePath: process.env.AF_CHROME_EXECUTABLE, headless: true });
  try {
    const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
    const errors = [];
    const calls = [];
    let recomendacao = "sucesso";
    let decisao = "transitoria";
    page.on("pageerror", error => errors.push(error.message));
    await page.route(origin + "/**", async route => {
      const req = route.request();
      const pathname = new URL(req.url()).pathname;
      if (pathname.startsWith("/af/ia/")) {
        const file = pathname.split("/").at(-1);
        const mime = { "index.html": "text/html", "orientacao.js": "application/javascript", "orientacao.css": "text/css" };
        if (Object.hasOwn(mime, file)) return route.fulfill({ contentType: mime[file] + "; charset=utf-8", body: fs.readFileSync(path.join(root, file)) });
      }
      if (req.method() !== "POST") return route.abort();
      const input = req.postDataJSON();
      calls.push([pathname, req.headers()["idempotency-key"], input]);
      assert.equal(req.headers().authorization, "Bearer fixture.jwt.browser");
      if (pathname.endsWith("/recomendacoes")) {
        assert.equal(input.alunoId, 7);
        await delay(300);
        if (recomendacao === "vazio") return route.fulfill({ json: { status: "SEM_EVIDENCIA", recomendacoes: [] } });
        if (recomendacao === "falha") return route.fulfill({ status: 503, json: { code: "MODELO_INDISPONIVEL", requestId: "ui-test" } });
        return route.fulfill({ json: { status: "FUNDAMENTADO", recomendacoes: [{ cursoId: 12, justificativa: "Estruture cenários de regressão com JUnit.", fontes: [{ documentoId: "guia-qa", versao: "1", trechoId: "guia-qa-1" }] }] } });
      }
      if (pathname.endsWith("/planejar")) {
        assert.equal(Object.hasOwn(input, "limite"), false);
        return route.fulfill({ status: 201, json: { planoId: "fixture-plan", acoes: [{ acaoId, versao: 1, tipo: "REGISTRAR_META_ESTUDO", efeito: "Registrar a meta de estudar o curso selecionado", parametros: { cursoId: 12 }, expiraEm: "2026-12-01T14:30:00Z", status: "PENDENTE_AUTORIZACAO" }] } });
      }
      assert.equal(pathname, "/api/af/agente/acoes/" + acaoId + "/autorizar");
      if (decisao === "transitoria") return route.fulfill({ status: 503, json: { code: "CORE_INDISPONIVEL" } });
      if (input.decisao === "RECUSAR") return route.fulfill({ json: { acaoId, status: "RECUSADA" } });
      return route.fulfill({ json: { acaoId, status: "EXECUTADA", resultado: { metaId } } });
    });
    await page.goto(origin + "/af/ia/index.html");
    await page.keyboard.press("Tab");
    assert.equal(await page.locator(":focus").innerText(), "Ir para o conteúdo");
    await page.locator("#recomendar").click();
    assert.equal(await page.locator(":focus").getAttribute("id"), "objetivo");
    await page.locator("#objetivo").fill("Melhorar testes automatizados");
    assert.equal(await page.locator("#objetivo").evaluate(field => getComputedStyle(field).resize), "none");
    await page.locator("#aluno").fill("7");
    await page.locator("#token").fill("fixture.jwt.browser");
    assert.equal(await page.locator("#token").getAttribute("type"), "password");
    await page.getByRole("button", { name: "Mostrar token de acesso" }).click();
    assert.equal(await page.locator("#token").getAttribute("type"), "text");
    await page.getByRole("button", { name: "Ocultar token de acesso" }).click();
    assert.equal(await page.locator("#token").getAttribute("type"), "password");
    await page.locator("#recomendar").click();
    await page.waitForFunction(() => document.querySelector("#recomendacoes-estado").textContent.includes("Buscando"));
    await page.getByText("Estruture cenários de regressão com JUnit.").waitFor();
    assert.equal(await page.getByRole("link", { name: /guia-qa-1/ }).getAttribute("href"), "/api/af/fontes/guia-qa/1/guia-qa-1");
    await page.locator("#planejar").click();
    await page.getByRole("button", { name: "Autorizar ação" }).click();
    await page.getByRole("button", { name: "Repetir autorização" }).waitFor();
    decisao = "sucesso";
    await page.getByRole("button", { name: "Repetir autorização" }).click();
    await page.getByText("Meta registrada · " + metaId).waitFor();
    const tentativas = calls.filter(([route]) => route.endsWith("/autorizar"));
    assert.equal(tentativas.length, 2);
    assert.equal(tentativas[0][1], tentativas[1][1]);
    assert.match(tentativas[0][1], /^[0-9a-f-]{36}$/);
    await page.setViewportSize({ width: 390, height: 900 });
    await page.locator("#planejar").click();
    await page.getByRole("button", { name: "Recusar ação" }).click();
    await page.getByText("Ação recusada. A meta não foi registrada.").waitFor();
    recomendacao = "vazio";
    await page.locator("#recomendar").click();
    await page.getByText(/não tem evidência suficiente/).waitFor();
    recomendacao = "falha";
    await page.locator("#recomendar").click();
    await page.getByText(/MODELO_INDISPONIVEL/).waitFor();
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), 390);
    assert.equal(await page.evaluate(() => localStorage.length + sessionStorage.length), 0);
    assert.deepEqual(errors, []);
    console.log(JSON.stringify({ browser: browser.version(), viewports: [1280, 390], calls: calls.length,
      checks: ["keyboard", "validation", "textarea resize disabled", "masked JWT", "loading", "source URL", "success",
        "transient retry same key", "refusal", "no evidence", "503", "no horizontal scroll", "no local/session storage"] }));
  } finally {
    await browser.close();
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
