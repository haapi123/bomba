package pl.robrun;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.bukkit.entity.Player;

/** Rozdaje paczkę TXT graczom z małego serwera HTTP w pluginie albo z adresu podanego w configu. */
final class PackServer {
    private static final UUID ID = UUID.fromString("7d2f0b1e-5c1a-4a52-9d7b-0b0000b2026a");
    private final RobRunPlugin plugin;
    private HttpServer server;
    private byte[] zip, sha1;

    PackServer(RobRunPlugin plugin) {
        this.plugin = plugin;
        try (var in = plugin.getResource("RobRun-TXT.zip")) {
            zip = in.readAllBytes();
            sha1 = MessageDigest.getInstance("SHA-1").digest(zip);
            Files.write(new File(plugin.getDataFolder(), "RobRun-TXT.zip").toPath(), zip);
            if (enabled() && url().isEmpty()) {
                int port = plugin.getConfig().getInt("resource-pack.port", 8163);
                server = HttpServer.create(new InetSocketAddress(port), 0);
                server.createContext("/", x -> {
                    try (x) {
                        x.getResponseHeaders().set("Content-Type", "application/zip");
                        x.sendResponseHeaders(200, zip.length);
                        x.getResponseBody().write(zip);
                    }
                });
                server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
                server.start();
                plugin.getLogger().info("Paczka TXT dostępna na porcie " + port);
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Paczka TXT nie jest rozdawana (" + e + "). Gra działa bez niej.");
        }
    }

    private boolean enabled() { return plugin.getConfig().getBoolean("resource-pack.enabled", true); }

    private String url() { return plugin.getConfig().getString("resource-pack.url", "").trim(); }

    void send(Player p) {
        if (!enabled() || zip == null) return;
        String url = url();
        if (url.isEmpty()) {
            if (server == null) return;
            String host = plugin.getConfig().getString("resource-pack.host", "").trim();
            // bez ustawionego adresu używamy tego, pod którym gracz sam wszedł na serwer
            if (host.isEmpty()) host = p.getVirtualHost() == null ? "localhost" : p.getVirtualHost().getHostString();
            if (host.contains(":") && !host.startsWith("[")) host = "[" + host + "]";
            url = "http://" + host + ":" + server.getAddress().getPort() + "/RobRun-TXT.zip";
        }
        p.setResourcePack(ID, url, sha1, Msg.mm("<gold>ROB RUN</gold> — tekstury broni, aut i menu"), plugin.getConfig().getBoolean("resource-pack.required", false));
    }

    void stop() { if (server != null) server.stop(0); }
}
