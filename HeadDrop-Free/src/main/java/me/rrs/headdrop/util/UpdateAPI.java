package me.rrs.headdrop.util;

import me.rrs.headdrop.HeadDrop;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

public class UpdateAPI {

    private static final int TIMEOUT_MS = 5000;

    public boolean hasGithubUpdate(String owner, String repository) {
        String latest = getGithubVersion(owner, repository);
        return !getCurrentVersion().equals(latest);
    }

    public String getGithubVersion(String owner, String repository) {
        String current = getCurrentVersion();
        try {
            HttpURLConnection connection = openGetConnection(
                    "https://api.github.com/repos/" + owner + "/" + repository + "/releases/latest");
            try (InputStream inputStream = connection.getInputStream()) {
                JSONObject response = new JSONObject(new JSONTokener(inputStream));
                return response.optString("tag_name", current);
            } finally {
                connection.disconnect();
            }
        } catch (Exception exception) {
            return current;
        }
    }

    public boolean hasSpigotUpdate(String resourceId) {
        String latest = getSpigotVersion(resourceId);
        return !getCurrentVersion().equalsIgnoreCase(latest);
    }

    public String getSpigotVersion(String resourceId) {
        String current = getCurrentVersion();
        try {
            HttpURLConnection connection = openGetConnection(
                    "https://api.spigotmc.org/legacy/update.php?resource=" + resourceId);
            try (InputStream inputStream = connection.getInputStream();
                 Scanner scanner = new Scanner(inputStream, StandardCharsets.UTF_8)) {
                return scanner.hasNext() ? scanner.next() : current;
            } finally {
                connection.disconnect();
            }
        } catch (Exception exception) {
            return current;
        }
    }

    private static HttpURLConnection openGetConnection(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        connection.setRequestProperty("User-Agent", "HeadDrop");
        return connection;
    }

    private static String getCurrentVersion() {
        return HeadDrop.getInstance().getPluginMeta().getVersion();
    }
}
