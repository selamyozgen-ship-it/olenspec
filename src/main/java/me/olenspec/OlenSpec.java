package me.olenspec;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public class OlenSpec extends JavaPlugin implements Listener, CommandExecutor {

    // Bu ölüm için /izle hakkı kullanıldı mı? (girişte ve ölümde sıfırlanır)
    private final Set<UUID> replayUsed = new HashSet<>();

    private File dataFile;
    private YamlConfiguration data;

    private boolean enabled;
    private String worldName;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();

        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);

        Bukkit.getPluginManager().registerEvents(this, this);
        getCommand("olenspec").setExecutor(this);
        getCommand("dil").setExecutor(this);
        getCommand("izle").setExecutor(this);
    }

    @Override
    public void onDisable() {
        saveData();
    }

    private void loadSettings() {
        enabled = getConfig().getBoolean("enabled", true);
        worldName = getConfig().getString("world-name", "world");
    }

    private void saveData() {
        try {
            data.save(dataFile);
        } catch (IOException ex) {
            getLogger().warning("data.yml kaydedilemedi: " + ex.getMessage());
        }
    }

    // ---------- Yardımcılar ----------

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private boolean isEnglish(Player p) {
        return "en".equals(data.getString("lang." + p.getUniqueId(), "tr"));
    }

    private void msg(Player p, String tr, String en) {
        p.sendMessage(color(isEnglish(p) ? en : tr));
    }

    private Location getDeathLocation(UUID id) {
        try {
            return data.getLocation("death." + id);
        } catch (Exception ex) {
            return null;
        }
    }

    // ---------- Olaylar ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        if (!data.contains("lang." + id)) {
            data.set("lang." + id, "tr");
            saveData();
        }
        replayUsed.remove(id);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        if (!enabled) return;

        Player victim = e.getEntity();
        // Sadece çekim dünyasında çalışır
        if (!victim.getWorld().getName().startsWith(worldName)) return;

        UUID id = victim.getUniqueId();
        data.set("death." + id, victim.getLocation());
        replayUsed.remove(id);
        saveData();

        // 2 tick sonra canlandır
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!victim.isOnline()) return;
            if (victim.isDead()) victim.spigot().respawn();

            // 1 tick sonra seyirci moduna al
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (!victim.isOnline()) return;
                victim.setGameMode(GameMode.SPECTATOR);

                // 2 saniye sonra "oyundan ayrıldı" mesajı
                Bukkit.getScheduler().runTaskLater(this, () -> {
                    String leave = color("&e" + victim.getName() + " oyundan ayrıldı.");
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        online.sendMessage(leave);
                    }

                    // 10 tick sonra sadece ölene izleme teklifi
                    Bukkit.getScheduler().runTaskLater(this, () -> {
                        if (!victim.isOnline()) return;
                        msg(victim,
                                "&e[Sistem] &bÖldüğün kısmı izlemek ister misin? &7(Yaz: &a/izle&7)",
                                "&e[System] &bWould you like to tp to your death point? &7(Type: &a/izle&7)");
                    }, 10L);
                }, 40L);
            }, 1L);
        }, 2L);
    }

    // ---------- Komutlar ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "olenspec":
                return handleToggle(sender, args);
            case "dil":
                return handleLang(sender, args);
            case "izle":
                return handleReplay(sender);
            default:
                return false;
        }
    }

    private boolean handleToggle(CommandSender sender, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            loadSettings();
            sender.sendMessage(color("&a[OlenSpec] Ayarlar yeniden yüklendi. Dünya: &b" + worldName));
            return true;
        }

        if (args.length > 0) {
            String a = args[0].toLowerCase(Locale.ROOT);
            if (a.equals("ac") || a.equals("aç") || a.equals("on")) {
                enabled = true;
            } else if (a.equals("kapat") || a.equals("off")) {
                enabled = false;
            } else {
                sender.sendMessage(color("&eKullanım: &f/olenspec [ac|kapat|reload]"));
                return true;
            }
        } else {
            enabled = !enabled; // argüman yoksa aç/kapa değiştir
        }

        getConfig().set("enabled", enabled);
        saveConfig();
        sender.sendMessage(color("&a[OlenSpec] Sistem artık: "
                + (enabled ? "&bAÇIK" : "&cKAPALI")
                + " &7(dünya: " + worldName + ")"));
        return true;
    }

    private boolean handleLang(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Bu komut sadece oyuncular içindir.");
            return true;
        }
        Player p = (Player) sender;
        String arg = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";

        if (arg.equals("tr") || arg.equals("turkish") || arg.equals("türkçe")) {
            data.set("lang." + p.getUniqueId(), "tr");
            saveData();
            p.sendMessage(color("&a[Sistem] Diliniz &bTürkçe &aolarak ayarlandı."));
        } else if (arg.equals("en") || arg.equals("english")) {
            data.set("lang." + p.getUniqueId(), "en");
            saveData();
            p.sendMessage(color("&a[System] Your language has been set to &bEnglish&a."));
        } else {
            msg(p, "&eKullanım: &f/dil <tr/en>", "&eUsage: &f/lang <tr/en>");
        }
        return true;
    }

    private boolean handleReplay(CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Bu komut sadece oyuncular içindir.");
            return true;
        }
        Player p = (Player) sender;
        UUID id = p.getUniqueId();

        if (!enabled) {
            msg(p, "&cBu sistem şu an kapalı.", "&cThis system is currently disabled.");
            return true;
        }
        if (p.getGameMode() != GameMode.SPECTATOR) {
            msg(p,
                    "&cBu komutu kullanabilmek için seyirci modunda olmalısın!",
                    "&cYou must be in Spectator mode to use this command!");
            return true;
        }
        if (replayUsed.contains(id)) {
            msg(p,
                    "&cBu ölüm için izleme hakkını zaten kullandın!",
                    "&cYou have already used your replay chance for this death!");
            return true;
        }
        Location loc = getDeathLocation(id);
        if (loc == null || loc.getWorld() == null) {
            msg(p,
                    "&cIşınlanacak bir ölüm konumu bulunamadı!",
                    "&cNo death location found!");
            return true;
        }

        replayUsed.add(id);
        p.teleport(loc);
        msg(p,
                "&a[Sistem] &eÖldüğün konuma ışınlandın!",
                "&a[System] &eTeleported to your death location!");
        return true;
    }
}
