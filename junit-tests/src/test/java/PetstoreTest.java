import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import static org.junit.jupiter.api.Assertions.*;

public class PetstoreTest {
    static final String URL = "https://petstore.swagger.io/v2";
    static final HttpClient client = HttpClient.newHttpClient();
    static final ObjectMapper json = new ObjectMapper();

    
    public static String[] routes() {
        return new String[] {
        "POST /pet",
        "PUT /pet",
        "GET /pet/findByStatus",
        "GET /pet/{id}",
        "POST /pet/{id}",
        "DELETE /pet/{id}",
        "POST /pet/{id}/uploadImage",
        "GET /store/inventory",
        "POST /store/order",
        "GET /store/order/{id}",
        "DELETE /store/order/{id}",
        "POST /user",
        "POST /user/createWithArray",
        "POST /user/createWithList",
        "GET /user/login",
        "GET /user/logout",
        "GET /user/{name}",
        "PUT /user/{name}",
        "DELETE /user/{name}"
        };
    }

    static HttpResponse<String> send(String route, String body, String type, String accept) throws Exception {
        String[] parts = route.split(" ", 2);
        HttpRequest request = HttpRequest.newBuilder(URI.create(URL + parts[1]))
            .timeout(Duration.ofSeconds(30))
            .header("Accept", accept).header("Content-Type", type)
            .method(parts[0], body.isEmpty() ? HttpRequest.BodyPublishers.noBody()
                                            : HttpRequest.BodyPublishers.ofString(body))
            .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    static JsonNode ok(String route, String body, String type) throws Exception {
        var response = send(route, body, type, "application/json");
        assertEquals(200, response.statusCode(), route);
        JsonNode result = json.readTree(response.body());
        assertNotNull(result);
        return result;
    }

    static final String JSON = "application/json";

    @ParameterizedTest
    @MethodSource("routes")
    public void positive(String route) throws Exception {
        long id = ThreadLocalRandom.current().nextLong(100000000, 999999999);
        String name = "kt" + id;
        String path = route.split(" ")[1];
        String base = path.startsWith("/pet") ? "/pet" :
                      path.startsWith("/user") ? "/user" : "/store/order";
        String item = base + "/" + (base.equals("/user") ? name : id);
        var data = json.createObjectNode().put("id", id);
        switch (base) {
            case "/pet" -> {
                data.put("name", name).put("status", "available");
                data.putArray("photoUrls");
            }
            case "/user" -> data.put("username", name).put("firstName", "Anton");
            default -> data.put("petId", id).put("quantity", 1).put("status", "placed");
        }
        boolean create = route.equals("POST " + base) || path.contains("createWith");
        boolean cleanup = false;
        String target = route.replace("{id}", Long.toString(id)).replace("{name}", name);
        String body = "";
        String type = JSON;
        try {
            if (!create && !path.equals("/store/inventory") && !path.equals("/user/logout")) {
                ok("POST " + base, data.toString(), JSON);
                cleanup = true;
            }
            if (create) {
                body = path.contains("createWith") ? "[" + data + "]" : data.toString();
            } else if (route.startsWith("PUT")) {
                body = data.put(base.equals("/pet") ? "name" : "firstName", "Max").toString();
            } else if (path.endsWith("uploadImage")) {
                type = "multipart/form-data; boundary=KtBound";
                body = "--KtBound\r\nContent-Disposition: form-data; name=\"file\"; filename=\"pet.svg\"\r\n"
                     + "Content-Type: image/svg+xml\r\n\r\n<svg xmlns=\"http://www.w3.org/2000/svg\"/>\r\n--KtBound--\r\n";
            } else if (route.startsWith("POST")) {
                type = "application/x-www-form-urlencoded";
                body = "name=Max&status=sold";
            } else if (path.endsWith("login")) {
                target += "?username=" + name + "&password=demo";
            } else if (path.endsWith("findByStatus")) {
                target += "?status=available";
            }
            JsonNode result = ok(target, body, type);
            cleanup = (cleanup || create) && !route.startsWith("DELETE");
            if (path.endsWith("findByStatus")) {
                assertTrue(result.isArray());
                boolean found = false;
                for (JsonNode pet : result) if (pet.path("id").asLong() == id) found = true;
                assertTrue(found);
            } else if (path.endsWith("inventory")) {
                assertTrue(result.isObject());
            } else if (route.startsWith("DELETE")) {
                assertEquals(404, send("GET " + item, "", JSON, JSON).statusCode());
            } else if (create || route.startsWith("PUT") || type.startsWith("application/x")) {
                var saved = ok("GET " + item, "", JSON);
                assertEquals(id, saved.path("id").asLong());
                if (!create) assertEquals("Max", saved.path(base.equals("/pet") ? "name" : "firstName").asText());
            } else if (target.equals("GET " + item)) {
                assertEquals(id, result.path("id").asLong());
            } else {
                assertTrue(result.hasNonNull("message"));
            }
        } finally {
            if (cleanup) ok("DELETE " + item, "", JSON);
        }
    }

    @ParameterizedTest
    @MethodSource("routes")
    public void negative(String route) throws Exception {
        String missing = "absent" + UUID.randomUUID();
        String target = route.replace("{name}", missing)
            .replace("{id}", Long.toString(ThreadLocalRandom.current().nextLong(10000000000L, 90000000000L)));
        if (route.endsWith("findByStatus")) {
            JsonNode result = ok(target + "?status=" + missing, "", JSON);
            assertTrue(result.isArray() && result.isEmpty());
        } else if (route.endsWith("inventory") || route.endsWith("logout")) {
            assertEquals(406, send(target, "", JSON, "text/plain").statusCode());
        } else if (route.endsWith("login")) {
            assertEquals(400, send(target + "?username=&password=", "", JSON, JSON).statusCode());
        } else if (route.startsWith("GET") || route.startsWith("DELETE")) {
            assertEquals(404, send(target, "", JSON, JSON).statusCode());
        } else {
            assertEquals(415, send(target, "invalid", "text/plain", JSON).statusCode());
        }
    }
}

