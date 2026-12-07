# Consultar agenda diária de um profissional

Consumidores que exibem a agenda diária de um profissional podem buscar
diretamente o recorte, sem repetir os filtros na interface.

## Critérios de aceitação

- `AgendaProfissionais.noDia(profissional, dia)` retorna somente reservas do
  profissional selecionado, com início no dia solicitado.
- O resultado é um snapshot imutável em ordem de início e ID; inclui
  cancelamentos, assim como a consulta diária geral, para manter o histórico.
- Uma agenda sem reservas retorna lista vazia. Profissional desconhecido
  recebe a mesma validação de `porProfissional`; dia nulo é inválido.
- `noDia(dia)` permanece compatível e continua consultando todos os profissionais.
  Nenhum endpoint, armazenamento ou chamada externa é adicionado.
