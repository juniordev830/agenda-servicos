package br.junior.agendamentos;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.Duration;
import java.time.YearMonth;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;

/** Relatórios imutáveis e exportação de agenda para planilhas e calendários. */
public final class RelatoriosAgenda {
    private static final DateTimeFormatter ICS = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
    private static final DateTimeFormatter ICS_UTC =
            DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final int MAX_ICS_BYTES_POR_LINHA = 75;
    private static final String CSV_HEADER =
            "id,profissional,servico,cliente,inicio,fim,preco_centavos,estado";

    private RelatoriosAgenda() {}

    public record Indicadores(String profissional, long confirmadas, long canceladas,
                              long minutosReservados, long receitaPrevistaCentavos) {}

    public static Map<String, Indicadores> porProfissional(List<AgendaProfissionais.Reserva> reservas) {
        Objects.requireNonNull(reservas, "reservas");
        Map<String, List<AgendaProfissionais.Reserva>> grupos = new LinkedHashMap<>();
        for (AgendaProfissionais.Reserva reserva : reservas) {
            Objects.requireNonNull(reserva, "reserva");
            grupos.computeIfAbsent(reserva.profissional(), ignorado -> new ArrayList<>()).add(reserva);
        }
        Map<String, Indicadores> resultado = new LinkedHashMap<>();
        for (Map.Entry<String, List<AgendaProfissionais.Reserva>> entrada : grupos.entrySet()) {
            long confirmadas = 0;
            long canceladas = 0;
            long minutos = 0;
            long receita = 0;
            for (AgendaProfissionais.Reserva reserva : entrada.getValue()) {
                if (reserva.ativa()) {
                    confirmadas++;
                    minutos = Math.addExact(minutos, reserva.horario().duracao().toMinutes());
                    receita = Math.addExact(receita, reserva.precoCentavos());
                } else {
                    canceladas++;
                }
            }
            resultado.put(entrada.getKey(), new Indicadores(entrada.getKey(),
                    confirmadas, canceladas, minutos, receita));
        }
        return Map.copyOf(resultado);
    }

    /** Conta reservas ativas pela data de início, com iteração cronológica. */
    public static Map<LocalDate, Long> demandaDiaria(List<AgendaProfissionais.Reserva> reservas) {
        Objects.requireNonNull(reservas, "reservas");
        Map<LocalDate, Long> contagens = new TreeMap<>();
        for (AgendaProfissionais.Reserva reserva : reservas) {
            if (reserva.ativa()) {
                contagens.merge(reserva.horario().inicio().toLocalDate(), 1L, Long::sum);
            }
        }
        return Collections.unmodifiableMap(contagens);
    }

    /** Conta reservas ativas pelo dia da semana do início (não por horas ocupadas). */
    public static Map<DayOfWeek, Long> demandaPorDiaDaSemana(List<AgendaProfissionais.Reserva> reservas) {
        Objects.requireNonNull(reservas, "reservas");
        Map<DayOfWeek, Long> contagens = new TreeMap<>();
        for (AgendaProfissionais.Reserva reserva : reservas) {
            if (reserva.ativa()) {
                contagens.merge(reserva.horario().inicio().getDayOfWeek(), 1L, Long::sum);
            }
        }
        return Collections.unmodifiableMap(contagens);
    }

    /** Conta reservas ativas por código de serviço, sem detalhes das reservas. */
    public static Map<String, Long> demandaPorServico(List<AgendaProfissionais.Reserva> reservas) {
        Objects.requireNonNull(reservas, "reservas");
        Map<String, Long> contagens = new TreeMap<>();
        for (AgendaProfissionais.Reserva reserva : reservas) {
            if (reserva.ativa()) {
                contagens.merge(reserva.codigoServico(), 1L, Long::sum);
            }
        }
        return Collections.unmodifiableMap(contagens);
    }

    /** Agregado sem identificadores, por mês do início da reserva. */
    public record ResumoMensal(long confirmadas, long canceladas, Duration duracaoConfirmada) {}

