"use strict";

const { node, request, session } = SkillPath;
const element = id => document.getElementById(id);
const competencias = element("comp-lista");
const dataset = element("dataset-versao");
const statuses = { QUEUED: "Em fila", RUNNING: "Em processamento", COMPLETED: "Concluído", FAILED: "Falhou" };
const levels = { INICIANTE: "Iniciante", INTERMEDIARIO: "Intermediário", AVANCADO: "Avançado" };
const codes = ["JAVA", "PYTHON", "SPRING_BOOT", "DEVOPS", "DOCKER", "KUBERNETES", "SQL",
  "TESTES_AUTOMATIZADOS", "ARQUITETURA", "MACHINE_LEARNING", "RABBITMQ", "SEGURANCA"];
const percent = new Intl.NumberFormat("pt-BR", { style: "percent", maximumFractionDigits: 1 });
const date = new Intl.DateTimeFormat("pt-BR", { dateStyle: "short", timeStyle: "short" });
let identity;
let jobKey;
let listVersion = 0;
let detailVersion = 0;

function input(label, control) {
  const wrapper = node("label", label);
  wrapper.append(control);
  return wrapper;
}

function addCompetencia(code, score = "") {
  const row = node("div");
  row.className = "comp-item";
  const select = node("select");
  select.name = "competencia";
  for (const value of codes) {
    const option = node("option", value.replaceAll("_", " "));
    option.value = value;
    select.append(option);
  }
  select.value = code;
  const points = node("input");
  Object.assign(points, { name: "pontuacao", type: "number", min: "0", max: "100", step: "any", value: score, required: true });
  const remove = node("button", "Remover");
  remove.type = "button";
  remove.className = "botao neutro";
  remove.addEventListener("click", () => {
    const next = row.nextElementSibling || row.previousElementSibling;
    row.remove();
    (next?.querySelector("select") || element("comp-adicionar")).focus();
  });
  row.append(input("Competência", select), input("Pontuação", points), remove);
  competencias.append(row);
  return select;
}

function table(columns, rows) {
  const output = node("table");
  const head = output.createTHead().insertRow();
  for (const column of columns) {
    const cell = node("th", column);
    cell.scope = "col";
    head.append(cell);
  }
  const body = output.createTBody();
  for (const row of rows) {
    const tr = body.insertRow();
    row.forEach((item, index) => {
      const cell = tr.insertCell();
      cell.dataset.label = columns[index];
      cell.append(item);
    });
  }
  return output;
}

function submit(formId, stateId, loading, handler) {
  const form = element(formId);
  form.addEventListener("submit", async event => {
    event.preventDefault();
    const button = form.querySelector("button[type=submit]");
    if (button.disabled) return;
    const state = element(stateId);
    state.textContent = loading;
    button.disabled = true;
    try {
      state.textContent = await handler();
    } catch (error) {
      state.textContent = error.message;
    } finally {
      button.disabled = false;
    }
  });
}

addCompetencia("JAVA", 84);
addCompetencia("DOCKER", 42);
addCompetencia("SQL", 68);
element("comp-adicionar").addEventListener("click", () => {
  const used = new Set(Array.from(competencias.querySelectorAll("select"), control => control.value));
  addCompetencia(codes.find(code => !used.has(code)) || codes[0]).focus();
});

submit("classificacao", "classificacao-estado", "Classificando…", async () => {
  const scores = [...competencias.querySelectorAll("input")];
  let firstInvalid;
  for (const control of scores) {
    control.setAttribute("aria-invalid", String(!control.validity.valid));
    if (!control.validity.valid) firstInvalid ??= control;
  }
  if (firstInvalid) {
    firstInvalid.focus();
    return "Informe uma pontuação de 0 a 100 em cada competência.";
  }
  const items = scores.map(control => ({
    codigo: control.closest(".comp-item").querySelector("select").value, pontuacao: control.valueAsNumber,
  }));
  if (!items.length || items.length > 50) return "Informe de 1 a 50 competências.";
  element("classificacao-resultado").replaceChildren();
  const { data } = await request("/api/af/competencias/classificar", {
    method: "POST", body: { alunoId: identity.alunoId, competencias: items },
  });
  element("classificacao-resultado").append(table(["Competência", "Nível", "Confiança"],
    data.classificacoes.map(item => [item.codigo.replaceAll("_", " "), levels[item.nivel] ?? item.nivel, percent.format(item.confianca)])));
  return `Modelo ${data.modeloVersao} · colaborador #${data.alunoId}.`;
});

