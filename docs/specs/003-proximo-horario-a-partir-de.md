# Buscar disponibilidade a partir de uma data e hora

`AgendaProfissionais.proximoHorarioAPartirDe(profissional, servico, referencia, dias, passo)`
consulta o primeiro horário livre cujo início é igual ou posterior à referência
informada. A grade continua ancorada na abertura de cada turno. Uma referência
com segundos ou entre dois horários não desloca a grade: o primeiro slot
existente que cumpra o limite pode ser escolhido.

O dia da referência conta como o primeiro dos `dias` consultados (1 a 366).
Depois do último slot, prossegue pelos dias seguintes dentro desse limite.
Expediente, feriados, reservas e parâmetros existentes conservam suas regras.
A consulta original com `LocalDate` mantém a busca desde o começo do dia.

A operação é local, não cria agendamentos e não escolhe fuso horário. Verificar
o limite exato, segundos após um horário, um slot ocupado e o fim do expediente
com dados fictícios.
