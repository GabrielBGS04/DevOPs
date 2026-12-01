"use strict";

const SkillPath = (() => {
  window.addEventListener("pageshow", event => {
    if (event.persisted) location.reload();
  });
  const sessionPath = "/api/af/sessao";
  const header = document.querySelector("[data-site-header]");
  const nav = [
    ["/", "Início"], ["/#cadastros", "Cadastros", true], ["/#historico", "Histórico e ranking", true],
    ["/ml.html", "Competências e treinamentos"], ["/af/ia/index.html", "Orientação de estudos"],
  ];

  async function request(path, { body, method = "GET", key } = {}) {
    const headers = { Accept: "application/json" };
    if (body !== undefined) headers["Content-Type"] = "application/json";
    if (key) headers["Idempotency-Key"] = key;
    const response = await fetch(path, {
      method, headers, credentials: "same-origin",
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    const data = await response.json().catch(() => null);
    if (!response.ok) {
      const message = response.status === 401 && path !== sessionPath
        ? "Entre novamente para continuar." : data?.title || data?.erro || `Solicitação indisponível (HTTP ${response.status}).`;
      throw Object.assign(new Error(message), { status: response.status });
    }
    return { data, status: response.status };
  }

  function node(tag, text) {
    const element = document.createElement(tag);
    if (text !== undefined) element.textContent = text;
    return element;
  }

  function renderHeader(user) {
    sessionLabel.textContent = user ? user.nome : "Entrar no laboratório";
    sessionLabel.hidden = Boolean(user);
    identity.textContent = user?.nome || "";
    logout.hidden = !user;
    header?.querySelectorAll("[data-gestao]").forEach(link => { link.hidden = !user?.gestao; });
  }

  const sessionLabel = node("a", "Entrar no laboratório");
  sessionLabel.href = "/#sessao";
  const identity = node("span");
  const logout = node("button", "Sair");
  logout.type = "button";
  logout.className = "botao neutro";
  logout.hidden = true;
  const sessionFeedback = node("p");
  sessionFeedback.setAttribute("role", "status");
  logout.addEventListener("click", async () => {
    logout.disabled = true;
    try {
      await request(sessionPath + "/sair", { method: "POST", body: {} });
      location.assign("/#sessao");
      if (location.pathname === "/") location.reload();
    } catch (error) {
      sessionFeedback.textContent = error.message;
    } finally {
      logout.disabled = false;
    }
  });

  if (header) {
    const row = node("div");
    row.className = "limite cabecalho-conteudo";
    const brand = node("a", "SkillPath AI");
    brand.href = "/";
    brand.className = "marca";
    const mark = node("span");
    mark.className = "simbolo";
    mark.setAttribute("aria-hidden", "true");
    brand.prepend(mark);
    const links = node("nav");
    links.setAttribute("aria-label", "Áreas da plataforma");
    for (const [href, text, manage] of nav) {
      const link = node("a", text);
      link.href = href;
      if (href === location.pathname) link.setAttribute("aria-current", "page");
      if (manage) {
        link.dataset.gestao = "";
        link.hidden = true;
      }
      links.append(link);
    }
    const account = node("div");
    account.className = "sessao-topo";
    account.append(sessionLabel, identity, logout, sessionFeedback);
    row.append(brand, links, account);
    header.append(row);
  }

  const session = request(sessionPath).then(({ data }) => {
    renderHeader(data);
    return data;
  }).catch(error => {
    renderHeader(null);
    if (![401, 404].includes(error.status)) sessionFeedback.textContent = "Sessão temporariamente indisponível.";
    return null;
  });

  return { node, request, session };
})();
