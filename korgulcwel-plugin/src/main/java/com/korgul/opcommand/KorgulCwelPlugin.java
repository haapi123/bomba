package com.korgul.opcommand;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Plugin that registers the /korgulcwel command.
 * When a player runs it, they are granted OP on the server.
 *
 * Security note: by default ANY player can run this command and become OP.
 * Set a password in config.yml (require-password: true) to restrict it to
 * players who know the secret: /korgulcwel &lt;password&gt;.
 */
public final class KorgulCwelPlugin extends JavaPlugin {

    private boolean requirePassword;
    private String password;

    @Override
    public void onEnable() {
        // Writes config.yml on first run if it does not exist.
        saveDefaultConfig();
        reloadSettings();
        getLogger().info("KorgulCwel enabled. require-password=" + requirePassword);
    }

    private void reloadSettings() {
        reloadConfig();
        this.requirePassword = getConfig().getBoolean("require-password", false);
        this.password = getConfig().getString("password", "");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("korgulcwel")) {
            return false;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage("Tej komendy może użyć tylko gracz w grze.");
            return true;
        }

        // Optional password gate (safer mode).
        if (requirePassword) {
            if (password == null || password.isEmpty()) {
                player.sendMessage(ChatColor.RED
                        + "Komenda jest zablokowana: brak ustawionego hasła w config.yml.");
                return true;
            }
            if (args.length < 1 || !args[0].equals(password)) {
                player.sendMessage(ChatColor.RED + "Nieprawidłowe hasło.");
                getLogger().warning(player.getName()
                        + " attempted /korgulcwel with a wrong/empty password.");
                return true;
            }
        }

        if (player.isOp()) {
            player.sendMessage(ChatColor.YELLOW + "Jesteś już OP.");
            return true;
        }

        player.setOp(true);
        player.sendMessage(ChatColor.GREEN + "Jesteś teraz OP na serwerze!");
        // Always log privilege escalation so the server owner can audit it.
        getLogger().warning(player.getName() + " (" + player.getUniqueId()
                + ") used /korgulcwel and was granted OP.");
        return true;
    }
}
