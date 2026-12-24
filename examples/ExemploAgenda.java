import br.junior.agendamentos.*;
import java.time.*;
import java.util.*;

/** Consumer smoke test: only uses the public API and entirely synthetic data. */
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
        if (agenda.resumo().faturamentoPrevistoCentavos() != 5000) throw new AssertionError("receita");
        if (!RelatoriosAgenda.csv(agenda.listar()).contains("Cliente fictício")) throw new AssertionError("csv");
        var origem = UUID.fromString("545f9bd3-6ad3-4fb9-85bd-da19eeec0719");
        var ics = RelatoriosAgenda.icsOcupacao(agenda.listar(), origem);
        if (!ics.contains("DTSTART:20261109T090000") || ics.contains("Cliente fictício"))
            throw new AssertionError("ics");
        agenda.cancelar(reserva.id());
        if (agenda.resumo().faturamentoPrevistoCentavos() != 0 ||
                RelatoriosAgenda.icsOcupacao(agenda.listar(), origem).contains("BEGIN:VEVENT"))
            throw new AssertionError("cancelamento");
        System.out.println("Consumidor: reserva, CSV, ICS de ocupação e cancelamento OK");
    }
}
