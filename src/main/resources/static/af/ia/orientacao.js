"use strict";

const form = document.querySelector("#orientacao");
const objetivo = document.querySelector("#objetivo");
const aluno = document.querySelector("#aluno");
const limite = document.querySelector("#limite-cursos");
const token = document.querySelector("#token");
const verToken = document.querySelector("#ver-token");
const dataLocal = new Intl.DateTimeFormat("pt-BR", {
  dateStyle: "medium",
  timeStyle: "short",
});

const recomendacoes = {
  estado: document.querySelector("#recomendacoes-estado"),
  conteudo: document.querySelector("#recomendacoes-conteudo"),
};
const plano = {
  estado: document.querySelector("#plano-estado"),
  conteudo: document.querySelector("#plano-conteudo"),
};

const erroPorCodigo = {
  AF_EM_PREPARACAO: "Esta área da API ainda está em preparação neste ambiente.",
  ACAO_EXPIRADA: "A ação expirou. Proponha um novo plano para continuar.",
  IDEMPOTENCIA_CONFLITANTE: "A decisão entrou em conflito com um registro existente. Proponha um novo plano.",
};

const erroPorStatus = {
  400: "Verifique os dados enviados e tente novamente.",
  401: "O token de acesso está ausente, expirado ou inválido. Informe um token válido.",
  403: "O token não autoriza esta operação para o aluno informado.",
  404: "O aluno ou o recurso solicitado não foi encontrado.",
  409: "A ação está em um estado diferente do esperado. Proponha um novo plano.",
  422: "Revise os dados enviados antes de tentar novamente.",
  429: "O limite de solicitações foi atingido. Aguarde e tente novamente.",
  502: "O serviço de orientação retornou uma resposta inesperada. Tente novamente.",
  503: "O serviço de orientação está indisponível no momento. Tente novamente.",
  504: "O serviço demorou para responder. Tente novamente.",
};

let emAndamento = false;

class FalhaApi extends Error {
  constructor(status, problema, requestId) {
    const codigo = /^[A-Z][A-Z0-9_]{1,79}$/.test(problema?.code) ? problema.code : "";
    const id = problema?.requestId ?? requestId;
    const referencia = typeof id === "string" && /^[\w-]{1,80}$/.test(id) ? id : "";
    const mensagem = erroPorCodigo[codigo] ?? erroPorStatus[status] ?? "Não foi possível concluir a solicitação.";
    super([mensagem, codigo, referencia && `Solicitação ${referencia}.`].filter(Boolean).join(" "));
    this.status = status;
  }
}

function elemento(tag, texto, classe) {
  const no = document.createElement(tag);
  if (texto !== undefined) no.textContent = texto;
  if (classe) no.className = classe;
  return no;
}

function informar(no, texto, tipo) {
  no.className = `mensagem ${tipo}`;
  no.textContent = texto;
}

function mensagemDeErro(erro) {
  if (erro instanceof FalhaApi) return erro.message;
  if (erro.name === "TimeoutError") return "O serviço demorou para responder. Tente novamente.";
  if (erro instanceof TypeError) return "Não foi possível acessar o serviço. Verifique a conexão e tente novamente.";
  return "Não foi possível concluir a solicitação. Tente novamente.";
}

function erroDeCampo(campo, texto = "") {
  const aviso = document.querySelector(`#${campo.id}-erro`);
  aviso.textContent = texto;
  aviso.hidden = !texto;
  campo.setAttribute("aria-invalid", String(Boolean(texto)));
}

function jwt() {
  const valor = token.value.trim().replace(/^Bearer\s+/i, "");
  if (valor && !/\s/.test(valor)) return valor;
  erroDeCampo(token, "Cole o token JWT vinculado ao aluno.");
  return "";
}