function newRequest() {
  jobKey = undefined;
  element("treinamento-estado").textContent = "Pronto para uma nova solicitação.";
}
element("nova-solicitacao").addEventListener("click", newRequest);
dataset.addEventListener("change", newRequest);
submit("treinamento", "treinamento-estado", "Solicitando treinamento…", async () => {
  jobKey ??= crypto.randomUUID();
  const { data, status } = await request("/api/af/treinamentos", {
    method: "POST", key: jobKey, body: { datasetId: "competencias-academico", datasetVersao: dataset.value },
  });
  await loadJobs();
  const action = status === 202 ? "Solicitação aceita" : "Mesma solicitação recuperada";
  return `${action} · ${statuses[data.status]} (${data.status}).`;
});

async function loadDetail(id) {
  const version = ++detailVersion;
  const detail = element("job-detalhe");
  detail.hidden = false;
  detail.textContent = "Consultando treinamento…";
  try {
    const { data } = await request(`/api/af/treinamentos/${encodeURIComponent(id)}`);
    if (version !== detailVersion) return;
    const info = [
      `Treinamento ${data.id}`, `${statuses[data.status]} (${data.status})`,
      `Dataset ${data.datasetId}@${data.datasetVersao}`,
      data.modeloVersao && `Modelo ${data.modeloVersao}`,
      data.falha && `${data.falha.codigo} · ${data.falha.mensagem}`,
    ].filter(Boolean);
    detail.replaceChildren(...info.map(text => node("p", text)));
  } catch (error) {
    if (version === detailVersion) detail.textContent = error.message;
  }
}

async function loadJobs() {
  const version = ++listVersion;
  const state = element("jobs-estado");
  const filter = element("filtro-status").value;
  state.textContent = "Carregando treinamentos…";
  try {
    const query = new URLSearchParams({ size: "50" });
    if (filter) query.set("status", filter);
    const { data } = await request(`/api/af/treinamentos?${query}`);
    if (version !== listVersion) return;
    const rows = data.items.map(item => {
      const id = node("button", item.id);
      id.className = "botao neutro chave";
      id.type = "button";
      id.setAttribute("aria-label", `Detalhes do treinamento ${item.id}`);
      id.addEventListener("click", () => loadDetail(item.id));
      return [id, `${statuses[item.status]} (${item.status})`, item.modeloVersao || item.falha?.codigo || "—",
        date.format(new Date(item.atualizadoEm))];
    });
    element("jobs-tabela").replaceChildren(...(rows.length ? [table(["Treinamento", "Status", "Modelo ou falha", "Atualização"], rows)] : []));
    state.textContent = rows.length
      ? (data.total > rows.length ? `${rows.length} de ${data.total} treinamentos recentes.` : "")
      : "Nenhum treinamento encontrado.";
  } catch (error) {
    if (version === listVersion) state.textContent = error.message;
  }
}

element("atualizar-jobs").addEventListener("click", loadJobs);
element("filtro-status").addEventListener("change", loadJobs);
session.then(user => {
  identity = user;
  element("ml-conteudo").hidden = !user;
  const state = element("ml-sessao");
  state.textContent = user ? "" : "Entre no laboratório para classificar competências e acompanhar treinamentos. ";
  if (user) loadJobs();
  else {
    const link = node("a", "Entrar no laboratório");
    link.href = "/#sessao";
    state.append(link);
  }
});