    /**
     * Conta os estados atuais e soma a duração exata das reservas ativas cujo
     * início está no período inclusivo. Uma reserva que atravessa meses pertence
     * inteiramente ao mês de início. Não mede ocupação efetiva nem histórico de
     * cancelamentos; meses sem registros são omitidos.
     */
    public static Map<YearMonth, ResumoMensal> resumoMensal(
            List<AgendaProfissionais.Reserva> reservas, LocalDate inicio, LocalDate fim) {
        Objects.requireNonNull(reservas, "reservas");
        Objects.requireNonNull(inicio, "inicio");
        Objects.requireNonNull(fim, "fim");
        if (fim.isBefore(inicio)) {
            throw new IllegalArgumentException("periodo invertido");
        }
        Map<YearMonth, ResumoMensal> resultado = new TreeMap<>();
        for (AgendaProfissionais.Reserva reserva : reservas) {
            Objects.requireNonNull(reserva, "reserva");
            LocalDate data = reserva.horario().inicio().toLocalDate();
            if (data.isBefore(inicio) || data.isAfter(fim)) {
                continue;
            }
            var parcial = reserva.ativa()
                    ? new ResumoMensal(1, 0, reserva.horario().duracao())
                    : new ResumoMensal(0, 1, Duration.ZERO);
            resultado.merge(YearMonth.from(data), parcial, (a, b) -> new ResumoMensal(
                    Math.addExact(a.confirmadas(), b.confirmadas()),
                    Math.addExact(a.canceladas(), b.canceladas()),
                    a.duracaoConfirmada().plus(b.duracaoConfirmada())));
        }
        return Collections.unmodifiableMap(resultado);
    }

    /** Carga agregada, sem profissionais, clientes ou horários individuais. */
    public record CargaPeriodo(long reservas, Duration duracaoSomada,
                               Duration tempoComReserva, Duration tempoSemReserva) {}

    /**
     * Recorta reservas ativas à janela semiaberta. A duração somada conta
     * sobreposições de profissionais; a união conta cada instante apenas uma vez.
     * O complemento representa ausência de reservas, não disponibilidade comercial:
     * não consulta calendários de trabalho, folgas ou capacidade.
     */
    public static CargaPeriodo cargaNoPeriodo(List<AgendaProfissionais.Reserva> reservas,
                                               Intervalo janela) {
        Objects.requireNonNull(reservas, "reservas");
        Objects.requireNonNull(janela, "janela");
        List<Intervalo> recortes = new ArrayList<>();
        Duration somada = Duration.ZERO;
        for (var reserva : reservas) {
            Objects.requireNonNull(reserva, "reserva");
            if (!reserva.ativa()) continue;
            var intersecao = reserva.horario().intersecao(janela);
            if (intersecao.isPresent()) {
                var recorte = intersecao.get();
                recortes.add(recorte);
                somada = somada.plus(recorte.duracao());
            }
        }
        recortes.sort(Comparator.naturalOrder());
        Duration uniao = Duration.ZERO;
        LocalDateTime inicioBloco = null;
        LocalDateTime fimBloco = null;
        for (var recorte : recortes) {
            if (inicioBloco == null || recorte.inicio().isAfter(fimBloco)) {
                if (inicioBloco != null) uniao = uniao.plus(Duration.between(inicioBloco, fimBloco));
                inicioBloco = recorte.inicio();
                fimBloco = recorte.fim();
            } else if (recorte.fim().isAfter(fimBloco)) {
                fimBloco = recorte.fim();
            }
        }
        if (inicioBloco != null) uniao = uniao.plus(Duration.between(inicioBloco, fimBloco));
        return new CargaPeriodo(recortes.size(), somada, uniao, janela.duracao().minus(uniao));
    }

    public static String csv(List<AgendaProfissionais.Reserva> reservas) {
        Objects.requireNonNull(reservas, "reservas");
        StringBuilder saida = new StringBuilder(CSV_HEADER).append("\r\n");
        for (AgendaProfissionais.Reserva reserva : reservas) {
            Objects.requireNonNull(reserva, "reserva");
            saida.append(csvCampo(reserva.id())).append(',')
                    .append(csvCampo(reserva.profissional())).append(',')
                    .append(csvCampo(reserva.codigoServico())).append(',')
                    .append(csvCampo(reserva.cliente())).append(',')
                    .append(csvCampo(reserva.horario().inicio().toString())).append(',')
                    .append(csvCampo(reserva.horario().fim().toString())).append(',')
                    .append(reserva.precoCentavos()).append(',')
                    .append(reserva.estado()).append("\r\n");
        }
        return saida.toString();
    }

