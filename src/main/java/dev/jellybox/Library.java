package dev.jellybox;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.stream.Stream;

public final class Library {
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    public static List<Track> local(String query) throws IOException {
    Path root = FMLPaths.GAMEDIR.get().resolve(JellyboxClient.FOLDER.get());
    Files.createDirectories(root);

    String q = query.toLowerCase(Locale.ROOT);

    try (Stream<Path> files = Files.walk(root, FileVisitOption.FOLLOW_LINKS)) {
        return files
                .filter(Files::isRegularFile)
                .filter(p -> {
                    String file = p.getFileName().toString();
                    int dot = file.lastIndexOf('.');

                    if (dot < 1) return false;

                    String ext = file.substring(dot + 1).toLowerCase(Locale.ROOT);

                    return Set.of("mp3", "ogg", "wav").contains(ext)
                            && file.substring(0, dot).toLowerCase(Locale.ROOT).contains(q);
                })
                .sorted()
                .map(p -> {
                    String file = p.getFileName().toString();
                    int dot = file.lastIndexOf('.');
                    String ext = file.substring(dot + 1).toLowerCase(Locale.ROOT);

                    return new Track(
                            file.substring(0, dot),
                            ext,
                            () -> Files.newInputStream(p)
                    );
                })
                .toList();
    }
}

    public static List<Track> jellyfin(String query) throws Exception {
        String base = JellyboxClient.URL.get().strip().replaceAll("/+$", "");
        String key = JellyboxClient.API_KEY.get().strip();
        if (base.isEmpty() || key.isEmpty())
            throw new IOException("Set the server URL and API key in Mods > Jellybox > Config");

        String url = base + "/Items?IncludeItemTypes=Audio&Recursive=true&SortBy=SortName&Limit=500"
                + "&SearchTerm=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
        HttpResponse<String> res = HTTP.send(request(url, key).timeout(Duration.ofSeconds(20)).build(),
                HttpResponse.BodyHandlers.ofString());
        check(res.statusCode());

        List<Track> tracks = new ArrayList<>();
        for (JsonElement el : JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonArray("Items")) {
            JsonObject o = el.getAsJsonObject();
            String name = o.get("Name").getAsString();
            if (o.has("AlbumArtist") && !o.get("AlbumArtist").isJsonNull())
                name = o.get("AlbumArtist").getAsString() + " - " + name;
            // The server transcodes to MP3, so any source format works
            String stream = base + "/Audio/" + o.get("Id").getAsString()
                    + "/stream.mp3?static=false&audioCodec=mp3&audioBitRate=192000";
            tracks.add(new Track(name, "mp3", () -> {
                HttpResponse<InputStream> r = HTTP.send(request(stream, key).build(),
                        HttpResponse.BodyHandlers.ofInputStream());
                if (r.statusCode() != 200) r.body().close();
                check(r.statusCode());
                return r.body();
            }));
        }
        return tracks;
    }

    private static HttpRequest.Builder request(String url, String key) {
        return HttpRequest.newBuilder(URI.create(url))
                .header("Authorization", "MediaBrowser Token=\"" + key + "\"");
    }

    private static void check(int status) throws IOException {
        if (status != 200) throw new IOException("Jellyfin returned HTTP " + status);
    }
}
