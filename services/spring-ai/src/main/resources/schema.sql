create table if not exists ia_acao (
    acao_id uuid primary key,
    plano_id uuid not null,
    titular varchar(255) not null,
    aluno_id bigint not null,
    curso_id bigint not null,
    versao integer not null,
    criado_em bigint not null,
    expira_em bigint not null,
    status varchar(32) not null,
    decisao varchar(16),
    chave varchar(128),
    decidido_em bigint,
    executado_em bigint,
    meta_id uuid
);