function contexto(incluirLimite) {
  const meta = objetivo.value.trim();
  const id = Number(aluno.value.trim());
  const quantidade = limite.value === "" ? 3 : Number(limite.value);
  const erros = [
    [objetivo, !meta || meta.length > 1000 ? "Informe um objetivo de 1 a 1.000 caracteres." : ""],
    [aluno, !/^\d+$/.test(aluno.value.trim()) || !Number.isSafeInteger(id) || id < 1
      ? "Use um ID inteiro positivo representável pelo navegador." : ""],
    [limite, incluirLimite && (limite.validity.badInput || !Number.isInteger(quantidade) || quantidade < 1 || quantidade > 10)
      ? "Informe um limite de 1 a 10 cursos." : ""],
  ];
  for (const [campo, texto] of erros) erroDeCampo(campo, texto);
  const credencial = jwt();
  const primeiroInvalido = erros.find(([, texto]) => texto)?.[0] ?? (credencial ? null : token);
  if (primeiroInvalido) {
    primeiroInvalido.focus();
    return null;
  }
  const dados = { alunoId: id, objetivo: meta };
  if (incluirLimite) dados.limite = quantidade;
  return { dados, credencial };
}

function bloquearOperacoes(bloquear) {
  emAndamento = bloquear;
  for (const botao of document.querySelectorAll("button[type=submit], [data-decisao]")) {
    botao.setAttribute("aria-disabled", String(bloquear));
  }
}

async function post(caminho, dados, credencial, chave) {
  const headers = {
    Accept: "application/json, application/problem+json",
    "Content-Type": "application/json",
    Authorization: `Bearer ${credencial}`,
  };
  if (chave) headers["Idempotency-Key"] = chave;

  const resposta = await fetch(caminho, {
    method: "POST",
    credentials: "omit",
    redirect: "error",
    headers,
    body: JSON.stringify(dados),
    signal: AbortSignal.timeout(180_000),
  });
  let corpo;
  try {
    corpo = await resposta.json();
  } catch (erro) {
    if (!(erro instanceof SyntaxError)) throw erro;
  }
  if (!resposta.ok) throw new FalhaApi(resposta.status, corpo, resposta.headers.get("X-Request-Id"));
  if (!corpo || typeof corpo !== "object") throw new FalhaApi(502);
  return corpo;
}

function metadados(pares) {
  const lista = elemento("dl", undefined, "detalhes");
  for (const [rotulo, valor] of pares) {
    lista.append(elemento("dt", rotulo), elemento("dd", valor));
  }
  return lista;
}

function resumoContexto({ alunoId, objetivo: meta }) {
  return elemento("p", `Aluno ${alunoId} · ${meta}`, "contexto-resultado");
}

function renderizarRecomendacoes(dados, resposta) {
  const { status, recomendacoes: cursos } = resposta;
  if (!Array.isArray(cursos)) throw new FalhaApi(502);
  if (status === "SEM_EVIDENCIA" && cursos.length === 0) {
    recomendacoes.conteudo.replaceChildren(resumoContexto(dados));
    informar(recomendacoes.estado, "O catálogo não tem evidência suficiente para recomendar cursos para este objetivo.", "aviso");
    return;
  }
  if (status !== "FUNDAMENTADO" || cursos.length === 0) throw new FalhaApi(502);

  const lista = elemento("ul", undefined, "lista-resultados");
  for (const curso of cursos) {
    if (!Number.isSafeInteger(curso?.cursoId) || typeof curso?.justificativa !== "string"
      || !Array.isArray(curso.fontes) || curso.fontes.length === 0) {
      throw new FalhaApi(502);
    }
    const item = elemento("li", undefined, "item-resultado");
    const citacoes = elemento("div", undefined, "citacoes");
    const fontes = elemento("ul");
    for (const fonte of curso.fontes) {
      if (![fonte?.documentoId, fonte?.versao, fonte?.trechoId].every(
        valor => typeof valor === "string" && valor.length > 0)) throw new FalhaApi(502);
      const pagina = Number.isInteger(fonte.pagina) ? ` · página ${fonte.pagina}` : "";
      const referencia = elemento("li");
      const link = elemento("a", `${fonte.documentoId} · versão ${fonte.versao} · trecho ${fonte.trechoId}${pagina}`);
      const partes = [fonte.documentoId, fonte.versao, fonte.trechoId].map(encodeURIComponent);
      link.href = `/api/af/fontes/${partes.join("/")}`;
      link.target = "_blank";
      link.rel = "noopener noreferrer";
      referencia.append(link);
      fontes.append(referencia);
    }
    citacoes.append(elemento("strong", "Fontes citadas"), fontes);
    item.append(elemento("h3", `Curso #${curso.cursoId}`), elemento("p", curso.justificativa, "justificativa"), citacoes);
    lista.append(item);
  }

  recomendacoes.conteudo.replaceChildren(
    resumoContexto(dados),
    lista,
  );
  const total = cursos.length === 1 ? "1 curso recomendado com fontes." : `${cursos.length} cursos recomendados com fontes.`;
  informar(recomendacoes.estado, total, "sucesso");
}

