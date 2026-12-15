import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class LogisticsSnapshotService {
    public record ShipmentEvent(String shipmentId, String status) {}
    public record ProofOfDelivery(String shipmentId, String objectKey) {}
    public record ExceptionCase(String shipmentId, String reason) {}
    public record NightlyManifest(List<ShipmentEvent> events, List<ProofOfDelivery> proofs,
                                  List<ExceptionCase> exceptions) {}

    public record SnapshotDecision(boolean publish, String key, String payload) {}

    public static SnapshotDecision decide(NightlyManifest manifest, LocalDate date) {
        if (manifest.events().isEmpty()) {
            return new SnapshotDecision(false, "", "");
        }
        StringBuilder json = new StringBuilder("{\"date\":\"").append(date)
                .append("\",\"events\":[");
        for (int i = 0; i < manifest.events().size(); i++) {
            if (i > 0) json.append(',');
            ShipmentEvent e = manifest.events().get(i);
            json.append("{\"shipment_id\":\"").append(escape(e.shipmentId()))
                    .append("\",\"status\":\"").append(escape(e.status())).append("\"}");
        }
        json.append("],\"proofs\":[");
        for (int i = 0; i < manifest.proofs().size(); i++) {
            if (i > 0) json.append(',');
            ProofOfDelivery p = manifest.proofs().get(i);
            json.append("{\"shipment_id\":\"").append(escape(p.shipmentId()))
                    .append("\",\"object_key\":\"").append(escape(p.objectKey())).append("\"}");
        }
        json.append("],\"exceptions\":[");
        for (int i = 0; i < manifest.exceptions().size(); i++) {
            if (i > 0) json.append(',');
            ExceptionCase x = manifest.exceptions().get(i);
            json.append("{\"shipment_id\":\"").append(escape(x.shipmentId()))
                    .append("\",\"reason\":\"").append(escape(x.reason())).append("\"}");
        }
        json.append("]}");
        return new SnapshotDecision(true, "snapshots/" + date + ".json", json.toString());
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    static final class InfraiClient {
        private static final String BASE = "https://api.infrai.cc";
        private final HttpClient http = HttpClient.newHttpClient();
        private final String key;

        InfraiClient(String key) { this.key = key; }

        void createBucket(String bucket) throws Exception {
            call("POST", "/v1/storage/bucket/create", "{\"name\":\"" + escape(bucket) + "\"}");
        }

        void putObject(String bucket, String objectKey, String payload, String idempotencyKey) throws Exception {
            // The business call represented here is storage.object.put.
            String data = Base64.getEncoder().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
            String body = "{\"data_base64\":\"" + data + "\",\"content_type\":\"application/json\",\"idempotency_key\":\""
                    + escape(idempotencyKey) + "\"}";
            call("PUT", "/v1/storage/object/put/" + bucket + "/" + objectKey, body);
        }

        private String call(String method, String path, String body) throws Exception {
            for (int attempt = 0; attempt < 3; attempt++) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(BASE + path))
                        .timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer " + key)
                        .header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body)).build();
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                String envelope = response.body();
                if (response.statusCode() != 429) {
                    if (!isOk(envelope)) throw new IllegalStateException(errorMessage(envelope));
                    return envelope;
                }
                long retryAfter = retryAfter(response);
                Thread.sleep(retryAfter > 0 ? retryAfter * 1000 : (1L << attempt) * 250);
            }
            throw new IllegalStateException("request did not complete");
        }

        private static boolean isOk(String json) {
            Matcher m = Pattern.compile("\\\"ok\\\"\\s*:\\s*(true|false)").matcher(json);
            return m.find() && Boolean.parseBoolean(m.group(1));
        }

        private static String errorMessage(String json) {
            Matcher m = Pattern.compile("\\\"message\\\"\\s*:\\s*\\\"([^\\\"]*)").matcher(json);
            return m.find() ? m.group(1) : "storage request rejected";
        }

        private static long retryAfter(HttpResponse<String> response) {
            return response.headers().firstValue("Retry-After").map(Long::parseLong).orElse(0L);
        }
    }

    public static void main(String[] args) throws Exception {
        String apiKey = System.getenv("INFRAI_API_KEY");
        if (apiKey == null || apiKey.isBlank()) throw new IllegalStateException("INFRAI_API_KEY is required");
        String bucket = System.getenv().getOrDefault("INFRAI_BUCKET", "nightly-logistics");
        LocalDate date = LocalDate.now();
        NightlyManifest manifest = new NightlyManifest(
                List.of(new ShipmentEvent("S-100", "delivered")),
                List.of(new ProofOfDelivery("S-100", "proof/S-100.pdf")),
                List.of(new ExceptionCase("S-101", "address review")));
        SnapshotDecision decision = decide(manifest, date);
        if (!decision.publish()) return;
        InfraiClient client = new InfraiClient(apiKey);
        client.createBucket(bucket);
        client.putObject(bucket, decision.key(), decision.payload(), "nightly-snapshot-" + date);
        System.out.println("published " + decision.key());
    }
}
