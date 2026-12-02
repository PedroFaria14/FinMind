import java.net.HttpURLConnection;
import java.net.URI;

/** Small runtime probe using the JRE only; never prints a response body or configuration. */
public final class HealthCheck {
    private HealthCheck() {}
    public static void main(String[] args) {
        HttpURLConnection connection = null;
        try {
            String port = System.getenv().getOrDefault("SERVER_PORT", "8080");
            connection = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + "/actuator/health/readiness").toURL().openConnection();
            connection.setConnectTimeout(2000); connection.setReadTimeout(3000);
            connection.setInstanceFollowRedirects(false);
            if (connection.getResponseCode() != 200) System.exit(1);
        } catch (Exception exception) { System.exit(1); }
        finally { if (connection != null) connection.disconnect(); }
    }
}