function dataDeExpiracao(valor) {
  const data = new Date(valor);
  return Number.isNaN(data.getTime()) ? valor : dataLocal.format(data);
}

function criarAcao(acao) {
  if (typeof acao?.acaoId !== "string" || !Number.isSafeInteger(acao?.versao)
    || typeof acao?.tipo !== "string" || typeof acao?.efeito !== "string"
    || typeof acao?.expiraEm !== "string" || acao?.status !== "PENDENTE_AUTORIZACAO"
    || !acao?.parametros || typeof acao.parametros !== "object" || Array.isArray(acao.parametros)) {
    throw new FalhaApi(502);
  }

  const item = elemento("li", undefined, "item-resultado");
  const titulo = elemento("h3", acao.tipo === "REGISTRAR_META_ESTUDO" ? "Registrar meta de estudo" : acao.tipo);
  titulo.tabIndex = -1;
  const detalhes = Object.entries(acao.parametros).map(([nome, valor]) =>
    [nome === "cursoId" ? "Curso" : nome, nome === "cursoId" ? `#${valor}` : JSON.stringify(valor)]);
  detalhes.push(["Ação", acao.acaoId], ["Versão", acao.versao], ["Expira em (hora local)", dataDeExpiracao(acao.expiraEm)]);

  const estado = elemento("p");
  estado.setAttribute("role", "status");
  estado.setAttribute("aria-atomic", "true");
  informar(estado, "Aguardando sua decisão.", "vazia");
  const retorno = elemento("p", undefined, "resultado-item");
  retorno.hidden = true;
  const controle = elemento("div", undefined, "acoes-item");
  item.append(titulo, elemento("p", acao.efeito, "efeito"), metadados(detalhes), estado, retorno, controle);

  let tentativa;
  let encerrada = false;
  let resultadoConfirmado = false;

  function botaoDecisao(rotulo, decisao, classe) {
    const botao = elemento("button", rotulo, `botao ${classe}`);
    botao.type = "button";
    botao.dataset.decisao = decisao;
    botao.addEventListener("click", () => decidir(decisao));
    return botao;
  }

  function mostrarControles() {
    const deveRestaurarFoco = controle.contains(document.activeElement);
    if (encerrada) {
      controle.replaceChildren();
    } else if (tentativa) {
      const rotulo = resultadoConfirmado
        ? "Consultar a mesma decisão"
        : tentativa.decisao === "AUTORIZAR" ? "Repetir autorização" : "Repetir recusa";
      controle.replaceChildren(botaoDecisao(rotulo, tentativa.decisao, resultadoConfirmado ? "neutro" : "principal"));
    } else {
      controle.replaceChildren(
        botaoDecisao("Autorizar ação", "AUTORIZAR", "principal"),
        botaoDecisao("Recusar ação", "RECUSAR", "neutro"),
      );
    }
    if (deveRestaurarFoco) (controle.firstElementChild ?? titulo).focus();
  }

  async function decidir(decisao) {
    if (emAndamento || encerrada || (tentativa && tentativa.decisao !== decisao)) return;
    const credencial = jwt();
    if (!credencial) {
      token.focus();
      return;
    }
    if (!globalThis.crypto?.randomUUID) {
      informar(estado, "Abra a página em localhost ou HTTPS para enviar a decisão.", "erro");
      return;
    }
    tentativa ??= { decisao, chave: crypto.randomUUID(), versao: acao.versao };
    bloquearOperacoes(true);
    informar(estado, resultadoConfirmado ? "Consultando a decisão registrada…" : "Enviando sua decisão…", "carregando");

    try {
      const resposta = await post(
        `/api/af/agente/acoes/${encodeURIComponent(acao.acaoId)}/autorizar`,
        { decisao: tentativa.decisao, versao: tentativa.versao },
        credencial,
        tentativa.chave,
      );
      if (resposta.acaoId !== acao.acaoId) throw new FalhaApi(502);
      switch (resposta.status) {
        case "EXECUTADA":
          resultadoConfirmado = true;
          informar(estado, "Ação executada.", "sucesso");
          retorno.textContent = typeof resposta.resultado?.metaId === "string"
            ? `Meta registrada · ${resposta.resultado.metaId}` : "Efeito confirmado pelo serviço.";
          retorno.hidden = false;
          break;
        case "RECUSADA":
          resultadoConfirmado = true;
          informar(estado, "Ação recusada. A meta não foi registrada.", "aviso");
          retorno.hidden = true;
          break;
        case "AUTORIZADA":
          informar(estado, "Autorização registrada. Repita a autorização para consultar ou retomar a execução.", "aviso");
          break;
        default:
          throw new FalhaApi(502);
      }
    } catch (erro) {
      const prefixo = resultadoConfirmado ? "Nova consulta sem confirmação. " : "";
      informar(estado, prefixo + mensagemDeErro(erro), "erro");
      if (erro.status === 409 || erro.status === 404) encerrada = true;
      if (erro.status === 401) erroDeCampo(token, erroPorStatus[401]);
    } finally {
      bloquearOperacoes(false);
      mostrarControles();
    }
  }

  mostrarControles();
  return item;
}