    /**
     * Protege a abertura em planilhas contra fórmulas, sem alterar o objeto original.
     * Aspas, quebras de linha e vírgulas seguem a codificação CSV RFC 4180.
     */
    private static String csvCampo(String valor) {
        validarUnicode(valor);
        for (int i = 0; i < valor.length(); i++) {
            char c = valor.charAt(i);
            if (Character.isISOControl(c) && c != '\t' && c != '\r' && c != '\n') {
                throw new IllegalArgumentException("Caractere de controle não permitido em CSV");
            }
        }
        String seguro = protegerFormulaCsv(valor) ? "'" + valor : valor;
        return "\"" + seguro.replace("\"", "\"\"") + "\"";
    }


    // Spreadsheet importers may ignore whitespace or a leading byte-order mark.
    private static boolean protegerFormulaCsv(String valor) {
        for (int i = 0; i < valor.length();) {
            int c = valor.codePointAt(i);
            if ("=+-@\t\r\n".indexOf(c) >= 0) return true;
            if (!Character.isWhitespace(c) && !Character.isSpaceChar(c) && c != 0xfeff) {
                return false;
            }
            i += Character.charCount(c);
        }
        return false;
    }

    /**
     * Gera um calendário iCalendar local (sem TZID). O consumidor deve interpretar
     * os horários no fuso configurado externamente; não inventamos deslocamento UTC.
     */
    public static String ics(List<AgendaProfissionais.Reserva> reservas, String nomeCalendario) {
        return ics(reservas, nomeCalendario, Instant.now());
    }

    /**
     * Exporta somente os intervalos das reservas ativas, com título genérico.
     * Use um UUID de origem distinto para cada agenda e mantenha-o nas reexportações.
     * Os horários continuam visíveis; a exportação não anonimiza a agenda.
     */
    public static String icsOcupacao(List<AgendaProfissionais.Reserva> reservas, UUID origem) {
        return gerarIcs(reservas, "Ocupação", Instant.now(), Objects.requireNonNull(origem, "origem"));
    }

    static String ics(List<AgendaProfissionais.Reserva> reservas, String nomeCalendario, Instant emitidoEm) {
        return gerarIcs(reservas, nomeCalendario, emitidoEm, null);
    }

    private static String gerarIcs(List<AgendaProfissionais.Reserva> reservas, String nomeCalendario,
                                   Instant emitidoEm, UUID origemOcupacao) {
        Objects.requireNonNull(reservas, "reservas");
        Objects.requireNonNull(nomeCalendario, "nomeCalendario");
        String carimboEmissao = ICS_UTC.format(Objects.requireNonNull(emitidoEm, "emitidoEm"));
        StringBuilder saida = new StringBuilder();
        saida.append("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Agenda Servicos//PT-BR\r\n");
        saida.append("CALSCALE:GREGORIAN\r\n");
        linhaIcs(saida, "X-WR-CALNAME:" + escaparIcs(nomeCalendario));
        Set<String> uids = new HashSet<>();
        for (AgendaProfissionais.Reserva reserva : reservas) {
            if (!reserva.ativa()) {
                continue;
            }
            saida.append("BEGIN:VEVENT\r\n");
            String uid = origemOcupacao == null ? escaparIcs(reserva.id()) + "@agenda-servicos"
                    : uuidOcupacao(origemOcupacao, reserva.id()) + "@ocupacao.agenda-servicos";
            if (!uids.add(uid)) {
                throw new IllegalArgumentException("Calendário contém identificadores de eventos duplicados");
            }
            linhaIcs(saida, "UID:" + uid);
            linhaIcs(saida, "DTSTAMP:" + carimboEmissao);
            linhaIcs(saida, "DTSTART:" + formatar(reserva.horario().inicio()));
            linhaIcs(saida, "DTEND:" + formatar(reserva.horario().fim()));
            if (origemOcupacao == null) {
                linhaIcs(saida, "SUMMARY:" + escaparIcs(reserva.codigoServico()));
                linhaIcs(saida, "DESCRIPTION:" + escaparIcs("Cliente: " + reserva.cliente()
                        + " | Profissional: " + reserva.profissional()));
            } else {
                linhaIcs(saida, "SUMMARY:Ocupado");
                linhaIcs(saida, "TRANSP:OPAQUE");
            }
            saida.append("END:VEVENT\r\n");
        }
        return saida.append("END:VCALENDAR\r\n").toString();
    }

