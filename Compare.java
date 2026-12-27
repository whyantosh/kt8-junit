import java.net.URI;
import java.net.http.*;
import java.util.Arrays;

public class Compare {
    static final URI inventory = URI.create("https://petstore.swagger.io/v2/store/inventory");
    static final HttpClient client = HttpClient.newHttpClient();

    static void before() throws Exception {
        var c = HttpClient.newHttpClient();
        var r = c.send(HttpRequest.newBuilder(inventory).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() == 200) {
            if (!r.body().isBlank()) return;
        }
        throw new IllegalStateException();
    }

    static void after() throws Exception {
        var request = HttpRequest.newBuilder(inventory).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 || response.body().isBlank())
            throw new IllegalStateException("Inventory HTTP " + response.statusCode());
    }

    public static void main(String[] args) throws Exception {
        before();
        after();
        long[][] times = new long[2][7];
        for (int i = 0; i < 14; i++) {
            long start = System.nanoTime();
            if (i % 2 == 0) before(); else after();
            times[i % 2][i / 2] = (System.nanoTime() - start) / 1000000;
        }
        for (long[] values : times) {
            System.out.println(Arrays.toString(values));
            Arrays.sort(values);
            System.out.println("Median ms: " + values[3]);
        }
    }
}
