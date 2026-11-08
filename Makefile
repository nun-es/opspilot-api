
.PHONY: up up-local down down-v logs ps restart db-shell

DOCKER_COMPOSE = docker compose -f docker-compose.yaml -f docker-compose.aws.yaml
DOCKER_COMPOSE_LOCAL = docker compose -f docker-compose.yaml

APP_CONTAINER = opspilot-api
DB_CONTAINER = opspilot-postgres

# Inicia o OpsPilot com integração AWS
up:
	$(DOCKER_COMPOSE) up --build

# Inicia o OpsPilot sem integração AWS
up-local:
	$(DOCKER_COMPOSE_LOCAL) up --build

# Para e remove os containers
down:
	$(DOCKER_COMPOSE) down

# Remove containers e volumes (apaga dados persistidos)
down-v:
	$(DOCKER_COMPOSE) down -v

# Acompanha os logs
logs:
	$(DOCKER_COMPOSE) logs -f

# Lista os containers
ps:
	$(DOCKER_COMPOSE) ps

# Acessa o PostgreSQL
db-shell:
	$(DOCKER_COMPOSE) exec postgres sh -c 'psql -U "$$POSTGRES_USER" -d "$$POSTGRES_DB"'

# Reinicia a aplicação
restart: down up