    private static UUID uuidOcupacao(UUID origem, String reservaId) {
        validarUnicode(reservaId);
        return UUID.nameUUIDFromBytes((origem.toString() + ":" + reservaId).getBytes(StandardCharsets.UTF_8));
    }

    /** RFC 5545, seção 3.1: dobra entre caracteres, contando bytes UTF-8. */
    private static void linhaIcs(StringBuilder saida, String linha) {
        int bytes = 0;
        for (int i = 0; i < linha.length();) {
            int ponto = linha.codePointAt(i);
            int tamanho = ponto <= 0x7f ? 1 : ponto <= 0x7ff ? 2 : ponto <= 0xffff ? 3 : 4;
            if (bytes + tamanho > MAX_ICS_BYTES_POR_LINHA) {
                saida.append("\r\n ");
                bytes = 1; // O espaço da continuação também ocupa um byte.
            }
            saida.appendCodePoint(ponto);
            bytes += tamanho;
            i += Character.charCount(ponto);
        }
        saida.append("\r\n");
    }

    private static String formatar(LocalDateTime data) {
        if (data.getYear() < 1 || data.getYear() > 9999) {
            throw new IllegalArgumentException("Ano fora do intervalo exportável em iCalendar (0001 a 9999)");
        }
        if (data.getNano() != 0) {
            throw new IllegalArgumentException("iCalendar requer horários com precisão de segundos inteiros");
        }
        return ICS.format(data);
    }

    // Do not replace unpaired UTF-16 surrogates silently when encoding UTF-8.
    private static void validarUnicode(String valor) {
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(valor)) {
            throw new IllegalArgumentException("Texto com caractere Unicode incompleto na exportação");
        }
    }

    private static String escaparIcs(String valor) {
        validarUnicode(valor);
        // RFC 5545, sections 3.1 and 3.3.11: HTAB is permitted; CR/LF
        // are handled by the existing newline escape. Reject other ASCII controls.
        for (int i = 0; i < valor.length(); i++) {
            char c = valor.charAt(i);
            if ((c < 32 && c != '\t' && c != '\r' && c != '\n') || c == 127) {
                throw new IllegalArgumentException("Caractere de controle não permitido em iCalendar");
            }
        }
        return valor.replace("\\", "\\\\").replace("\r\n", "\n").replace("\r", "\n")
                .replace("\n", "\\n").replace(",", "\\,").replace(";", "\\;");
    }

    public static List<AgendaProfissionais.Reserva> proximas(
            List<AgendaProfissionais.Reserva> reservas, LocalDateTime referencia, int limite) {
        return proximasFiltradas(reservas, referencia, limite, r -> true);
    }

    /** Retorna as próximas reservas ativas do profissional, a partir da referência inclusive. */
    public static List<AgendaProfissionais.Reserva> proximas(
            List<AgendaProfissionais.Reserva> reservas, LocalDateTime referencia, int limite,
            String profissional) {
        Objects.requireNonNull(profissional, "profissional");
        if (profissional.isBlank()) {
            throw new IllegalArgumentException("profissional vazio");
        }
        return proximasFiltradas(reservas, referencia, limite, r -> profissional.equals(r.profissional()));
    }

    private static List<AgendaProfissionais.Reserva> proximasFiltradas(
            List<AgendaProfissionais.Reserva> reservas, LocalDateTime referencia, int limite,
            Predicate<AgendaProfissionais.Reserva> filtro) {
        Objects.requireNonNull(reservas, "reservas");
        Objects.requireNonNull(referencia, "referencia");
        if (limite < 0 || limite > 10_000) {
            throw new IllegalArgumentException("limite invalido");
        }
        return reservas.stream().filter(AgendaProfissionais.Reserva::ativa)
                .filter(r -> !r.horario().inicio().isBefore(referencia))
                .filter(filtro)
                .sorted(Comparator.comparing((AgendaProfissionais.Reserva r) -> r.horario().inicio())
                        .thenComparing(AgendaProfissionais.Reserva::id))
                .limit(limite).toList();
    }
}
