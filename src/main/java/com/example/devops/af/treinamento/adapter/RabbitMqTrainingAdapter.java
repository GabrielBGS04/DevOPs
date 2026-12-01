package com.example.devops.af.treinamento.adapter;

import com.example.devops.af.treinamento.application.TrainingBrokerPort;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.GetResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;

@Component
public class RabbitMqTrainingAdapter implements TrainingBrokerPort {

    public static final String EXCHANGE = "skillpath.af.training.v1";
    public static final String DLX = "skillpath.af.training.dlx.v1";
    public static final String REQUESTS_QUEUE = "skillpath.af.training.requests.v1";
    public static final String REQUESTS_DLQ = "skillpath.af.training.requests.dlq.v1";
    public static final String STATUS_QUEUE = "skillpath.af.training.status.v1";
    public static final String STATUS_DLQ = "skillpath.af.training.status.dlq.v1";
    public static final String ROUTING_REQUESTED = "training.requested";
    public static final String ROUTING_STATUS_UPDATED = "training.status.updated";

    private final ConnectionFactory connectionFactory;

    @Autowired
    public RabbitMqTrainingAdapter(@Value("${af.rabbitmq.url:amqp://guest:guest@localhost:5672/}") String amqpUrl) {
        this(criarConnectionFactory(amqpUrl));
    }

    public RabbitMqTrainingAdapter(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    static ConnectionFactory criarConnectionFactory(String amqpUrl) {
        try {
            ConnectionFactory factory = new ConnectionFactory();
            factory.setUri(amqpUrl);
            if (factory.getVirtualHost().isEmpty()) {
                factory.setVirtualHost("/");
            }
            factory.setConnectionTimeout(2000);
            return factory;
        } catch (URISyntaxException | NoSuchAlgorithmException | KeyManagementException e) {
            throw new IllegalArgumentException("URL AMQP inválida: " + amqpUrl, e);
        }
    }

    @Override
    public void publicarSolicitacao(String routingKey, String eventId, String correlationId, String payloadJson) throws IOException {
        try (Connection conn = connectionFactory.newConnection();
             Channel channel = conn.createChannel()) {
            declararTopologia(channel);
            channel.confirmSelect();
            AMQP.BasicProperties props = new AMQP.BasicProperties.Builder()
                    .contentType("application/json")
                    .deliveryMode(2)
                    .messageId(eventId)
                    .correlationId(correlationId)
                    .build();
            channel.basicPublish(EXCHANGE, routingKey, true, props, payloadJson.getBytes(StandardCharsets.UTF_8));
            channel.waitForConfirmsOrDie(3000);
        } catch (TimeoutException | InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Falha ao confirmar publicação no RabbitMQ", e);
        }
    }

    @Override
    public List<String> consumirStatusDisponiveis(int maxMensagens, Predicate<String> handler) throws IOException {
        List<String> processadas = new ArrayList<>();
        try (Connection conn = connectionFactory.newConnection();
             Channel channel = conn.createChannel()) {
            declararTopologia(channel);
            for (int i = 0; i < maxMensagens; i++) {
                GetResponse response = channel.basicGet(STATUS_QUEUE, false);
                if (response == null) {
                    break;
                }
                String body = new String(response.getBody(), StandardCharsets.UTF_8);
                long tag = response.getEnvelope().getDeliveryTag();
                if (handler.test(body)) {
                    channel.basicAck(tag, false);
                    processadas.add(body);
                } else {
                    channel.basicNack(tag, false, false);
                }
            }
            return processadas;
        } catch (TimeoutException e) {
            throw new IOException("Timeout ao consumir fila de status no RabbitMQ", e);
        }
    }

    private void declararTopologia(Channel channel) throws IOException {
        channel.exchangeDeclare(EXCHANGE, "topic", true);
        channel.exchangeDeclare(DLX, "direct", true);

        channel.queueDeclare(REQUESTS_DLQ, true, false, false, null);
        channel.queueBind(REQUESTS_DLQ, DLX, REQUESTS_QUEUE);

        channel.queueDeclare(STATUS_DLQ, true, false, false, null);
        channel.queueBind(STATUS_DLQ, DLX, STATUS_QUEUE);

        channel.queueDeclare(REQUESTS_QUEUE, true, false, false,
                Map.of("x-dead-letter-exchange", DLX, "x-dead-letter-routing-key", REQUESTS_QUEUE));
        channel.queueBind(REQUESTS_QUEUE, EXCHANGE, ROUTING_REQUESTED);

        channel.queueDeclare(STATUS_QUEUE, true, false, false,
                Map.of("x-dead-letter-exchange", DLX, "x-dead-letter-routing-key", STATUS_QUEUE));
        channel.queueBind(STATUS_QUEUE, EXCHANGE, ROUTING_STATUS_UPDATED);
    }
}