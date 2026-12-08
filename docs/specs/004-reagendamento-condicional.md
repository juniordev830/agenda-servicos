# Reagendar somente a reserva consultada

- `reagendarSeInalterada(Reserva esperada, LocalDateTime novoInicio)` só reagenda se o objeto recebido for o mesmo snapshot ativo que a instância ainda conserva. Um objeto igual reconstruído ou obtido de outra instância não serve; use um snapshot retornado pela própria agenda.
- A comparação do snapshot, as verificações normais de horário e a atualização acontecem sob o mesmo bloqueio, sem reservar antecipadamente. Cancelamento, edição anterior ou conflito não alteram a agenda nesta tentativa.
- Cada reagendamento bem-sucedido devolve o snapshot atualizado, com ID, serviço, cliente, duração e preço histórico iguais. Até uma volta ao horário inicial não torna válido o snapshot anterior. O reagendamento legado por ID não muda.
