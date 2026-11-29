# Arquitetura — Componentes de ML e Sequências (RF02 e RF05)

## C4 Nível 3 — Componentes do Serviço ML e Integração Core

```mermaid
flowchart LR
  UI[Front-end ml.html] -->|REST + Bearer JWT| GW[API Gateway Nginx]
  GW --> CC[CompetenciaController]
  GW --> TC[TreinamentoController]

  subgraph Core [Core Spring Boot]
    CC --> USE[ClassificarCompetenciasUseCase]
    USE --> HTTP[HttpMlClientAdapter]
    TC --> TS[TreinamentoService]
    TS --> DB[(PostgreSQL / H2\nJobs, Outbox, Inbox)]
    SCH[TrainingSyncScheduler] --> DB
    SCH --> RMQ_AD[RabbitMqTrainingAdapter]
  end

  HTTP -->|POST /internal/v1/classificacoes| API_ML[FastAPI app/main.py]

  subgraph ML [Serviço Python services/ml]
    API_ML --> DOM[domain.py\nValidação]
    API_ML --> REG[ml_pipeline.py\nModelRegistry + Scikit-learn]
    WRK[worker.py\nTrainingProcessor] --> REG
    WRK --> WDB[(SQLite\nworker_state.db)]
    REG --> VOL[(Volume /data/models\n.joblib + active_model.json)]
  end

  RMQ_AD -->|training.requested| RMQ[(RabbitMQ\nskillpath.af.training.v1)]
  RMQ -->|skillpath.af.training.requests.v1| WRK
  WRK -->|training.status.updated| RMQ
  RMQ -->|skillpath.af.training.status.v1| RMQ_AD