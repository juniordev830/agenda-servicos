# Cancelar somente a reserva consultada

- `cancelarSeInalterada(reserva)` cancela quando a reserva ativa atual ainda é
  o snapshot emitido por esta agenda e devolve o registro cancelado.
- Reagendamento, inclusive retorno ao mesmo horário, cópia/registro de outra
  instância e cancelamento prévio não autorizam a alteração. IDs ausentes
  continuam sendo tratados como inexistentes, como no reagendamento condicional.
- Checagem e cancelamento são atômicos. Horário, ID e preço histórico são
  preservados; a vaga só é liberada após o cancelamento confirmado.
- `cancelar(String)` mantém o contrato anterior.
