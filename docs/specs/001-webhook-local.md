# 001: confirmação de reserva via webhook local

**Objetivo.** Demonstrar uma integração HTTP optativa de Agenda Serviços,
com uma reserva fictícia e um receptor local. A biblioteca da agenda não
faz rede ao criar, cancelar ou reagendar uma reserva.

## Contrato e critérios de aceitação

1. Para uma reserva confirmada, o chamador constrói um evento com UUID
   próprio. O envio é um POST JSON para `127.0.0.1` com porta explícita
   e caminho fixo `/webhooks/agenda`. Inclui versão, tipo, ID do evento
   e ID da reserva. Não inclui nome, preço nem dados do cliente.
2. A chave de idempotência usa o mesmo UUID do evento. Ao reenviar o
   mesmo evento, o receptor de teste contabiliza só a primeira entrega.
   O emissor envia um token Bearer fornecido pelo chamador, não embutido.
3. A resposta contém apenas o resultado HTTP; não há retentativas
   automáticas da aplicação, redirecionamento, proxy externo ou
   persistência. A entrega não modifica a agenda. Token inválido,
   reserva cancelada ou ausência do receptor são resultados testáveis.
4. Sem integração externa, serviço remoto, uso de dados reais ou
   dependências de produção novas. A deduplicação no teste não equivale
   a uma garantia persistente em outro receptor.

## Verificação

`mvn -B package` com Java 17 compila e roda a regressão. Os testes
`WebhookAgendaLocalTest` fazem o POST real contra um receptor efêmero
em loopback, com evento criado a partir do domínio existente.
