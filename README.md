# Agenda Serviços

**Navegação** · [Funcionalidades](#funcionalidades) · [Primeiros passos](#primeiros-passos) · [Exemplo](#exemplo) · [Consulta de agenda por dia](#consulta-de-agenda-por-dia) · [Código e estudo](docs/ENGENHARIA_REVERSA.md)

Biblioteca de domínio em **Java 17**, sem dependências de produção, para agendamentos de serviços. O módulo original `AgendaService` continua disponível e mantém a mesma API; a expansão adiciona recursos independentes para catálogos, múltiplos profissionais e relatórios.

[![CI](https://github.com/juniordev830/agenda-servicos/actions/workflows/ci.yml/badge.svg)](https://github.com/juniordev830/agenda-servicos/actions)

## Funcionalidades

- **Catálogo:** cadastro e atualização de serviços, duração validada em minutos, preço inteiro em centavos, pesquisa, ativação e desativação.
- **Calendário de trabalho:** expediente por dia da semana, múltiplos turnos com pausa, feriados, bloqueios excepcionais e geração de candidatos para reservas.
- **Agenda multiprofissional:** reservas com IDs estáveis, preços históricos, isolamento entre profissionais, conflito de horários, cancelamento auditável e reagendamento atômico.
- **Disponibilidade:** intervalos semiabertos `[início, fim)`, slots configuráveis e busca do primeiro horário em até 366 dias.
- **Consultas e indicadores:** reservas por profissional, cliente, período e dia; ocupação, minutos reservados e receita prevista.
- **Exportação:** CSV com aspas e mitigação de injeção de fórmulas em planilhas; iCalendar detalhado ou somente com horários ocupados.

<!-- mapa-arquitetura: referencia-2026-12-17 -->
## Arquitetura da biblioteca

```mermaid
flowchart TD
    subgraph MAPA["Fluxo do projeto"]
        subgraph uso["Uso da biblioteca"]
            cliente("Aplicação Java cliente<br/>API pública da biblioteca")
        end
        subgraph modelos["Configuração da agenda"]
            catalogo("Duração e preço<br/>CatalogoServicos.java")
            expediente("Expediente e bloqueios<br/>CalendarioTrabalho.java")
        end
        subgraph dominio["Agendamento em memória"]
            legado("Agenda original<br/>AgendaService.java")
            reservas("Agenda por profissional<br/>AgendaProfissionais.java")
        end
        subgraph saidas["Relatórios e integração"]
            relatorio("Indicadores, resumo mensal, carga, CSV e ICS<br/>RelatoriosAgenda.java")
            webhook("Confirmação por HTTP local<br/>WebhookAgendaLocal.java")
        end

        cliente -->|API original| legado
        cliente -->|reserva / consulta| reservas
        reservas -->|serviço| catalogo
        reservas -->|disponibilidade| expediente
        reservas -.->|dados via cliente| relatorio
        cliente -.->|chamada opcional| webhook
        legado ~~~ reservas
        catalogo ~~~ expediente
        expediente ~~~ relatorio
        relatorio ~~~ webhook

    end
    classDef consumidor fill:#DCECFB,stroke:#587B9A,color:#172C42
    classDef configuracao fill:#DDF2E6,stroke:#498467,color:#193B2C
    classDef agenda fill:#FBE8D7,stroke:#A07146,color:#462D1A
    classDef exportacao fill:#F7DFE8,stroke:#9B6280,color:#43243A
    class cliente consumidor
    class catalogo,expediente configuracao
    class legado,reservas agenda
    class relatorio,webhook exportacao
    style uso fill:#F0F7FD,stroke:#587B9A,color:#172C42,rx:12,ry:12
    style modelos fill:#EFF8F2,stroke:#498467,color:#193B2C,rx:12,ry:12
    style dominio fill:#FFF4E8,stroke:#A07146,color:#462D1A,rx:12,ry:12
    style saidas fill:#FDF1F5,stroke:#9B6280,color:#43243A,rx:12,ry:12
    style MAPA fill:#e4e8fb,stroke:#9b8cba,color:#232642,rx:14,ry:14
    linkStyle default stroke:#51466e,stroke-width:2px
```

Fontes do mapa: [catálogo](src/main/java/br/junior/agendamentos/CatalogoServicos.java),
[expediente](src/main/java/br/junior/agendamentos/CalendarioTrabalho.java) e
[webhook opcional](src/main/java/br/junior/agendamentos/WebhookAgendaLocal.java). A aplicação
chama o webhook separadamente: a agenda não dispara requisições.

O [módulo original](src/main/java/br/junior/agendamentos/AgendaService.java)
permanece independente. A [agenda multiprofissional](src/main/java/br/junior/agendamentos/AgendaProfissionais.java)
consulta o catálogo e o calendário para validar reservas. A aplicação passa
uma lista de reservas ao [exportador](src/main/java/br/junior/agendamentos/RelatoriosAgenda.java):
essa etapa gera texto sem alterar a agenda.

### Resumo mensal sem identificadores

`RelatoriosAgenda.resumoMensal(agenda.listar(), inicio, fim)` recebe duas datas
incluídas na consulta e retorna um mapa imutável ordenado por `YearMonth`.
Cada mês informa contagens de confirmações/cancelamentos (estado atual) e
`Duration` total exata das reservas confirmadas. A data de início atribui a
reserva inteira ao mês, mesmo quando termina no mês seguinte; meses sem
registros são omitidos. Não há identificação de clientes, profissionais,
serviços ou valores. O resumo ainda pode revelar padrões de demanda e não
constitui anonimização. Não altera a agenda, não mede utilização efetiva
nem registra o instante de cancelamento. Intervalo invertido é recusado.

### Carga agregada em uma janela

`RelatoriosAgenda.cargaNoPeriodo(agenda.listar(), janela)` recorta as reservas
confirmadas à janela semiaberta `[inicio, fim)` e informa quatro valores:
quantidade de reservas intersectadas, soma das durações recortadas, tempo com
ao menos uma reserva (união dos intervalos) e tempo sem reserva na janela.
Por exemplo, duas reservas simultâneas de 30 minutos somam 60 minutos de
carga, mas ocupam 30 minutos no relógio. Intervalos consecutivos não criam
lacunas, cancelamentos não contam, e a precisão de `Duration` é preservada.
A consulta não altera dados nem expõe identificadores, embora os agregados
possam revelar padrões. O tempo sem reserva não implica disponibilidade:
a função não consulta expediente, folgas ou capacidade de profissionais.
O custo é O(n + k log k), com k reservas que intersectam a janela.

## Primeiros passos

Você precisa de **JDK 17** e **Maven 3** no PATH. O projeto é uma biblioteca:
não inicia um servidor e o JAR não tem comando principal. Na raiz do
checkout, compile e rode os testes:

```sh
java -version
mvn -version
mvn -B clean verify
```

O Maven deve indicar que está usando o JDK 17. Na primeira execução, ele
precisa baixar os plugins e dependências de teste. A compilação gera
`target/agenda-servicos-0.1.0.jar`; os testes de unidade e integração local
ficam em `target/surefire-reports/`.

Para experimentar o fluxo completo sem criar um segundo projeto Maven,
salve o código da próxima seção como `ExemploAgenda.java` fora dos arquivos
versionados e rode, a partir da raiz do checkout:

```sh
java --class-path target/agenda-servicos-0.1.0.jar /caminho/para/ExemploAgenda.java
```

Substitua o caminho pelo local onde salvou o exemplo (use aspas se ele
tiver espaços). A primeira linha deve ser `5000` (R$ 50,00 previstos); a
seguir vêm o CSV da reserva fictícia e o calendário em iCalendar.

## Exemplo

```java
import br.junior.agendamentos.*;
import java.time.*;

public class ExemploAgenda {
    public static void main(String[] args) {
        var catalogo = new CatalogoServicos();
        catalogo.cadastrar(new Servico("consulta", "Consulta", Duration.ofMinutes(30), 5000));

        var horario = new CalendarioTrabalho();
        horario.definirDiasUteis(LocalTime.of(9, 0), LocalTime.of(17, 0));

        var agenda = new AgendaProfissionais(catalogo);
        agenda.cadastrarProfissional("profissional-1", horario);
        var reserva = agenda.agendar("profissional-1", "consulta", "Cliente fictício",
            LocalDateTime.of(2026, 11, 9, 9, 0));

        System.out.println(agenda.resumo().faturamentoPrevistoCentavos());
        System.out.println(RelatoriosAgenda.csv(agenda.listar()));
        System.out.println(RelatoriosAgenda.ics(agenda.listar(), "Agenda"));
    }
}
```

`RelatoriosAgenda.demandaPorServico(agenda.listar())` conta as reservas
ativas por código de serviço, sem clientes, preços ou profissionais.
O mapa é somente leitura, em ordem de código. Para resumir só um período,
informe as reservas de `agenda.noPeriodo(intervalo)`.

Para comparar a demanda por dia da semana, use
`RelatoriosAgenda.demandaPorDiaDaSemana(agenda.listar())`. A contagem usa o
dia local de início de cada reserva ativa (mesmo se terminar no dia seguinte),
omite dias sem reservas e ordena de segunda a domingo. Não mede horas ocupadas,
não inclui cancelamentos, nomes, profissionais ou valores. Para restringir
o período, passe a lista de `agenda.noPeriodo(intervalo)`.

## Consulta de agenda por dia

No `AgendaService` original, `listarPorDia(LocalDate)` devolve um snapshot imutável ordenado por início.
Inclui reservas que atravessam a meia-noite, respeitando intervalos `[início, fim)`.

```java
var agendaSimples = new AgendaService();
var reservas = agendaSimples.listarPorDia(LocalDate.of(2026, 11, 3));
```

Na agenda multiprofissional, use `noDia(profissional, dia)` para consultar
apenas um profissional. A lista segue a ordem de início e inclui cancelamentos
para preservar o histórico; `noDia(dia)` continua consultando todos.
Veja os [critérios da consulta por profissional](docs/specs/002-agenda-dia-profissional.md).

```java
var reservasDoProfissional = agenda.noDia("profissional-1", LocalDate.of(2026, 11, 9));
```

Em uma semana ou outro intervalo, use `noPeriodo(profissional, periodo)`
para consultar apenas as reservas daquele profissional. Inclui cancelamentos
e reservas que se sobrepõem ao período, não as que apenas tocam um limite.
Sem o profissional, `noPeriodo(periodo)` continua consultando todos.

Para buscar a próxima vaga sem sugerir horários que já passaram, use
`proximoHorarioAPartirDe(profissional, servico, referencia, dias, passo)`.
A referência é uma data e hora local informada pelo consumidor; a consulta
mantém a grade normal do expediente e termina na última data representável
se o período solicitado ultrapassar esse limite. Veja a
[especificação da próxima vaga](docs/specs/003-proximo-horario-a-partir-de.md).

### Próximos atendimentos confirmados

Para listar, por exemplo, até cinco próximos atendimentos confirmados do profissional do exemplo,
use o mesmo identificador usado na reserva:

```java
var referencia = LocalDateTime.of(2026, 11, 9, 9, 0);
var proximas = RelatoriosAgenda.proximas(agenda.listar(), referencia, 5, "profissional-1");
```

A data/hora de referência é inclusiva; o filtro vem antes do limite. A versão sem profissional continua consultando
a agenda geral. Diferentemente das consultas históricas por dia ou período,
a lista de próximos atendimentos não inclui cancelamentos.

### Ocupação por dia em um período

`agenda.ocupacaoNoPeriodo(profissional, inicio, fim)` devolve uma lista
imutável em ordem cronológica para **1 a 366 dias**, incluindo ambas as
datas e dias sem reservas. Cada item contém data, minutos de expediente,
minutos de reservas ativas e taxa de ocupação de 0 a 1, sem nomes de
clientes, identificadores de reservas ou preços.

A regra é a mesma dos indicadores diários: feriados e dias sem expediente
têm capacidade zero e taxa zero. Bloqueios impedem novos agendamentos,
mas não são descontados dos minutos de expediente, e reservas canceladas
não contam como ocupação. O relatório usa o expediente e as reservas ativas
atuais, não reconstrói o estado histórico da agenda.

## Reagendamento condicional

Use `reagendarSeInalterada(reserva, novoInicio)` quando a mudança depender da
reserva consultada. Passe a referência devolvida pela própria agenda. Se
outro atendimento alterou ou cancelou a reserva, a tentativa falha sem
substituir essa mudança. Recarregue a reserva antes de tentar novamente.
Pedir o horário já confirmado preserva o mesmo snapshot se o horário ainda estiver disponível; alterações reais invalidam snapshots antigos.
Agendar ou reagendar para uma data cujo fim excede o limite de
`LocalDateTime` retorna `IllegalArgumentException` sem alterar a agenda.
Veja os [critérios](docs/specs/004-reagendamento-condicional.md).

Para cobrir uma ausência sem cancelar e recriar o atendimento, use
`agenda.transferirSeInalterada(reserva, "bia", reserva.horario().inicio())`,
com `bia` previamente cadastrada. Se o destino estiver disponível, o novo
registro mantém ID, cliente, serviço, duração e preço; no horário original,
a agenda do profissional anterior é liberada. O horário pode mudar na mesma
operação. Se o destino estiver ocupado, fora do expediente ou a reserva tiver
sido alterada, a tentativa falha sem mover o atendimento. Passe a própria
reserva devolvida pela agenda (por exemplo, por `agenda.obter(id)`); se ela
estiver desatualizada, consulte-a novamente antes de tentar. A operação não
envia avisos nem mantém um histórico separado de transferências.

Para cancelar a partir de uma ficha consultada, use
`cancelarSeInalterada(reserva)`. A operação devolve o registro cancelado;
se outro horário já tiver sido salvo (mesmo que depois volte ao anterior),
consulte a reserva novamente. `cancelar(id)` mantém o comportamento original.

## Compartilhar horários ocupados

Para compartilhar somente quando há reservas, sem nomes de clientes ou
profissionais, preços, serviços ou IDs originais, exporte um iCalendar de ocupação:

```java
// Gere com UUID.randomUUID() uma vez por agenda e guarde-o na aplicação.
String calendario = RelatoriosAgenda.icsOcupacao(agenda.listar(), uuidDaAgenda);
```

O arquivo rotula os eventos como “Ocupado” e não inclui reservas canceladas.
As reexportações mantêm os identificadores de eventos mesmo após reagendamento
quando usam o mesmo UUID. Use um UUID distinto por agenda (IDs de reserva
precisam ser únicos dentro dela). Os horários locais continuam visíveis e podem
ser correlacionados com outros dados: o arquivo não é anônimo nem substitui
controle de acesso. A exportação detalhada `ics(reservas, nomeCalendario)`
continua disponível sem alterações.

## Webhook local de confirmação

A biblioteca pode enviar uma confirmação **explicitamente** para um receptor
de demonstração na mesma máquina. Criar, cancelar ou reagendar uma reserva
continua sem fazer chamadas HTTP. O envio não inclui nome, preço, contato
ou horário. Para experimentar sem configurar outro serviço, rode
`mvn -B -Dtest=WebhookAgendaLocalTest test`: o teste inicia um receptor
real em loopback, autentica o pedido e demonstra a deduplicação.

Em uma integração **local de teste**, passe a porta do receptor em
`127.0.0.1` e o mesmo token aleatório que ele espera receber. O token
deve ser base64url sem padding, entre 32 e 128 caracteres, e não deve
ser salvo no repositório. O caminho é fixo: `/webhooks/agenda`.

```java
var emissor = new WebhookAgendaLocal(portaDoReceptor, System.getenv("AGENDA_WEBHOOK_TOKEN"));
var eventoId = java.util.UUID.randomUUID();
int statusHttp = emissor.enviarConfirmacao(reserva, eventoId);
```

Use o mesmo UUID e a mesma reserva para reenviar a mesma confirmação.
O receptor é responsável por deduplicar a chave `Idempotency-Key`.
O emissor não agenda retentativas, não segue redirecionamentos e não
desfaz a reserva em caso de falha. É um piloto local com dados fictícios,
não uma integração de produção. Veja a
[especificação](docs/specs/001-webhook-local.md).

## Candidato de distribuição interna

Consulte o [guia do candidato 0.1.0](docs/CANDIDATO.md) para gerar e verificar
um ZIP reproduzível de fontes e executar um consumidor real com JDK 17.
O pacote é preparado em diretório privado e publicado completo por link físico exclusivo,
sem sobrescrever arquivos concorrentes. Use um diretório pai confiável em sistema de arquivos
que suporte links físicos.
O candidato não é uma distribuição comercial licenciada; os direitos autorais
ainda precisam de definição antes de redistribuição.

## Testes e CI

```sh
mvn -B test
```

O projeto usa JUnit 5 e GitHub Actions. Os testes cobrem validações, conflitos, horários adjacentes, concorrência sequencial por operação sincronizada, calendários, cancelamentos, reagendamentos, filtros e exportações. A API original permanece coberta por seus testes anteriores.

## Limites e decisões

1. A biblioteca **não** persiste reservas nem expõe endpoints HTTP. Os dados existem apenas durante a execução do processo.
2. Os calendários e reservas usam `LocalDateTime`; o sistema consumidor deve definir e documentar seu fuso horário. O arquivo ICS mantém início e fim da reserva em horário local. O exportador ICS aceita anos de 0001 a 9999; datas fora dessa faixa geram erro em vez de um calendário inválido. Datas com frações de segundo e identificadores de evento repetidos são recusados, evitando apresentar um período truncado ou eventos ambíguos. O carimbo de emissão (`DTSTAMP`) de cada evento usa UTC, conforme a [RFC 5545](https://www.rfc-editor.org/rfc/rfc5545#section-3.8.7.2).
3. O controle de concorrência é sincronizado em cada instância de `AgendaProfissionais`; não substitui transações de banco de dados entre processos.
4. Alterar um serviço não modifica preço ou duração de reservas já registradas. Bloqueios adicionados depois de reservas existentes não cancelam automaticamente esses agendamentos.
5. O percentual de ocupação considera a duração do expediente configurado, sem descontar pausas extraordinárias. O relatório financeiro representa **receita prevista**, não pagamentos recebidos.
6. O CSV e o ICS recusam caracteres Unicode incompletos nos campos que seriam codificados (inclusive o ID usado para gerar o UID de ocupação), sem modificar as reservas. O ICS também recusa controles ASCII proibidos pela RFC 5545, sem revelar o conteúdo inválido. O ICS preserva cada quebra textual CRLF, CR ou LF como `\n` escapado, sem criar propriedades adicionais. A exportação de ocupação não lê o nome do cliente para gerar o texto. O CSV também recusa controles C0/C1 (incluindo DEL), exceto tabulação, CR e LF; prefixa apóstrofo em células textuais com gatilhos de fórmula, inclusive após espaços iniciais e marca BOM, e em tabulação/quebra de linha inicial. Essa mitigação não substitui a importação como texto em planilhas que reinterpretam células. O CSV exportado é para planilhas; não é um formato de backup/importação. Evite exportar dados pessoais sem base legal e controle de acesso.

O módulo original de agendamento simples continua em `AgendaService` e `Agendamento`, sem mudança de comportamento. Todos os exemplos usam dados fictícios.

## Guia para contribuir

Veja o [roteiro de testes e manutenção](docs/GUIA_DE_VALIDACAO.md) para validar mudanças com comandos e cenários específicos deste projeto.

## Código e roteiro de estudo

Quais casos de borda exercitam sobreposição, adjacência e cancelamento de horários? O [guia de engenharia reversa](docs/ENGENHARIA_REVERSA.md) reúne o mapa dos módulos e uma pergunta técnica baseada no projeto.

Mantido por [João Junior](https://github.com/juniordev830).
