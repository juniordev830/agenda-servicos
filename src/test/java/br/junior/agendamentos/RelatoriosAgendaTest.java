package br.junior.agendamentos;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RelatoriosAgendaTest {
    private final LocalDate segunda = LocalDate.of(2026, 11, 9);

    private AgendaProfissionais.Reserva reserva(String id, String profissional, String cliente,
                                                 int hora, long preco,
                                                 AgendaProfissionais.Estado estado) {
        LocalDateTime inicio = segunda.atTime(hora, 0);
        return new AgendaProfissionais.Reserva(id, profissional, "consulta", cliente,
                new Intervalo(inicio, inicio.plus(Duration.ofMinutes(30))), preco, estado);
    }

    @Test void cargaNoPeriodoRecortaEUneIntervalosSobrepostos() {
        var ativa = reserva("id-privado", "profissional-privado", "cliente-privado",
                9, 100, AgendaProfissionais.Estado.CONFIRMADA);
        var janela = new Intervalo(segunda.atTime(9, 10), segunda.atTime(11, 0));
        var sobreposta = ativa.comHorario(new Intervalo(segunda.atTime(9, 20), segunda.atTime(10, 0)));
        var consecutiva = ativa.comHorario(new Intervalo(segunda.atTime(10, 0), segunda.atTime(10, 15)));
        var separada = ativa.comHorario(new Intervalo(segunda.atTime(10, 30), segunda.atTime(11, 30)));
        var tocaFim = ativa.comHorario(new Intervalo(segunda.atTime(11, 0), segunda.atTime(11, 30)));
        var tocaInicio = ativa.comHorario(new Intervalo(segunda.atTime(8, 0), segunda.atTime(9, 10)));
        var entrada = List.of(separada, tocaFim, sobreposta, consecutiva, ativa, tocaInicio, separada.cancelar());
        var carga = RelatoriosAgenda.cargaNoPeriodo(entrada, janela);
        assertEquals(new RelatoriosAgenda.CargaPeriodo(4, Duration.ofMinutes(105),
                Duration.ofMinutes(95), Duration.ofMinutes(15)), carga);
        assertFalse(carga.toString().contains("privado"));
        assertEquals(7, entrada.size());
        assertTrue(ativa.ativa());
    }

    @Test void cargaNoPeriodoVaziaExtremaEPrecisao() {
        var janela = new Intervalo(segunda.atTime(23, 59, 59, 500_000_000),
                segunda.plusDays(1).atTime(0, 0, 1));
        var ativa = reserva("1", "ana", "Cliente fictício", 9, 100,
                AgendaProfissionais.Estado.CONFIRMADA).comHorario(new Intervalo(
                        segunda.atTime(23, 0), segunda.plusDays(1).atTime(0, 0)));
        assertEquals(new RelatoriosAgenda.CargaPeriodo(1, Duration.ofMillis(500),
                Duration.ofMillis(500), Duration.ofSeconds(1)),
                RelatoriosAgenda.cargaNoPeriodo(List.of(ativa), janela));
        assertEquals(new RelatoriosAgenda.CargaPeriodo(0, Duration.ZERO, Duration.ZERO, janela.duracao()),
                RelatoriosAgenda.cargaNoPeriodo(List.of(ativa.cancelar()), janela));
        assertThrows(NullPointerException.class, () -> RelatoriosAgenda.cargaNoPeriodo(
                java.util.Arrays.asList(ativa, null), janela));
        assertThrows(NullPointerException.class, () -> RelatoriosAgenda.cargaNoPeriodo(List.of(), null));
    }

    @Test void resumoMensalPorInicioIncluiCanceladasSemExporIdentidades() {
        var ativa = reserva("id-privado", "profissional-privado", "cliente-privado",
                9, 2500, AgendaProfissionais.Estado.CONFIRMADA);
        var virada = ativa.comHorario(new Intervalo(LocalDateTime.of(2026, 12, 31, 23, 45),
                LocalDateTime.of(2027, 1, 1, 0, 15)));
        var janeiro = ativa.comHorario(new Intervalo(LocalDateTime.of(2027, 1, 1, 10, 0),
                LocalDateTime.of(2027, 1, 1, 10, 0, 30)));
        var fora = ativa.comHorario(new Intervalo(LocalDateTime.of(2027, 1, 2, 9, 0),
                LocalDateTime.of(2027, 1, 2, 9, 30)));
        var entrada = List.of(janeiro, fora, virada, janeiro.cancelar(), ativa);
        var resumo = RelatoriosAgenda.resumoMensal(entrada, LocalDate.of(2026, 12, 31),
                LocalDate.of(2027, 1, 1));
        var dez = java.time.YearMonth.of(2026, 12);
        var jan = java.time.YearMonth.of(2027, 1);
        assertEquals(List.of(dez, jan), List.copyOf(resumo.keySet()));
        assertEquals(new RelatoriosAgenda.ResumoMensal(1, 0, Duration.ofMinutes(30)), resumo.get(dez));
        assertEquals(new RelatoriosAgenda.ResumoMensal(1, 1, Duration.ofSeconds(30)), resumo.get(jan));
        assertFalse(resumo.toString().contains("privado"));
        assertTrue(janeiro.ativa());
        assertEquals(5, entrada.size());
        assertThrows(UnsupportedOperationException.class, resumo::clear);
    }

    @Test void resumoMensalValidaPeriodoEPermiteMesSomenteCancelado() {
        var cancelada = reserva("1", "ana", "Cliente A", 9, 100,
                AgendaProfissionais.Estado.CANCELADA);
        assertEquals(new RelatoriosAgenda.ResumoMensal(0, 1, Duration.ZERO),
                RelatoriosAgenda.resumoMensal(List.of(cancelada), segunda, segunda)
                        .get(java.time.YearMonth.from(segunda)));
        assertTrue(RelatoriosAgenda.resumoMensal(List.of(cancelada), segunda.plusDays(1),
                segunda.plusDays(1)).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> RelatoriosAgenda.resumoMensal(
                List.of(), segunda.plusDays(1), segunda));
        assertThrows(NullPointerException.class, () -> RelatoriosAgenda.resumoMensal(
                java.util.Arrays.asList(cancelada, null), segunda.plusDays(1), segunda.plusDays(1)));
    }

    @Test void demandaSemanalPorDiaDaSemanaContaIniciosEIgnoraCanceladas() {
        var a = reserva("1", "ana", "Cliente A", 9, 100, AgendaProfissionais.Estado.CONFIRMADA);
        var b = reserva("2", "bia", "Cliente B", 10, 200, AgendaProfissionais.Estado.CONFIRMADA);
        var outroDia = a.comHorario(new Intervalo(segunda.plusDays(6).atTime(23, 50),
                segunda.plusDays(7).atTime(0, 20)));
        var contagens = RelatoriosAgenda.demandaPorDiaDaSemana(List.of(outroDia, a, b, b.cancelar()));
        assertEquals(List.of(java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.SUNDAY),
                List.copyOf(contagens.keySet()));
        assertEquals(2L, contagens.get(java.time.DayOfWeek.MONDAY));
        assertEquals(1L, contagens.get(java.time.DayOfWeek.SUNDAY));
        assertTrue(RelatoriosAgenda.demandaPorDiaDaSemana(List.of(b.cancelar())).isEmpty());
        assertThrows(UnsupportedOperationException.class, contagens::clear);
    }

    @Test void agrupamentoConsideraSomenteReceitaConfirmada() {
        var uma = reserva("1", "ana", "Maria", 9, 2500, AgendaProfissionais.Estado.CONFIRMADA);
        var duas = reserva("2", "ana", "Pedro", 10, 3000, AgendaProfissionais.Estado.CANCELADA);
        var tres = reserva("3", "bia", "Carla", 11, 4500, AgendaProfissionais.Estado.CONFIRMADA);
        var resumo = RelatoriosAgenda.porProfissional(List.of(uma, duas, tres));
        assertEquals(2, resumo.size());
        assertEquals(1, resumo.get("ana").confirmadas());
        assertEquals(1, resumo.get("ana").canceladas());
        assertEquals(30, resumo.get("ana").minutosReservados());
        assertEquals(2500, resumo.get("ana").receitaPrevistaCentavos());
        assertEquals(4500, resumo.get("bia").receitaPrevistaCentavos());
        assertThrows(UnsupportedOperationException.class, () -> resumo.clear());
    }

    @Test void demandaPorServicoAgrupaProfissionaisSemIncluirCanceladas() {
        var inicio = segunda.atTime(9, 0);
        var horario = new Intervalo(inicio, inicio.plusMinutes(30));
        var confirmada = AgendaProfissionais.Estado.CONFIRMADA;
        var dados = List.of(
                new AgendaProfissionais.Reserva("1", "ana", "triagem", "Cliente A", horario, 100, confirmada),
                new AgendaProfissionais.Reserva("2", "bia", "consulta", "Cliente B", horario, 200, confirmada),
                new AgendaProfissionais.Reserva("3", "bia", "triagem", "Cliente C", horario, 300, confirmada),
                new AgendaProfissionais.Reserva("4", "ana", "outra", "Cliente D", horario, 400,
                        AgendaProfissionais.Estado.CANCELADA));
        var contagens = RelatoriosAgenda.demandaPorServico(dados);
        assertEquals(List.of("consulta", "triagem"), List.copyOf(contagens.keySet()));
        assertEquals(java.util.Map.of("consulta", 1L, "triagem", 2L), contagens);
        assertTrue(RelatoriosAgenda.demandaPorServico(List.of(dados.get(3))).isEmpty());
        assertThrows(UnsupportedOperationException.class, contagens::clear);
        assertEquals(4, dados.size());
    }

    @Test void demandaDiariaIgnoraCancelamentos() {
        var uma = reserva("1", "ana", "Maria", 9, 2500, AgendaProfissionais.Estado.CONFIRMADA);
        var duas = reserva("2", "ana", "Pedro", 10, 3000, AgendaProfissionais.Estado.CANCELADA);
        var tres = reserva("3", "bia", "Carla", 11, 4500, AgendaProfissionais.Estado.CONFIRMADA);
        var contagens = RelatoriosAgenda.demandaDiaria(List.of(uma, duas, tres));
        assertEquals(1, contagens.size());
        assertEquals(2L, contagens.get(segunda));
        assertTrue(RelatoriosAgenda.demandaDiaria(List.of(duas)).isEmpty());
    }

    @Test void demandaDiariaMantemOrdemCronologicaEmDatasDistantes() {
        var ativa = reserva("1", "ana", "Maria", 9, 2500, AgendaProfissionais.Estado.CONFIRMADA);
        var datas = List.of(segunda.minusYears(1), segunda.minusDays(3), segunda,
                segunda.plusDays(2), segunda.plusMonths(1), segunda.plusYears(3));
        var embaralhadas = new java.util.ArrayList<AgendaProfissionais.Reserva>();
        for (int i : new int[] {4, 2, 0, 5, 3, 1}) {
            var inicio = datas.get(i).atTime(9, 0);
            embaralhadas.add(ativa.comHorario(new Intervalo(inicio, inicio.plusMinutes(30))));
        }
        embaralhadas.add(ativa);
        embaralhadas.add(ativa.cancelar());
        var resultado = RelatoriosAgenda.demandaDiaria(embaralhadas);
        assertEquals(datas, List.copyOf(resultado.keySet()));
        assertEquals(2L, resultado.get(segunda));
        assertThrows(UnsupportedOperationException.class, () -> resultado.clear());
    }

    @Test void csvEscapaAspasVirgulasQuebrasEFolhasDeCalculo() {
        var reserva = reserva("1", "ana", "=SUM(1,1),\"teste\"\nLinha 2",
                9, 2500, AgendaProfissionais.Estado.CONFIRMADA);
        String csv = RelatoriosAgenda.csv(List.of(reserva));
        assertTrue(csv.startsWith("id,profissional,servico,cliente,inicio,fim,preco_centavos,estado\r\n"));
        assertTrue(csv.contains("\"'=SUM(1,1),\"\"teste\"\"\nLinha 2\""));
        assertTrue(csv.contains(",2500,CONFIRMADA\r\n"));
        assertEquals(1, csv.split("CONFIRMADA").length - 1);
        assertEquals(1, RelatoriosAgenda.csv(List.of()).split("\r\n").length);
    }

    @Test void csvProtegeFormulasMesmoComEspacosIniciais() {
        for (String cliente : List.of(" =1+1", "\u00a0+1", "\ufeff-1", "\n@A1",
                "\tCliente", "\rCliente", "\nCliente")) {
            var r = reserva("1", "ana", cliente, 9, 100, AgendaProfissionais.Estado.CONFIRMADA);
            assertTrue(RelatoriosAgenda.csv(List.of(r)).contains("\"'" + cliente + "\""));
            assertEquals(cliente, r.cliente());
        }
        var r = reserva("2", "ana", " Nome comum ", 9, 100, AgendaProfissionais.Estado.CONFIRMADA);
        assertTrue(RelatoriosAgenda.csv(List.of(r)).contains("\" Nome comum \""));
    }

    @Test void csvRecusaControlesC0EC1InvalidosSemExporConteudo() {
        for (char controle : new char[] {0, 8, 11, 12, 27, 31, 127, 128, 133, 159}) {
            var r = reserva("1", "ana", "Cliente " + controle + " privado", 9, 100,
                    AgendaProfissionais.Estado.CONFIRMADA);
            var erro = assertThrows(IllegalArgumentException.class,
                    () -> RelatoriosAgenda.csv(List.of(r)));
            assertFalse(erro.getMessage().contains("privado"));
        }
    }

    @Test void calendarioIcsEscapaTextoENaoIncluiCanceladas() {
        var uma = reserva("1", "ana", "Maria,Silva;Teste\nNova",
                9, 2500, AgendaProfissionais.Estado.CONFIRMADA);
        var cancelada = reserva("2", "ana", "Pedro", 10,
                3000, AgendaProfissionais.Estado.CANCELADA);
        String ics = RelatoriosAgenda.ics(List.of(uma, cancelada), "Agenda, Profissionais");
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"));
        assertTrue(ics.contains("X-WR-CALNAME:Agenda\\, Profissionais"));
        assertEquals(1, ics.lines().filter(linha -> linha.matches("DTSTAMP:[0-9]{8}T[0-9]{6}Z")).count());
        assertTrue(ics.contains("DTSTART:20261109T090000\r\n"));
        assertTrue(ics.contains("DTEND:20261109T093000"));
        assertTrue(ics.contains("Maria\\,Silva\\;Teste\\nNova"));
        assertTrue(ics.contains("UID:1@agenda-servicos"));
        assertFalse(ics.contains("UID:2@agenda-servicos"));
        assertTrue(ics.endsWith("END:VCALENDAR\r\n"));
    }

    @Test void calendarioPreservaQuebrasCrLfECrIsoladoSemInjetarPropriedades() {
        var r = reserva("1", "ana", "Ficha\rLinha 2\r\nLinha 3\nLinha 4", 9,
                100, AgendaProfissionais.Estado.CONFIRMADA);
        String ics = RelatoriosAgenda.ics(List.of(r), "Agenda\rX-EXTRA:teste");
        String desdobrado = ics.replace("\r\n ", "");
        assertTrue(desdobrado.contains("X-WR-CALNAME:Agenda\\nX-EXTRA:teste\r\n"));
        assertTrue(desdobrado.contains("DESCRIPTION:Cliente: Ficha\\nLinha 2\\nLinha 3\\nLinha 4"
                + " | Profissional: ana\r\n"));
        assertFalse(desdobrado.contains("\r\nX-EXTRA:"));
        assertEquals("Ficha\rLinha 2\r\nLinha 3\nLinha 4", r.cliente());
    }

    @Test void calendarioRegistraMesmoInstanteUtcPorEventoSemAlterarHorariosLocais() {
        var uma = reserva("1", "ana", "Maria", 9, 2500, AgendaProfissionais.Estado.CONFIRMADA);
        var duas = reserva("2", "bia", "João", 10, 2500, AgendaProfissionais.Estado.CONFIRMADA);
        var carimbo = Instant.parse("2026-11-09T01:02:03.123Z");
        var agenda = RelatoriosAgenda.ics(List.of(uma, duas), "Teste", carimbo);
        assertEquals(List.of("DTSTAMP:20261109T010203Z", "DTSTAMP:20261109T010203Z"),
                agenda.lines().filter(linha -> linha.startsWith("DTSTAMP:")).toList());
        assertEquals(List.of("DTSTART:20261109T090000", "DTSTART:20261109T100000"),
                agenda.lines().filter(linha -> linha.startsWith("DTSTART:")).toList());
    }

    @Test void calendarioDobraLinhasUtf8SemPerderTexto() {
        String nome = "a".repeat(60) + "🌻" + "São João;".repeat(11);
        String cliente = "João 🌻,".repeat(15);
        String id = "reserva".repeat(20);
        var reserva = reserva(id, "ana", cliente, 9, 2500,
                AgendaProfissionais.Estado.CONFIRMADA);

        String ics = RelatoriosAgenda.ics(List.of(reserva), nome, Instant.EPOCH);
        assertTrue(ics.contains("\r\n 🌻"));
        for (String linha : ics.split("\r\n")) {
            byte[] bytes = linha.getBytes(StandardCharsets.UTF_8);
            assertTrue(bytes.length <= 75, linha);
            assertEquals(linha, new String(bytes, StandardCharsets.UTF_8));
        }
        String desdobrado = ics.replace("\r\n ", "");
        assertTrue(desdobrado.contains("X-WR-CALNAME:" + nome.replace(";", "\\;") + "\r\n"));
        assertTrue(desdobrado.contains("UID:" + id + "@agenda-servicos\r\n"));
        assertTrue(desdobrado.contains("DESCRIPTION:Cliente: "
                + cliente.replace(",", "\\,") + " | Profissional: ana\r\n"));
    }

    @Test void calendarioDeOcupacaoMostraApenasHorariosConfirmadosSemDetalhes() {
        var ativa = reserva("id-123-reserva", "profissional-ficticio", "Cliente Fictício", 9,
                987654, AgendaProfissionais.Estado.CONFIRMADA);
        var cancelada = reserva("id-456-reserva", "outro-profissional", "Outro Cliente", 10,
                987654, AgendaProfissionais.Estado.CANCELADA);
        var origem = UUID.fromString("153171cd-cff2-48bc-90ae-75a4581c2c53");

        String ics = RelatoriosAgenda.icsOcupacao(List.of(ativa, cancelada), origem);
        assertTrue(ics.contains("SUMMARY:Ocupado\r\n"));
        assertTrue(ics.contains("TRANSP:OPAQUE\r\n"));
        assertTrue(ics.contains("DTSTART:20261109T090000\r\n"));
        assertTrue(ics.contains("DTEND:20261109T093000\r\n"));
        assertEquals(1, ics.lines().filter(linha -> linha.equals("BEGIN:VEVENT")).count());
        assertEquals(1, ics.lines().filter(linha -> linha.matches("DTSTAMP:[0-9]{8}T[0-9]{6}Z")).count());
        for (String detalhe : List.of("DESCRIPTION:", "consulta", "id-123-reserva",
                "profissional-ficticio", "Cliente Fictício", "987654")) {
            assertFalse(ics.contains(detalhe), detalhe);
        }
        String completo = RelatoriosAgenda.ics(List.of(ativa), "Completo");
        assertTrue(completo.contains("Cliente Fictício"));
        assertNotEquals(uid(completo), uid(ics));
        assertFalse(RelatoriosAgenda.icsOcupacao(List.of(cancelada), origem).contains("BEGIN:VEVENT"));
    }

    @Test void calendarioDeOcupacaoMantemUidNoReagendamentoESeparaOrigens() {
        var ativa = reserva("RES-1", "ana", "Cliente Fictício", 9,
                1000, AgendaProfissionais.Estado.CONFIRMADA);
        var outra = reserva("RES-2", "bia", "Outro Cliente", 9,
                1000, AgendaProfissionais.Estado.CONFIRMADA);
        var movida = ativa.comHorario(new Intervalo(segunda.atTime(10, 0), segunda.atTime(10, 30)));
        var origemA = UUID.fromString("153171cd-cff2-48bc-90ae-75a4581c2c53");
        var origemB = UUID.fromString("937ba0d7-bd4e-4117-a859-c342e132de6e");

        var identidade = uid(RelatoriosAgenda.icsOcupacao(List.of(ativa), origemA));
        assertEquals(identidade, uid(RelatoriosAgenda.icsOcupacao(List.of(movida), origemA)));
        assertNotEquals(identidade, uid(RelatoriosAgenda.icsOcupacao(List.of(ativa), origemB)));
        assertNotEquals(identidade, uid(RelatoriosAgenda.icsOcupacao(List.of(outra), origemA)));
        assertThrows(NullPointerException.class, () -> RelatoriosAgenda.icsOcupacao(List.of(ativa), null));
    }

    @Test void calendarioRecusaUidDuplicadoSemExporId() {
        var ativa = reserva("id-ficticio", "ana", "Cliente A", 9, 100,
                AgendaProfissionais.Estado.CONFIRMADA);
        var movida = ativa.comHorario(new Intervalo(segunda.atTime(10, 0), segunda.atTime(10, 30)));
        var origem = UUID.fromString("153171cd-cff2-48bc-90ae-75a4581c2c53");
        var dados = List.of(ativa, movida);
        var erro = assertThrows(IllegalArgumentException.class,
                () -> RelatoriosAgenda.ics(dados, "Teste"));
        assertFalse(erro.getMessage().contains("id-ficticio"));
        assertThrows(IllegalArgumentException.class, () -> RelatoriosAgenda.icsOcupacao(dados, origem));
        assertEquals(1, RelatoriosAgenda.ics(List.of(ativa, ativa.cancelar()), "Teste")
                .lines().filter(l -> l.equals("BEGIN:VEVENT")).count());
    }

    @Test void calendarioNaoTruncaFracoesDeSegundo() {
        var ativa = reserva("1", "ana", "Cliente A", 9, 100, AgendaProfissionais.Estado.CONFIRMADA);
        var inicio = segunda.atTime(9, 0);
        var curto = ativa.comHorario(new Intervalo(inicio.plusNanos(1), inicio.plusNanos(100)));
        var fracaoFim = ativa.comHorario(new Intervalo(inicio, inicio.plusMinutes(1).plusNanos(1)));
        for (var r : List.of(curto, fracaoFim)) {
            assertThrows(IllegalArgumentException.class, () -> RelatoriosAgenda.ics(List.of(r), "Teste"));
            assertThrows(IllegalArgumentException.class,
                    () -> RelatoriosAgenda.icsOcupacao(List.of(r), UUID.randomUUID()));
        }
        assertTrue(RelatoriosAgenda.ics(List.of(ativa), "Teste").contains("DTSTART:20261109T090000"));
    }

    @Test void exportacaoRecusaTextoUtf16IncompletoSemModificarReservas() {
        var ruim = reserva("1", "ana", "Nome " + (char) 0xD800, 9, 100,
                AgendaProfissionais.Estado.CONFIRMADA);
        assertThrows(IllegalArgumentException.class, () -> RelatoriosAgenda.csv(List.of(ruim)));
        assertThrows(IllegalArgumentException.class, () -> RelatoriosAgenda.ics(List.of(ruim), "Teste"));
        assertThrows(IllegalArgumentException.class, () -> RelatoriosAgenda.ics(List.of(), "Agenda " + (char) 0xDFFF));
        // The private projection does not encode the excluded customer name.
        assertTrue(RelatoriosAgenda.icsOcupacao(List.of(ruim), UUID.randomUUID()).contains("SUMMARY:Ocupado"));
        var id = reserva("ID" + (char) 0xD800, "ana", "Cliente", 9, 100,
                AgendaProfissionais.Estado.CONFIRMADA);
        assertThrows(IllegalArgumentException.class, () -> RelatoriosAgenda.icsOcupacao(List.of(id), UUID.randomUUID()));
        assertTrue(ruim.cliente().endsWith(String.valueOf((char) 0xD800)));
        var boa = reserva("2", "ana", "Café 🌻", 9, 100, AgendaProfissionais.Estado.CONFIRMADA);
        assertTrue(RelatoriosAgenda.csv(List.of(boa)).contains("Café 🌻"));
        assertTrue(RelatoriosAgenda.ics(List.of(boa), "Teste").contains("Café 🌻"));
    }

    @Test void icsRecusaControlesProibidosSemExporDados() {
        for (char controle : new char[]{0, 8, 11, 12, 27, 31, 127}) {
            var ruim = reserva("1", "ana", "Cliente " + controle + " privado", 9, 100,
                    AgendaProfissionais.Estado.CONFIRMADA);
            var erro = assertThrows(IllegalArgumentException.class,
                    () -> RelatoriosAgenda.ics(List.of(ruim), "Teste"));
            assertFalse(erro.getMessage().contains("privado"));
            assertThrows(IllegalArgumentException.class,
                    () -> RelatoriosAgenda.ics(List.of(), "Agenda " + controle + " privada"));
            assertTrue(RelatoriosAgenda.icsOcupacao(List.of(ruim), UUID.randomUUID()).contains("SUMMARY:Ocupado"));
            assertTrue(ruim.cliente().contains(String.valueOf(controle)));
        }
        var boa = reserva("2", "ana", "Café\tLinha\r\nNova", 9, 100,
                AgendaProfissionais.Estado.CONFIRMADA);
        assertTrue(RelatoriosAgenda.ics(List.of(boa), "Teste").contains("Café\tLinha\\nNova"));
    }

    private static String uid(String ics) {
        return ics.lines().filter(linha -> linha.startsWith("UID:")).findFirst().orElseThrow();
    }

    @Test void calendarioMantemLinhaDeExatos75BytesSemDobra() {
        var nome = "a".repeat(62);
        String ics = RelatoriosAgenda.ics(List.of(), nome, Instant.EPOCH);
        assertTrue(ics.contains("X-WR-CALNAME:" + nome + "\r\n"));
        assertFalse(ics.contains("\r\n "));
    }

    @Test void proximasOrdenaLimitaEIgnoraCanceladas() {
        var onze = reserva("3", "ana", "Maria", 11,
                2500, AgendaProfissionais.Estado.CONFIRMADA);
        var nove = reserva("1", "ana", "Pedro", 9,
                2500, AgendaProfissionais.Estado.CONFIRMADA);
        var dezCancelada = reserva("2", "ana", "Carlos", 10,
                2500, AgendaProfissionais.Estado.CANCELADA);
        var lista = List.of(onze, dezCancelada, nove);
        assertEquals(List.of("1", "3"), RelatoriosAgenda.proximas(
                lista, segunda.atTime(8, 0), 10).stream().map(r -> r.id()).toList());
        assertEquals(List.of("3"), RelatoriosAgenda.proximas(
                lista, segunda.atTime(10, 0), 1).stream().map(r -> r.id()).toList());
        assertTrue(RelatoriosAgenda.proximas(lista, segunda.atTime(8, 0), 0).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> RelatoriosAgenda.proximas(
                lista, segunda.atTime(8, 0), -1));
        assertThrows(IllegalArgumentException.class, () -> RelatoriosAgenda.proximas(
                lista, segunda.atTime(8, 0), 10001));
    }

    @Test void proximasPorProfissionalFiltraAntesDoLimiteSemAlterarConsultaGeral() {
        var confirmada = AgendaProfissionais.Estado.CONFIRMADA;
        var lista = List.of(
                reserva("z", "ana", "Cliente teste", 10, 100, confirmada),
                reserva("passada", "ana", "Cliente teste", 8, 100, confirmada),
                reserva("bia", "bia", "Cliente teste", 9, 100, confirmada),
                reserva("cancelada", "ana", "Cliente teste", 9, 100, AgendaProfissionais.Estado.CANCELADA),
                reserva("a", "ana", "Cliente teste", 10, 100, confirmada));
        var referencia = segunda.atTime(9, 0);
        var filtradas = RelatoriosAgenda.proximas(lista, referencia, 1, "ana");
        assertEquals(List.of("a"), filtradas.stream().map(r -> r.id()).toList());
        assertEquals(List.of("bia"), RelatoriosAgenda.proximas(lista, referencia, 1)
                .stream().map(r -> r.id()).toList());
        assertTrue(RelatoriosAgenda.proximas(lista, referencia, 2, "carla").isEmpty());
        assertTrue(RelatoriosAgenda.proximas(lista, referencia, 0, "ana").isEmpty());
        assertThrows(UnsupportedOperationException.class, filtradas::clear);
        assertThrows(IllegalArgumentException.class,
                () -> RelatoriosAgenda.proximas(lista, referencia, 1, " "));
        assertThrows(NullPointerException.class,
                () -> RelatoriosAgenda.proximas(lista, referencia, 1, null));
        assertEquals(5, lista.size());
    }

    @Test void entradasNulasSaoRejeitadas() {
        assertThrows(NullPointerException.class, () -> RelatoriosAgenda.csv(null));
        assertThrows(NullPointerException.class, () -> RelatoriosAgenda.ics(null, "agenda"));
        assertThrows(NullPointerException.class, () -> RelatoriosAgenda.ics(List.of(), null));
        assertThrows(NullPointerException.class, () -> RelatoriosAgenda.demandaDiaria(null));
        assertThrows(NullPointerException.class, () -> RelatoriosAgenda.porProfissional(null));
    }
    @Test
    void icsAceitaApenasAnosComQuatroDigitos() {
        var ativa = reserva("1", "ana", "Cliente de teste", 9, 2500, AgendaProfissionais.Estado.CONFIRMADA);
        var origem = new UUID(0, 1);

        for (int ano : new int[]{0, 10_000}) {
            var inicio = LocalDateTime.of(ano, 1, 1, 9, 0);
            var fora = ativa.comHorario(new Intervalo(inicio, inicio.plusMinutes(30)));
            assertThrows(IllegalArgumentException.class, () -> RelatoriosAgenda.ics(List.of(fora), "Teste"));
            assertThrows(IllegalArgumentException.class, () -> RelatoriosAgenda.icsOcupacao(List.of(fora), origem));
        }
        for (int ano : new int[]{1, 9999}) {
            var inicio = LocalDateTime.of(ano, 1, 1, 9, 0);
            var valida = ativa.comHorario(new Intervalo(inicio, inicio.plusMinutes(30)));
            var esperado = String.format(java.util.Locale.ROOT, "DTSTART:%04d0101T090000", ano);
            assertTrue(RelatoriosAgenda.ics(List.of(valida), "Teste").contains(esperado));
            assertTrue(RelatoriosAgenda.icsOcupacao(List.of(valida), origem).contains(esperado));
        }
    }
}
