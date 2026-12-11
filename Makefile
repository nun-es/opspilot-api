
.PHONY: up up-local down down-v logs ps restart db-shell

DOCKER_COMPOSE = docker compose -f docker-compose.yaml -f docker-compose.aws.yaml
DOCKER_COMPOSE_LOCAL = docker compose -f docker-compose.yaml

APP_CONTAINER = opspilot-api
DB_CONTAINER = opspilot-postgres

# Starts OpsPilot with the AWS integration
up:
	$(DOCKER_COMPOSE) up --build

# Starts OpsPilot without the AWS integration
up-local:
	$(DOCKER_COMPOSE_LOCAL) up --build

# Stops and removes the containers
down:
	$(DOCKER_COMPOSE) down

# Removes containers and volumes (deletes persisted data)
down-v:
	$(DOCKER_COMPOSE) down -v

# Follows the logs
logs:
	$(DOCKER_COMPOSE) logs -f

# Lists the containers
ps:
	$(DOCKER_COMPOSE) ps

# Opens a PostgreSQL shell
db-shell:
	$(DOCKER_COMPOSE) exec postgres sh -c 'psql -U "$$POSTGRES_USER" -d "$$POSTGRES_DB"'

# Restarts the application
restart: down up