function renderizarPlano(dados, resposta) {
  if (typeof resposta.planoId !== "string" || !Array.isArray(resposta.acoes)) throw new FalhaApi(502);
  const contextoDoPlano = resumoContexto(dados);
  contextoDoPlano.append(elemento("br"), `Plano ${resposta.planoId}`);
  const lista = elemento("ul", undefined, "lista-resultados");
  lista.append(...resposta.acoes.map(criarAcao));
  plano.conteudo.replaceChildren(contextoDoPlano, lista);
  const total = resposta.acoes.length;
  if (total === 0) informar(plano.estado, "Nenhuma ação foi proposta para este objetivo.", "aviso");
  else informar(plano.estado, total === 1 ? "1 ação proposta." : `${total} ações propostas.`, "sucesso");
}

function mostrarToken(mostrar) {
  token.type = mostrar ? "text" : "password";
  verToken.textContent = mostrar ? "Ocultar" : "Mostrar";
  verToken.setAttribute("aria-label", mostrar ? "Ocultar token de acesso" : "Mostrar token de acesso");
  verToken.setAttribute("aria-pressed", String(mostrar));
}

verToken.addEventListener("click", () => mostrarToken(token.type === "password"));
window.addEventListener("pagehide", () => {
  token.value = "";
  mostrarToken(false);
});

for (const campo of [objetivo, aluno, limite, token]) {
  campo.addEventListener("input", () => erroDeCampo(campo));
}

objetivo.addEventListener("input", () => {
  objetivo.style.height = "auto";
  objetivo.style.height = `${objetivo.scrollHeight + 2}px`;
});

form.addEventListener("submit", async evento => {
  evento.preventDefault();
  if (emAndamento) return;
  const planejar = evento.submitter?.value === "planejar";
  const pedido = contexto(!planejar);
  if (!pedido) return;

  const painel = planejar ? plano : recomendacoes;
  bloquearOperacoes(true);
  painel.conteudo.setAttribute("aria-busy", "true");
  informar(painel.estado, planejar ? "Preparando o plano de estudo…" : "Buscando cursos e fontes…", "carregando");

  try {
    const caminho = planejar ? "/api/af/agente/planejar" : "/api/af/recomendacoes";
    const resposta = await post(caminho, pedido.dados, pedido.credencial);
    if (planejar) renderizarPlano(pedido.dados, resposta);
    else renderizarRecomendacoes(pedido.dados, resposta);
  } catch (erro) {
    informar(painel.estado, mensagemDeErro(erro), "erro");
    if (erro.status === 401) erroDeCampo(token, erroPorStatus[401]);
  } finally {
    painel.conteudo.setAttribute("aria-busy", "false");
    bloquearOperacoes(false);
  }
});
