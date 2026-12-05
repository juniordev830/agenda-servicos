package br.junior.agendamentos;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/** Emissor optativo, exclusivo para demonstração em loopback. */
public final class WebhookAgendaLocal {
    private static final Duration LIMITE = Duration.ofSeconds(3);
    private static final Pattern IDENTIFICADOR = Pattern.compile("RES-[1-9][0-9]{0,18}");
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{32,128}");
    private final HttpClient http;
    private final URI destino;
    private final String autorizacao;

    public WebhookAgendaLocal(int porta, String token) {
        if (porta < 1 || porta > 65535) {
            throw new IllegalArgumentException("informe uma porta TCP válida");
        }
        if (token == null || !TOKEN.matcher(token).matches()) {
            throw new IllegalArgumentException("informe um token local em base64url sem padding");
        }
        destino = URI.create("http://127.0.0.1:" + porta + "/webhooks/agenda");
        autorizacao = "Bearer " + token;
        http = HttpClient.newBuilder()
                .connectTimeout(LIMITE)
                .followRedirects(HttpClient.Redirect.NEVER)
                .proxy(HttpClient.Builder.NO_PROXY)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    /**
     * Faz um envio explícito, sem alterar a reserva. Guarde o UUID do evento e
     * reutilize-o se decidir reenviar a mesma confirmação.
     *
     * @return código HTTP, inclusive para respostas de erro e redirecionamento
     */
    public int enviarConfirmacao(AgendaProfissionais.Reserva reserva, UUID eventoId)
            throws IOException, InterruptedException {
        Objects.requireNonNull(reserva, "reserva");
        Objects.requireNonNull(eventoId, "eventoId");
        if (!reserva.ativa() || !IDENTIFICADOR.matcher(reserva.id()).matches()) {
            throw new IllegalArgumentException("use uma reserva confirmada gerada pela agenda");
        }
        // Os únicos valores variáveis são um UUID e um ID restrito a RES- e dígitos.
        String json = """
                {"versao":1,"tipo":"agenda.reserva.confirmada","eventoId":"%s","reservaId":"%s"}
                """.formatted(eventoId, reserva.id()).strip();
        var pedido = HttpRequest.newBuilder(destino)
                .timeout(LIMITE)
                .header("Authorization", autorizacao)
                .header("Idempotency-Key", eventoId.toString())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        var resposta = http.send(pedido, BodyHandlers.ofInputStream());
        // Não leia nem armazene o corpo: o contrato só precisa do status.
        resposta.body().close();
        return resposta.statusCode();
    }
}
