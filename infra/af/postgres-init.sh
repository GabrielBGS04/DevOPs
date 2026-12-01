# O entrypoint oficial importa este script no primeiro start do volume.
psql -X -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    -v core_password="$(cat /run/af/core)" -v ai_password="$(cat /run/af/ai)" <<'SQL'
SELECT format('CREATE ROLE skillpath_core LOGIN PASSWORD %L', :'core_password')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'skillpath_core') \gexec
SELECT format('CREATE ROLE skillpath_ai LOGIN PASSWORD %L', :'ai_password')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'skillpath_ai') \gexec

REVOKE CONNECT ON DATABASE devops_db FROM PUBLIC;
ALTER DATABASE devops_db OWNER TO skillpath_core;
ALTER SCHEMA public OWNER TO skillpath_core;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;

SELECT 'CREATE DATABASE skillpath_ai'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'skillpath_ai') \gexec
REVOKE CONNECT ON DATABASE skillpath_ai FROM PUBLIC;
GRANT CONNECT ON DATABASE skillpath_ai TO skillpath_ai;
\connect skillpath_ai

CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA public;
CREATE SCHEMA IF NOT EXISTS rag AUTHORIZATION skillpath_ai;
SET ROLE skillpath_ai;
CREATE TABLE IF NOT EXISTS rag.af_corpus_vectors (
    id uuid PRIMARY KEY,
    content text,
    metadata json,
    embedding public.vector(1024)
);
CREATE INDEX IF NOT EXISTS af_corpus_vectors_embedding_hnsw ON rag.af_corpus_vectors
    USING hnsw (embedding public.vector_cosine_ops);
RESET ROLE;
SQL
