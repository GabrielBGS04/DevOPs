# Instruções de Integração — Docker Compose e API Gateway (Fase 05)

## Serviços a adicionar no `docker-compose.yml` raiz
- `rabbitmq`: imagem `rabbitmq:3.13-management-alpine`, healthcheck com `rabbitmq-diagnostics -q ping`, rede interna na porta `5672`.
- `ml`: build `./services/ml`, porta interna `8000`, volume compartilhado `ml_models:/data/models`, `ML_INTERNAL_TOKEN` igual ao `AF_ML_INTERNAL_TOKEN` do Core.
- `ml-worker`: mesma imagem de `ml`, comando `python -m app.worker`, mesmo volume `ml_models:/data/models`, `RABBITMQ_URL=amqp://guest:guest@rabbitmq:5672/`.
- Variáveis no serviço `app` (Core): `AF_ML_URL=http://ml:8000`, `AF_RABBITMQ_URL=amqp://guest:guest@rabbitmq:5672/`.

## Rotas no Nginx (`infra/gateway/default.conf`)
- Encaminhar `POST /api/af/competencias/classificar` para `http://app:8080`.
- Encaminhar `/api/af/treinamentos` e `/api/af/treinamentos/` para `http://app:8080`.
- Manter `/internal/` bloqueado externamente (`404`).