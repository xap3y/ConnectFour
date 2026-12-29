package eu.xap3y.connectfour.util;

import eu.xap3y.connectfour.ConnectFour;
import lombok.Value;
import lombok.experimental.Accessors;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

public final class RequestHttp {

    private RequestHttp() {}

    public static CompletableFuture<UpdateCheckResult> isNewest() {
        return CompletableFuture.supplyAsync(() -> {
            String body;
            try {
                body = fetch(ConnectFour.VERSION_UPSTREAM_URL);
            } catch (IOException ex) {
                return new UpdateCheckResult(false, null);
            }
            if (isOlder(ConnectFour.VERSION, body)) {
                return new UpdateCheckResult(false, body);
            }
            return new UpdateCheckResult(true, null);
        });
    }

    private static String fetch(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(10000);
        try {
            if (connection.getResponseCode() / 100 != 2) {
                throw new IOException("HTTP " + connection.getResponseCode());
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                String line = reader.readLine();
                return line == null ? "" : line.trim();
            }
        } finally {
            connection.disconnect();
        }
    }

    /** Compares part by part, so 1.5.10 is newer than 1.5.9 and 1.6 is newer than 1.5.10. */
    static boolean isOlder(String version, String other) {
        String[] a = version.split("\\.");
        String[] b = other.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int partA = i < a.length ? toIntSafe(a[i]) : 0;
            int partB = i < b.length ? toIntSafe(b[i]) : 0;
            if (partA != partB) return partA < partB;
        }
        return false;
    }

    private static int toIntSafe(String s) {
        try { return Integer.parseInt(s); } catch (Exception e) { return 0; }
    }

    @Value
    @Accessors(fluent = true)
    public static class UpdateCheckResult {
        boolean isUpToDate;
        String latestVersion;
    }
}
