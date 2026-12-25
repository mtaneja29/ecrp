package io.github.mtaneja29.ecrp.database;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** Stands in for the Python service: answers every customer with probability 0.9, HIGH, two reasons. */
class FakeMlService implements AutoCloseable {

    private final HttpServer server;

    /** Runs while the scan is waiting for its answer. */
    Runnable duringScan = () -> { };

    /** How many predictions to leave out of the answer. */
    int missing = 0;

    /** The risk band given to every customer, as JSON. */
    String band = "\"HIGH\"";

    /** The reasons given for every customer, as JSON. */
    String reasons = "[\"Month-to-month contract\",\"Paperless billing\"]";

    /** The HTTP status of the answer. */
    int status = 200;

    FakeMlService() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); // 0 = any free port
        server.createContext("/predict-batch", this::answer);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor()); // may answer two scans at once
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void answer(HttpExchange exchange) throws IOException {
        String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        int customers = request.split("\"tenure\"", -1).length - 1;
        duringScan.run();

        byte[] body = Collections.nCopies(customers - missing,
                "{\"churn_probability\":0.9,\"risk_band\":" + band + ",\"reasons\":" + reasons + "}")
                .toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
