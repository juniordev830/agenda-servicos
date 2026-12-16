package br.junior.agendamentos;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AgendaProfissionaisTest {
    private final LocalDate segunda = LocalDate.of(2026, 11, 9);
    private AgendaProfissionais agenda;
    private CatalogoServicos catalogo;

    @BeforeEach void configurar() {
        catalogo = new CatalogoServicos();
        catalogo.cadastrar(new Servico("consulta", "Consulta", Duration.ofMinutes(30), 5000));
        catalogo.cadastrar(new Servico("retorno", "Retorno", Duration.ofMinutes(60), 0));
        agenda = new AgendaProfissionais(catalogo);
        CalendarioTrabalho primeiro = new CalendarioTrabalho();
        primeiro.definirDiasUteis(LocalTime.of(9, 0), LocalTime.of(17, 0));
        CalendarioTrabalho segundo = new CalendarioTrabalho();
        segundo.definirDiasUteis(LocalTime.of(9, 0), LocalTime.of(17, 0));
        agenda.cadastrarProfissional("ana", primeiro);
        agenda.cadastrarProfissional("bia", segundo);
    }

    @Test void transferirMantemDadosDaReservaELiberaHorarioOriginal() {
        var inicio = segunda.atTime(9, 0);
        var original = agenda.agendar("ana", "consulta", "Cliente de teste", inicio);
        var transferida = agenda.transferirSeInalterada(original, "bia", inicio);

        assertEquals(new AgendaProfissionais.Reserva(original.id(), "bia", original.codigoServico(),
                original.cliente(), original.horario(), original.precoCentavos(), original.estado()), transferida);
        assertTrue(agenda.disponivel("ana", original.horario()));
        assertFalse(agenda.disponivel("bia", original.horario()));
        assertSame(transferida, agenda.transferirSeInalterada(transferida, "bia", inicio));
        assertThrows(IllegalStateException.class, () -> agenda.cancelarSeInalterada(original));
    }

    @Test void transferenciaRejeitadaNaoAlteraAgenda() {
        var inicio = segunda.atTime(9, 0);
        var original = agenda.agendar("ana", "consulta", "Primeiro", inicio);
        var destino = agenda.agendar("bia", "retorno", "Segundo", inicio);

        assertThrows(IllegalStateException.class,
                () -> agenda.transferirSeInalterada(original, "bia", inicio));
        assertThrows(IllegalArgumentException.class,
                () -> agenda.transferirSeInalterada(original, "bia", inicio.minusHours(1)));
        assertThrows(IllegalArgumentException.class,
                () -> agenda.transferirSeInalterada(original, "inexistente", inicio));
        assertSame(original, agenda.obter(original.id()));
        assertSame(destino, agenda.obter(destino.id()));
        assertEquals(2, agenda.listar().size());

        var transferida = agenda.transferirSeInalterada(original, "bia", inicio.plusHours(1));
        assertEquals(inicio.plusHours(1), transferida.horario().inicio());
        assertEquals(original.horario().duracao(), transferida.horario().duracao());
        agenda.cancelarSeInalterada(transferida);
        assertThrows(IllegalStateException.class,
                () -> agenda.transferirSeInalterada(transferida, "ana", inicio));
    }

    @Test void horarioComFimForaDoCalendarioNaoAlteraReservasNemSequencia() {
        var fimDoCalendario = LocalDate.MAX.atTime(23, 45);
        var erro = assertThrows(IllegalArgumentException.class,
                () -> agenda.agendar("ana", "consulta", "Cliente fictício", fimDoCalendario));
        assertEquals("fim do atendimento fora do intervalo de datas suportado", erro.getMessage());
        assertTrue(agenda.listar().isEmpty());

        var original = agenda.agendar("ana", "consulta", "Cliente fictício", segunda.atTime(9, 0));
        assertEquals("RES-1", original.id());
        assertThrows(IllegalArgumentException.class,
                () -> agenda.reagendarSeInalterada(original, fimDoCalendario));
        assertSame(original, agenda.obter(original.id()));
    }

    @Test void reagendarParaOMesmoHorarioPreservaSnapshotAtivo() {
        var inicio = segunda.atTime(9, 0);
        var original = agenda.agendar("ana", "consulta", "Cliente fictício", inicio);

        assertSame(original, agenda.reagendar(original.id(), inicio));
        assertSame(original, agenda.reagendarSeInalterada(original, inicio));
        assertSame(original, agenda.obter(original.id()));
        assertFalse(agenda.cancelarSeInalterada(original).ativa());
    }

    @Test void ocupacaoNoPeriodoIncluiDiasVaziosSemIdentificarReservas() {
        var terca = segunda.plusDays(1);
        var quarta = segunda.plusDays(2);
        var ativa = agenda.agendar("ana", "consulta", "Cliente fictício", segunda.atTime(9, 0));
        var cancelada = agenda.agendar("ana", "consulta", "Cliente fictício", segunda.atTime(10, 0));
        agenda.cancelar(cancelada.id());
        agenda.agendar("bia", "retorno", "Cliente fictício", segunda.atTime(9, 0));
        agenda.calendario("ana").bloquear(new Intervalo(terca.atTime(9, 0), terca.atTime(10, 0)));
        agenda.calendario("ana").adicionarFeriado(quarta);

        var periodo = agenda.ocupacaoNoPeriodo("ana", segunda, quarta);
        assertEquals(List.of(
                new AgendaProfissionais.OcupacaoDiaria(segunda, 480, 30, 0.0625),
                new AgendaProfissionais.OcupacaoDiaria(terca, 480, 0, 0.0),
                new AgendaProfissionais.OcupacaoDiaria(quarta, 0, 0, 0.0)), periodo);
        for (var dia : periodo) {
            assertEquals(agenda.minutosOcupados("ana", dia.dia()), dia.minutosOcupados());
            assertEquals(agenda.taxaOcupacao("ana", dia.dia()), dia.taxaOcupacao());
        }
        assertThrows(UnsupportedOperationException.class, () -> periodo.clear());
        agenda.cancelar(ativa.id());
        assertEquals(30, periodo.get(0).minutosOcupados());
    }

    @Test void ocupacaoNoPeriodoValidaLimitesSemEstourarCalendario() {
        assertEquals(366, agenda.ocupacaoNoPeriodo("ana", segunda, segunda.plusDays(365)).size());
        assertEquals(LocalDate.MAX, agenda.ocupacaoNoPeriodo("ana",
                LocalDate.MAX, LocalDate.MAX).get(0).dia());
        assertThrows(IllegalArgumentException.class,
                () -> agenda.ocupacaoNoPeriodo("ana", segunda, segunda.minusDays(1)));
        assertThrows(IllegalArgumentException.class,
                () -> agenda.ocupacaoNoPeriodo("ana", segunda, segunda.plusDays(366)));
        assertThrows(IllegalArgumentException.class,
                () -> agenda.ocupacaoNoPeriodo("desconhecido", segunda, segunda));
        assertThrows(NullPointerException.class,
                () -> agenda.ocupacaoNoPeriodo("ana", null, segunda));
    }

    @Test void periodoPorProfissionalIncluiSobreposicaoSemReservasApenasAdjacentes() {
        var cedo = agenda.agendar("ana", "consulta", "Cliente fictício A", segunda.atTime(9, 0));
        var tarde = agenda.agendar("ana", "consulta", "Cliente fictício B", segunda.atTime(10, 0));
        var anterior = agenda.agendar("ana", "consulta", "Cliente fictício C", segunda.atTime(9, 30));
        var outro = agenda.agendar("bia", "consulta", "Cliente fictício D", segunda.atTime(10, 0));
        agenda.agendar("ana", "consulta", "Cliente fictício E", segunda.atTime(10, 30));
        var cancelada = agenda.cancelarSeInalterada(anterior);
        var periodo = new Intervalo(segunda.atTime(9, 30), segunda.atTime(10, 30));

        var recorte = agenda.noPeriodo("ana", periodo);
        assertEquals(List.of(cancelada, tarde), recorte);
        assertEquals(List.of(outro), agenda.noPeriodo("bia", periodo));
        assertTrue(agenda.noPeriodo(periodo).contains(outro));
        assertFalse(agenda.noPeriodo(periodo).contains(cedo));
        assertThrows(UnsupportedOperationException.class, () -> recorte.add(tarde));

        agenda.cancelar(tarde.id());
        assertEquals(List.of(cancelada, tarde), recorte);
        assertTrue(agenda.noPeriodo("ana", new Intervalo(segunda.atTime(11, 0),
                segunda.atTime(11, 30))).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> agenda.noPeriodo("desconhecido", periodo));
        assertThrows(NullPointerException.class, () -> agenda.noPeriodo("ana", null));
    }

    @Test void cancelamentoCondicionalNaoCancelaReservaMovidaMesmoSeVoltouAoHorario() {
        var original = agenda.agendar("ana", "consulta", "Cliente fictício", segunda.atTime(9, 0));
        var mudou = agenda.reagendar(original.id(), segunda.atTime(10, 0));
        assertThrows(IllegalStateException.class, () -> agenda.cancelarSeInalterada(original));
        assertSame(mudou, agenda.obter(original.id()));
        assertFalse(agenda.disponivel("ana", mudou.horario()));

        var voltou = agenda.reagendar(original.id(), original.horario().inicio());
        assertEquals(original, voltou);
        assertThrows(IllegalStateException.class, () -> agenda.cancelarSeInalterada(original));
        assertSame(voltou, agenda.obter(original.id()));
        assertEquals(1, agenda.resumo().confirmadas());
    }

    @Test void cancelamentoCondicionalLiberaVagaUmaVezEConservaHistorico() {
        var ativa = agenda.agendar("ana", "consulta", "Cliente fictício", segunda.atTime(9, 0));
        var identidadeAlheia = ativa.comHorario(ativa.horario());
        assertEquals(ativa, identidadeAlheia);
        assertThrows(IllegalStateException.class, () -> agenda.cancelarSeInalterada(identidadeAlheia));
        assertFalse(agenda.disponivel("ana", ativa.horario()));

        var cancelada = agenda.cancelarSeInalterada(ativa);
        assertSame(cancelada, agenda.obter(ativa.id()));
        assertEquals(ativa.cancelar(), cancelada);
        assertTrue(agenda.disponivel("ana", ativa.horario()));
        assertEquals(1, agenda.resumo().canceladas());
        assertThrows(IllegalStateException.class, () -> agenda.cancelarSeInalterada(ativa));
        assertFalse(agenda.cancelar(ativa.id()));
    }

    @Test void reservasSaoIndependentesPorProfissional() {
        var primeira = agenda.agendar("ana", "consulta", "Cliente 1", segunda.atTime(9, 0));
        var segundaReserva = agenda.agendar("bia", "consulta", "Cliente 2", segunda.atTime(9, 0));
        assertNotEquals(primeira.id(), segundaReserva.id());
        assertEquals(2, agenda.listarAtivas().size());
        assertFalse(agenda.disponivel("ana", primeira.horario()));
        assertFalse(agenda.disponivel("bia", segundaReserva.horario()));
        assertThrows(IllegalStateException.class, () -> agenda.agendar(
                "ana", "consulta", "Outro", segunda.atTime(9, 15)));
        assertEquals(2, agenda.resumo().confirmadas());
        assertEquals(10000, agenda.resumo().faturamentoPrevistoCentavos());
    }

    @Test void reagendamentoConservaIdEPrecoHistorico() {
        var original = agenda.agendar("ana", "consulta", "Maria", segunda.atTime(9, 0));
        catalogo.atualizar(catalogo.obter("consulta").comPreco(8000));
        var alterada = agenda.reagendar(original.id(), segunda.atTime(10, 0));
        assertEquals(original.id(), alterada.id());
        assertEquals(5000, alterada.precoCentavos());
        assertEquals(segunda.atTime(10, 0), agenda.obter(original.id()).horario().inicio());
        assertTrue(agenda.disponivel("ana", original.horario()));
        assertEquals(1, agenda.listarAtivas().size());
    }

    @Test void reagendamentoRejeitadoNaoAlteraReservaOriginal() {
        var primeira = agenda.agendar("ana", "consulta", "Joana", segunda.atTime(9, 0));
        var segundaReserva = agenda.agendar("ana", "consulta", "Paulo", segunda.atTime(10, 0));
        assertThrows(IllegalStateException.class, () -> agenda.reagendar(
                segundaReserva.id(), segunda.atTime(9, 0)));
        assertEquals(segunda.atTime(10, 0), agenda.obter(segundaReserva.id()).horario().inicio());
        assertThrows(IllegalArgumentException.class, () -> agenda.reagendar(
                primeira.id(), segunda.atTime(18, 0)));
        assertEquals(segunda.atTime(9, 0), agenda.obter(primeira.id()).horario().inicio());
    }

    @Test void recusaSobrescreverReagendamentoDeSnapshotAntigoMesmoComDestinoLivre() {
        var original = agenda.agendar("ana", "consulta", "Cliente fictício", segunda.atTime(9, 0));
        catalogo.atualizar(catalogo.obter("consulta").comPreco(8000));
        var atualizada = agenda.reagendarSeInalterada(original, segunda.atTime(10, 0));
        assertEquals(original.id(), atualizada.id());
        assertEquals(original.precoCentavos(), atualizada.precoCentavos());
        assertEquals(original.horario().duracao(), atualizada.horario().duracao());
        assertThrows(IllegalStateException.class,
                () -> agenda.reagendarSeInalterada(original, segunda.atTime(11, 0)));
        assertSame(atualizada, agenda.obter(original.id()));

        var voltou = agenda.reagendarSeInalterada(atualizada, segunda.atTime(9, 0));
        assertEquals(original, voltou);
        assertNotSame(original, voltou);
        assertThrows(IllegalStateException.class,
                () -> agenda.reagendarSeInalterada(original, segunda.atTime(11, 0)));
        assertSame(voltou, agenda.obter(original.id()));
    }

    @Test void conflitoOuCancelamentoNaoAlteraEstadoNoReagendamentoCondicional() {
        var original = agenda.agendar("ana", "consulta", "Cliente fictício A", segunda.atTime(9, 0));
        var bloqueio = agenda.agendar("ana", "consulta", "Cliente fictício B", segunda.atTime(10, 0));
        assertThrows(IllegalStateException.class,
                () -> agenda.reagendarSeInalterada(original, segunda.atTime(10, 0)));
        assertSame(original, agenda.obter(original.id()));
        assertSame(bloqueio, agenda.obter(bloqueio.id()));
        assertTrue(agenda.cancelar(original.id()));

        var cancelada = agenda.obter(original.id());
        assertThrows(IllegalStateException.class,
                () -> agenda.reagendarSeInalterada(original, segunda.atTime(11, 0)));
        assertThrows(IllegalStateException.class,
                () -> agenda.reagendarSeInalterada(cancelada, segunda.atTime(11, 0)));
        assertSame(cancelada, agenda.obter(original.id()));
        assertEquals(1, agenda.resumo().canceladas());
    }

    @Test void snapshotIgualDeOutraInstanciaNaoPodeReagendarLocalmente() {
        var original = agenda.agendar("ana", "consulta", "Cliente fictício", segunda.atTime(9, 0));
        var outra = new AgendaProfissionais(catalogo);
        outra.cadastrarProfissional("ana", agenda.calendario("ana"));
        var snapshotDeOutra = outra.agendar("ana", "consulta", "Cliente fictício", segunda.atTime(9, 0));

        assertEquals(original, snapshotDeOutra);
        assertThrows(IllegalStateException.class,
                () -> agenda.reagendarSeInalterada(snapshotDeOutra, segunda.atTime(11, 0)));
        assertSame(original, agenda.obter(original.id()));
        assertSame(snapshotDeOutra, outra.obter(snapshotDeOutra.id()));
    }

    @Test void cancelamentoPreservaHistoricoELiberaHorario() {
        var reserva = agenda.agendar("ana", "consulta", "Ana", segunda.atTime(9, 0));
        assertTrue(agenda.cancelar(reserva.id()));
        assertFalse(agenda.cancelar(reserva.id()));
        assertFalse(agenda.cancelar("nao-existe"));
        assertTrue(agenda.disponivel("ana", reserva.horario()));
        assertEquals(0, agenda.listarAtivas().size());
        assertEquals(1, agenda.listar().size());
        assertEquals(AgendaProfissionais.Estado.CANCELADA, agenda.obter(reserva.id()).estado());
        assertEquals(1, agenda.resumo().canceladas());
        assertThrows(IllegalStateException.class, () -> agenda.reagendar(
                reserva.id(), segunda.atTime(11, 0)));
    }

    @Test void consultasDeClienteDiaEPeriodo() {
        var maria = agenda.agendar("ana", "consulta", "Maria", segunda.atTime(9, 0));
        agenda.agendar("bia", "consulta", "maria", segunda.atTime(10, 0));
        agenda.agendar("ana", "retorno", "Pedro", segunda.plusDays(1).atTime(9, 0));
        assertEquals(2, agenda.porCliente("MARIA").size());
        assertEquals(2, agenda.porProfissional("ana").size());
        assertEquals(2, agenda.noDia(segunda).size());
        assertEquals(1, agenda.noPeriodo(new Intervalo(
                segunda.atTime(9, 0), segunda.atTime(9, 30))).size());
        assertEquals(maria.id(), agenda.noPeriodo(new Intervalo(
                segunda.atTime(9, 0), segunda.atTime(9, 30))).get(0).id());
        assertThrows(UnsupportedOperationException.class, () -> agenda.listar().clear());
    }

    @Test void agendaDiariaFiltraProfissionalEMantemHistoricoEmOrdem() {
        var posterior = agenda.agendar("ana", "consulta", "Cliente 1", segunda.atTime(10, 0));
        var anterior = agenda.agendar("ana", "consulta", "Cliente 2", segunda.atTime(9, 0));
        agenda.agendar("bia", "consulta", "Cliente 3", segunda.atTime(9, 0));
        agenda.agendar("ana", "consulta", "Cliente 4", segunda.plusDays(1).atTime(9, 0));
        agenda.cancelar(anterior.id());

        var recorte = agenda.noDia("ana", segunda);
        assertEquals(List.of(anterior.id(), posterior.id()), recorte.stream()
                .map(AgendaProfissionais.Reserva::id).toList());
        assertEquals(AgendaProfissionais.Estado.CANCELADA, recorte.get(0).estado());
        assertEquals(3, agenda.noDia(segunda).size());
        assertThrows(UnsupportedOperationException.class, recorte::clear);

        agenda.agendar("ana", "consulta", "Cliente 5", segunda.atTime(11, 0));
        assertEquals(2, recorte.size());
        assertEquals(3, agenda.noDia("ana", segunda).size());
    }

    @Test void agendaDiariaValidaProfissionalEDia() {
        assertEquals(List.of(), agenda.noDia("ana", segunda));
        assertThrows(IllegalArgumentException.class, () -> agenda.noDia("desconhecido", segunda));
        assertThrows(NullPointerException.class, () -> agenda.noDia("ana", null));
    }

    @Test void horariosLivresConsideramPausasFeriadosEBloqueios() {
        agenda.agendar("ana", "consulta", "Maria", segunda.atTime(9, 0));
        var livres = agenda.horariosLivres("ana", "consulta", segunda, Duration.ofMinutes(30));
        assertEquals(15, livres.size());
        assertEquals(segunda.atTime(9, 30), livres.get(0).inicio());
        agenda.calendario("ana").bloquear(new Intervalo(segunda.atTime(10, 0),
                segunda.atTime(11, 0)));
        assertEquals(13, agenda.horariosLivres("ana", "consulta", segunda,
                Duration.ofMinutes(30)).size());
        agenda.calendario("ana").adicionarFeriado(segunda);
        assertTrue(agenda.horariosLivres("ana", "consulta", segunda,
                Duration.ofMinutes(30)).isEmpty());
        assertEquals(0, agenda.taxaOcupacao("ana", segunda));
    }

    @Test void proximoHorarioRespeitaLimitesEBuscaMultiDia() {
        agenda.calendario("ana").adicionarFeriado(segunda);
        var proximo = agenda.proximoHorario("ana", "consulta", segunda, 3,
                Duration.ofMinutes(30)).orElseThrow();
        assertEquals(segunda.plusDays(1).atTime(9, 0), proximo.inicio());
        assertTrue(agenda.proximoHorario("ana", "consulta", segunda, 1,
                Duration.ofMinutes(30)).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> agenda.proximoHorario(
                "ana", "consulta", segunda, 367, Duration.ofMinutes(30)));
        assertThrows(IllegalArgumentException.class, () -> agenda.proximoHorario(
                "ana", "consulta", segunda, 0, Duration.ofMinutes(30)));
    }

    @Test void proximoHorarioTerminaNaUltimaDataRepresentavel() {
        var ultimoDia = LocalDate.MAX;
        var calendario = agenda.calendario("ana");
        calendario.definirExpediente(ultimoDia.getDayOfWeek(), List.of(
                new CalendarioTrabalho.Expediente(LocalTime.of(9, 0), LocalTime.of(10, 0))));
        var passo = Duration.ofMinutes(30);

        assertEquals(ultimoDia.atTime(9, 0),
                agenda.proximoHorario("ana", "consulta", ultimoDia, 2, passo).orElseThrow().inicio());
        assertTrue(agenda.proximoHorarioAPartirDe(
                "ana", "consulta", ultimoDia.atTime(10, 0), 2, passo).isEmpty());
        calendario.adicionarFeriado(ultimoDia);
        assertTrue(agenda.proximoHorario("ana", "consulta", ultimoDia, 366, passo).isEmpty());
    }

    @Test void proximoHorarioComReferenciaPreservaLimiteInclusivoEGrade() {
        var meiaHora = Duration.ofMinutes(30);
        var abertura = segunda.atTime(9, 0);

        assertEquals(abertura, agenda.proximoHorarioAPartirDe(
                "ana", "consulta", abertura, 1, meiaHora).orElseThrow().inicio());
        assertEquals(segunda.atTime(9, 30), agenda.proximoHorarioAPartirDe(
                "ana", "consulta", abertura.plusSeconds(1), 1, meiaHora).orElseThrow().inicio());

        agenda.agendar("ana", "consulta", "Cliente fictício", segunda.atTime(9, 30));
        var vaga = agenda.proximoHorarioAPartirDe(
                "ana", "consulta", segunda.atTime(9, 12), 1, meiaHora).orElseThrow();
        assertEquals(segunda.atTime(10, 0), vaga.inicio());
        assertEquals(segunda.atTime(10, 30), vaga.fim());
        assertEquals(abertura, agenda.proximoHorario("ana", "consulta", segunda, 1,
                meiaHora).orElseThrow().inicio());
        assertEquals(1, agenda.listar().size());
    }

    @Test void proximoHorarioComReferenciaRespeitaUltimoSlotELimiteDeDias() {
        var passo = Duration.ofMinutes(30);
        var ultimo = segunda.atTime(16, 30);
        assertEquals(ultimo, agenda.proximoHorarioAPartirDe(
                "ana", "consulta", ultimo, 1, passo).orElseThrow().inicio());
        assertTrue(agenda.proximoHorarioAPartirDe(
                "ana", "consulta", ultimo.plusSeconds(1), 1, passo).isEmpty());
        assertEquals(segunda.plusDays(1).atTime(9, 0), agenda.proximoHorarioAPartirDe(
                "ana", "consulta", ultimo.plusSeconds(1), 2, passo).orElseThrow().inicio());
        assertThrows(IllegalArgumentException.class, () -> agenda.proximoHorarioAPartirDe(
                "ana", "consulta", ultimo, 0, passo));
    }

    @Test void servicoInativoNaoPodeSerAgendado() {
        catalogo.desativar("consulta");
        assertThrows(IllegalArgumentException.class, () -> agenda.agendar(
                "ana", "consulta", "Cliente", segunda.atTime(9, 0)));
        assertThrows(IllegalArgumentException.class, () -> agenda.horariosLivres(
                "ana", "consulta", segunda, Duration.ofMinutes(30)));
        assertThrows(IllegalArgumentException.class, () -> agenda.agendar(
                "desconhecido", "retorno", "Cliente", segunda.atTime(9, 0)));
        assertThrows(IllegalArgumentException.class, () -> agenda.cadastrarProfissional(
                "ana", new CalendarioTrabalho()));
        assertThrows(IllegalArgumentException.class, () -> agenda.obter("desconhecido"));
    }

    @Test void relatorioCalculaMinutosReceitaETaxa() {
        agenda.agendar("ana", "consulta", "Maria", segunda.atTime(9, 0));
        agenda.agendar("ana", "retorno", "Pedro", segunda.atTime(10, 0));
        var cancelada = agenda.agendar("bia", "consulta", "Carlos", segunda.atTime(11, 0));
        agenda.cancelar(cancelada.id());
        assertEquals(90, agenda.resumo().minutosReservados());
        assertEquals(5000, agenda.resumo().faturamentoPrevistoCentavos());
        assertEquals(2, agenda.resumo().confirmadas());
        assertEquals(1, agenda.resumo().canceladas());
        assertEquals(90, agenda.minutosOcupados("ana", segunda));
        assertEquals(90.0 / 480, agenda.taxaOcupacao("ana", segunda), 0.00001);
    }
}
