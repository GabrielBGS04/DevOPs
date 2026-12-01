"use strict";

const { node, request, session } = SkillPath;
const element = id => document.getElementById(id);
const login = element("login");
const concluir = element("concluir");
const historico = element("aluno-historico");

session.then(user => {
  login.hidden = Boolean(user);
  element("sessao-estado").textContent = user
    ? `Sessão ativa para ${user.nome} · colaborador #${user.alunoId}`
    : "Entre com uma conta sintética para usar a classificação, os treinamentos e a orientação.";
  if (user?.gestao) {
    document.querySelectorAll("[data-gestao]").forEach(section => { section.hidden = false; });
    carregarCadastros().catch(error => { element("cadastro-estado").textContent = error.message; });
  }
});

function aoEnviar(form, id, loading, handler) {
  form.addEventListener("submit", async event => {
    event.preventDefault();
    const button = form.querySelector("button[type=submit]");
    if (button.disabled) return;
    const state = element(id);
    for (const input of form.querySelectorAll("input, select")) {
      const valid = input.validity.valid && (!input.required || input.value.trim() !== "");
      input.setAttribute("aria-invalid", String(!valid));
      if (!valid) {
        const label = input.closest("label").firstChild.textContent.trim();
        state.textContent = `Revise o campo ${label}.`;
        input.focus();
        return;
      }
    }
    button.disabled = true;
    state.textContent = loading;
    try {
      state.textContent = await handler(Object.fromEntries(new FormData(form)));
    } catch (error) {
      state.textContent = error.message;
    } finally {
      button.disabled = false;
    }
  });
}

const toggle = element("ver-senha");
toggle.addEventListener("click", () => {
  const input = login.elements.senha;
  const reveal = input.type === "password";
  input.type = reveal ? "text" : "password";
  toggle.setAttribute("aria-pressed", String(reveal));
  toggle.textContent = reveal ? "Ocultar senha" : "Mostrar senha";
});
aoEnviar(login, "sessao-estado", "Entrando…", async credentials => {
  await request("/api/af/sessao", { method: "POST", body: credentials });
  login.reset();
  location.reload();
  return "Sessão iniciada.";
});

function preencherSelect(select, items, placeholder) {
  const chosen = select.value;
  const initial = node("option", placeholder);
  initial.value = "";
  const choices = items.map(item => {
    const option = node("option", `#${item.id} · ${item.nome}`);
    option.value = item.id;
    return option;
  });
  select.replaceChildren(initial, ...choices);
  if (choices.some(option => option.value === chosen)) select.value = chosen;
}

async function carregarCadastros() {
  const [{ data: alunos }, { data: cursos }] = await Promise.all([
    request("/api/alunos"), request("/api/cursos"),
  ]);
  preencherSelect(concluir.elements.aluno, alunos, "Selecione o colaborador");
  preencherSelect(concluir.elements.curso, cursos, "Selecione o curso");
  preencherSelect(historico, alunos, "Selecione o colaborador");
  element("alunos-lista").replaceChildren(...alunos.map(a => node("li", `#${a.id} · ${a.nome} · ${a.plano}`)));
  element("cursos-lista").replaceChildren(...cursos.map(c => node("li", `#${c.id} · ${c.nome}`)));
}

for (const [formId, path, label] of [
  ["cadastro-aluno", "/api/alunos", "Colaborador"], ["cadastro-curso", "/api/cursos", "Curso"],
]) {
  const form = element(formId);
  aoEnviar(form, "cadastro-estado", "Salvando…", async (data) => {
    const { data: item } = await request(path, { method: "POST", body: data });
    form.reset();
    await carregarCadastros().catch(error => {
      element("cadastro-estado").textContent = error.message;
    });
    return `${label} cadastrado · #${item.id} ${item.nome}.`;
  });
}

async function carregarHistorico() {
  const id = historico.value;
  const state = element("historico-estado");
  element("notas").replaceChildren();
  if (!id) {
    state.textContent = "";
    return;
  }
  state.textContent = "Carregando histórico…";
  try {
    const { data } = await request(`/api/alunos/${id}`);
    if (historico.value !== id) return;
    const notas = Object.entries(data.historico).map(([curso, nota]) => node("li", `${curso} · nota ${nota}`));
    element("notas").replaceChildren(...notas);
    state.textContent = notas.length ? "" : "Nenhuma conclusão registrada.";
  } catch (error) {
    if (historico.value === id) state.textContent = error.message;
  }
}

aoEnviar(concluir, "conclusao-estado", "Registrando conclusão…", async ({ aluno, curso, nota }) => {
  const { data } = await request(`/api/alunos/${aluno}/concluir-curso`, {
    method: "POST", body: { cursoId: Number(curso), nota: Number(nota) },
  });
  historico.value = aluno;
  await carregarHistorico();
  return `Conclusão registrada. Média geral ${data.mediaGeral} · ${data.cursosDisponiveis} cursos extras.`;
});
historico.addEventListener("change", carregarHistorico);

element("ranking").addEventListener("click", async event => {
  const button = event.currentTarget;
  const state = element("historico-estado");
  button.disabled = true;
  state.textContent = "Carregando ranking…";
  try {
    const { data } = await request("/api/ranking");
    element("ranking-lista").replaceChildren(...data.map(item => node("li", item.nome)));
    state.textContent = data.length ? "" : "Ranking vazio.";
  } catch (error) {
    state.textContent = error.message;
  } finally {
    button.disabled = false;
  }
});
