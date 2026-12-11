#!/usr/bin/env bash
set -euo pipefail

: "${OPSPILOT_TOKEN:?Defina OPSPILOT_TOKEN com um JWT de ADMIN ou MANAGER}"
: "${OPSPILOT_SERVICE_ID:?Defina OPSPILOT_SERVICE_ID com um serviço que possua SLA para HIGH}"

API_BASE="${OPSPILOT_API_URL:-http://localhost:8080/api/v1}"
AUTH_HEADER="Authorization: Bearer ${OPSPILOT_TOKEN}"

create_ticket() {
  curl --fail --silent --show-error \
    -H "$AUTH_HEADER" -H 'Content-Type: application/json' \
    -X POST "$API_BASE/tickets" \
    --data "{\"title\":\"$1\",\"description\":\"$2\",\"type\":\"INCIDENT\",\"priority\":\"HIGH\",\"managedServiceId\":\"${OPSPILOT_SERVICE_ID}\"}"
}

create_ticket "Pagamento com cartão não funciona" "Clientes recebem erro ao autorizar pagamentos com cartão no checkout." | jq '{id,title}'
create_ticket "Erro ao finalizar vendas no PDV" "O PDV falha na etapa de pagamento e não conclui vendas com cartão." | jq '{id,title}'
create_ticket "Transações estão sendo recusadas" "Autorizações de cartão retornam recusadas para diferentes clientes." | jq '{id,title}'
create_ticket "Impressora do estoque sem papel" "A impressora de etiquetas do estoque precisa de reposição de papel." | jq '{id,title}'

echo "Tickets created. Wait for RabbitMQ/Ollama and check the real suggestion with:"
echo "curl -H '$AUTH_HEADER' '$API_BASE/incidents?status=SUGGESTED'"
echo "Confirm with: curl -X POST -H '$AUTH_HEADER' '$API_BASE/incidents/<ID>/confirm'"
