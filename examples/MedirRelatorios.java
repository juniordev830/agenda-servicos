import br.junior.agendamentos.*;
import java.time.*;
import java.util.*;

/** Measures report generation, not reservation insertion or production throughput. */
public class MedirRelatorios {
    public static void main(String[] args) {
        var origem = UUID.fromString("545f9bd3-6ad3-4fb9-85bd-da19eeec0719");
        for (int tamanho : new int[]{100, 1000, 10000}) {
            var dados = new ArrayList<AgendaProfissionais.Reserva>();
            var inicio = LocalDateTime.of(2026, 11, 9, 9, 0);
            for (int i = 0; i < tamanho; i++) {
                var data = inicio.plusMinutes(i * 30L);
                dados.add(new AgendaProfissionais.Reserva("RES-" + (i + 1), "profissional", "consulta",
                        "Cliente fictício", new Intervalo(data, data.plusMinutes(30)), 5000,
                        AgendaProfissionais.Estado.CONFIRMADA));
            }
            double[] tempos = new double[5];
            for (int repeticao = -2; repeticao < tempos.length; repeticao++) {
                long t = System.nanoTime();
                var csv = RelatoriosAgenda.csv(dados);
                var ics = RelatoriosAgenda.icsOcupacao(dados, origem);
                var resumo = RelatoriosAgenda.demandaPorServico(dados);
                if (resumo.get("consulta") != tamanho || csv.lines().count() != tamanho + 1L ||
                        ics.lines().filter("BEGIN:VEVENT"::equals).count() != tamanho)
                    throw new AssertionError("relatório incompleto");
                if (repeticao >= 0) tempos[repeticao] = (System.nanoTime() - t) / 1e6;
            }
            Arrays.sort(tempos);
            System.out.printf(Locale.ROOT, "%d reservas: mediana %.2f ms (CSV + ICS + contagem/checagens)%n",
                    tamanho, tempos[2]);
        }
    }
}
