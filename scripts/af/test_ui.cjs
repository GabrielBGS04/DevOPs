const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const { chromium } = require(process.env.AF_PLAYWRIGHT || "playwright");

async function main() {
  const base = process.env.AF_UI_BASE_URL || "http://127.0.0.1:8088";
  const senha = process.env.AF_UI_PASSWORD;
  if (!senha) throw new Error("Defina AF_UI_PASSWORD para a identidade sintética ana.");
  const capture = process.env.AF_UI_CAPTURE;
  if (capture) fs.mkdirSync(capture, { recursive: true });
  const browser = await chromium.launch({ executablePath: process.env.AF_CHROME_EXECUTABLE, headless: true });
  try {
    const page = await browser.newPage({ viewport: { width: 1280, height: 960 } });
    const errors = [];
    page.on("pageerror", error => errors.push(error.message));
    if (process.env.AF_UI_NATIVE === "1") {
      // O ensaio nativo entrega o Bearer ao Core como o gateway faria a partir do cookie.
      await page.route(base + "/api/af/**", async route => {
        const url = route.request().url();
        if (new URL(url).pathname.startsWith("/api/af/sessao")) return route.continue();
        const cookie = (await page.context().cookies(url)).find(item => item.name === "skillpath_af");
        const headers = await route.request().allHeaders();
        if (cookie) headers.authorization = "Bearer " + cookie.value;
        return route.continue({ headers });
      });
    }
    await page.goto(base);
    await page.locator("#login").waitFor();
    await page.locator("#login [name=usuario]").fill("ana");
    await page.locator("#login [name=senha]").fill("senha incorreta");
    await page.getByRole("button", { name: "Entrar", exact: true }).click();
    await page.getByText("Usuário ou senha inválidos").waitFor();
    assert.equal(await page.locator("#login [name=senha]").getAttribute("type"), "password");
    await page.getByRole("button", { name: "Mostrar senha" }).click();
    assert.equal(await page.locator("#login [name=senha]").getAttribute("type"), "text");
    await page.getByRole("button", { name: "Ocultar senha" }).click();
    await page.locator("#login [name=senha]").fill(senha);
    await page.getByRole("button", { name: "Entrar", exact: true }).click();
    await page.getByText(/Sessão ativa para Ana/).waitFor();
    if (capture) await page.screenshot({ path: path.join(capture, "inicio-nativo-desktop.png"), fullPage: true });

    const marker = Date.now();
    await page.locator("#cadastro-aluno input").fill("Colaborador QA " + marker);
    await page.getByRole("button", { name: "Cadastrar colaborador" }).click();
    await page.locator("#alunos-lista").getByText("Colaborador QA " + marker, { exact: false }).waitFor();
    await page.locator("#cadastro-curso input").fill("Curso QA " + marker);
    await page.getByRole("button", { name: "Cadastrar curso" }).click();
    await page.locator("#cursos-lista").getByText("Curso QA " + marker, { exact: false }).waitFor();
    const option = async (select, text) => {
      const item = page.locator(select).locator("option").filter({ hasText: text });
      await page.locator(select).selectOption(await item.getAttribute("value"));
    };
    await option("#concluir [name=aluno]", "Colaborador QA " + marker);
    await option("#concluir [name=curso]", "Curso QA " + marker);
    await page.locator("#concluir [name=nota]").fill("8.5");
    await page.getByRole("button", { name: "Salvar e calcular bônus" }).click();
    await page.getByText(/3 cursos extras/).waitFor();
    await page.locator("#notas").getByText("Curso QA " + marker, { exact: false }).waitFor();
    await page.getByRole("button", { name: "Consultar ranking" }).click();
    await page.locator("#ranking-lista").getByText("Colaborador QA " + marker).waitFor();

    await page.goto(base + "/ml.html");
    await page.getByRole("button", { name: "Classificar agora" }).click();
    await page.getByText(/Modelo competencias-v/).waitFor();
    await page.getByRole("button", { name: "Solicitar treinamento", exact: true }).click();
    await page.getByText(/Solicitação aceita/).waitFor();
    await page.getByRole("button", { name: /Detalhes do treinamento/ }).first().click();
    await page.locator("#job-detalhe").getByText(/Dataset competencias-academico/).waitFor();
    await page.getByRole("button", { name: "Solicitar treinamento", exact: true }).click();
    await page.getByText(/Mesma solicitação recuperada/).waitFor();

    await page.setViewportSize({ width: 390, height: 900 });
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), 390);
    if (capture) await page.screenshot({ path: path.join(capture, "ml-nativo-mobile.png"), fullPage: true });
    await page.goto(base + "/af/ia/index.html");
    await page.locator("#orientacao-sessao").getByText(/colaborador #/).waitFor();
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), 390);
    await page.getByRole("button", { name: "Sair", exact: true }).click();
    await page.locator("#login").waitFor();
    assert.equal(await page.evaluate(() => localStorage.length + sessionStorage.length), 0);
    assert.equal((await page.context().cookies()).some(item => item.name === "skillpath_af"), false);
    assert.deepEqual(errors, []);
    console.log(JSON.stringify({ browser: browser.version(), viewports: [1280, 390],
      checks: ["login inválido", "senha mascarada", "sessão entre páginas", "cadastros", "bônus",
        "histórico", "ranking", "inferência real", "job e detalhe", "idempotência HTTP", "logout"] }));
  } finally {
    await browser.close();
  }
}

main().catch(error => { console.error(error); process.exitCode = 1; });
