package br.junior.agendamentos;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WebhookAgendaLocalTest {
    private final String token = tokenFicticio();
    private final UUID eventoId = UUID.randomUUID();
    private final Set<String> entregas = ConcurrentHashMap.newKeySet();
    private final AtomicInteger recebidas = new AtomicInteger();
    private final AtomicInteger redirecionadas = new AtomicInteger();
    private final AtomicReference<Pedido> ultimo = new AtomicReference<>();
    private final AtomicReference<Integer> forcarStatus = new AtomicReference<>(0);
    private HttpServer servidor;
    private AgendaProfissionais agenda;
    private AgendaProfissionais.Reserva reserva;

    @BeforeEach
    void iniciar() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        servidor.createContext("/webhooks/agenda", this::receber);
        servidor.createContext("/outro", exchange -> {
            try (exchange) {
                redirecionadas.incrementAndGet();
                exchange.sendResponseHeaders(204, -1);
            }
        });
        servidor.start();

        var catalogo = new CatalogoServicos();
        catalogo.cadastrar(new Servico("consulta", "Consulta", Duration.ofMinutes(30), 5000));
        var horario = new CalendarioTrabalho();
        horario.definirDiasUteis(LocalTime.of(9, 0), LocalTime.of(17, 0));
        agenda = new AgendaProfissionais(catalogo);
        agenda.cadastrarProfissional("profissional-1", horario);
        reserva = agenda.agendar("profissional-1", "consulta", "Cliente fictício",
                LocalDateTime.of(2026, 11, 9, 9, 0));
    }

    @AfterEach
    void fechar() {
        if (servidor != null) servidor.stop(0);
    }

    @Test
    void enviaContratoJsonEReenvioContaSomenteUmaVezNoReceptor() throws Exception {
        var emissor = emissor(token);
        var antes = agenda.listar();
        assertEquals(201, emissor.enviarConfirmacao(reserva, eventoId));
        assertEquals(200, emissor.enviarConfirmacao(reserva, eventoId));
        assertEquals(2, recebidas.get());
        assertEquals(Set.of(eventoId.toString()), entregas);
        assertEquals(new Pedido("POST", "/webhooks/agenda", "application/json", eventoId.toString(),
                """
                {"versao":1,"tipo":"agenda.reserva.confirmada","eventoId":"%s","reservaId":"RES-1"}
                """.formatted(eventoId).strip()), ultimo.get());
        assertEquals(antes, agenda.listar());
    }

    @Test
    void informaFalhaDeAutenticacaoSemRepetirAutomaticamente() throws Exception {
        assertEquals(401, emissor(tokenFicticio()).enviarConfirmacao(reserva, eventoId));
        assertEquals(1, recebidas.get());
        assertTrue(entregas.isEmpty());
    }

    @Test
    void naoSegueRedirecionamentoDoReceptor() throws Exception {
        forcarStatus.set(307);
        assertEquals(307, emissor(token).enviarConfirmacao(reserva, eventoId));
        assertEquals(1, recebidas.get());
        assertEquals(0, redirecionadas.get());
        assertTrue(entregas.isEmpty());
    }

    @Test
    void naoEnviaReservaCanceladaEValidaConfiguracao() {
        assertThrows(IllegalArgumentException.class, () -> new WebhookAgendaLocal(0, token));
        assertThrows(IllegalArgumentException.class, () -> new WebhookAgendaLocal(65536, token));
        assertThrows(IllegalArgumentException.class, () -> emissor("curto"));
        assertThrows(IllegalArgumentException.class,
                () -> emissor(token).enviarConfirmacao(reserva.cancelar(), eventoId));
        assertEquals(0, recebidas.get());
    }

    @Test
    void indisponibilidadeDoReceptorNaoDesfazAReserva() {
        var emissor = emissor(token);
        servidor.stop(0);
        servidor = null;
        assertThrows(IOException.class, () -> emissor.enviarConfirmacao(reserva, eventoId));
        assertEquals(1, agenda.listar().size());
    }

    private WebhookAgendaLocal emissor(String credencial) {
        return new WebhookAgendaLocal(servidor.getAddress().getPort(), credencial);
    }

    private void receber(HttpExchange exchange) throws IOException {
        try (exchange) {
            recebidas.incrementAndGet();
            var headers = exchange.getRequestHeaders();
            String auth = headers.getFirst("Authorization");
            if (auth == null || !MessageDigest.isEqual(auth.getBytes(StandardCharsets.UTF_8),
                    ("Bearer " + token).getBytes(StandardCharsets.UTF_8))) {
                exchange.sendResponseHeaders(401, -1);
                return;
            }
            if (forcarStatus.get() == 307) {
                exchange.getResponseHeaders().set("Location", "/outro");
                exchange.sendResponseHeaders(307, -1);
                return;
            }
            String chave = headers.getFirst("Idempotency-Key");
            String json = new String(exchange.getRequestBody().readNBytes(512), StandardCharsets.UTF_8);
            ultimo.set(new Pedido(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                    headers.getFirst("Content-Type"), chave, json));
            exchange.sendResponseHeaders(entregas.add(chave) ? 201 : 200, -1);
        }
    }

    private static String tokenFicticio() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                (UUID.randomUUID().toString() + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8));
    }

    private record Pedido(String metodo, String caminho, String tipo, String chave, String json) {}
}
