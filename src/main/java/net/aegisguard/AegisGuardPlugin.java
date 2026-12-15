package net.aegisguard;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class AegisGuardPlugin extends JavaPlugin implements Listener {
    private final Map<UUID, Long> lastChat = new HashMap<>();
    private final Map<UUID, Deque<String>> recentMessages = new HashMap<>();
    private final Map<UUID, Long> lastCommand = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("AegisGuard enabled.");
    }

    @Override
    public void onDisable() {
        lastChat.clear();
        recentMessages.clear();
        lastCommand.clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (!getConfig().getBoolean("chat.enabled", true)) {
            return;
        }

        Player player = event.getPlayer();
        if (player.hasPermission("aegisguard.bypass")) {
            return;
        }

        long now = System.currentTimeMillis();
        long cooldown = getConfig().getLong("chat.cooldown-millis", 700L);
        Long previous = lastChat.put(player.getUniqueId(), now);
        if (previous != null && now - previous < cooldown) {
            event.setCancelled(true);
            player.sendMessage(ChatColor.RED + "Please wait before sending another message.");
            return;
        }

        String message = event.getMessage().trim().toLowerCase();
        Deque<String> messages = recentMessages.computeIfAbsent(player.getUniqueId(), key -> new ArrayDeque<>());
        messages.addLast(message);
        while (messages.size() > getConfig().getInt("chat.max-duplicates", 3)) {
            messages.removeFirst();
        }

        boolean repeated = messages.size() == getConfig().getInt("chat.max-duplicates", 3)
                && messages.stream().distinct().count() == 1;
        if (repeated) {
            event.setCancelled(true);
            player.sendMessage(ChatColor.RED + "Repeated messages are not allowed.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!getConfig().getBoolean("commands.enabled", true)) {
            return;
        }

        Player player = event.getPlayer();
        if (player.hasPermission("aegisguard.bypass")) {
            return;
        }

        long now = System.currentTimeMillis();
        long cooldown = getConfig().getLong("commands.cooldown-millis", 500L);
        Long previous = lastCommand.put(player.getUniqueId(), now);
        if (previous != null && now - previous < cooldown) {
            event.setCancelled(true);
            player.sendMessage(ChatColor.RED + "Please wait before running another command.");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!getConfig().getBoolean("illegal-items.enabled", true)) {
            return;
        }

        Player player = event.getPlayer();
        for (ItemStack item : player.getInventory().getContents()) {
            if (item == null || !item.hasItemMeta()) {
                continue;
            }

            ItemMeta meta = item.getItemMeta();
            int maxNameLength = getConfig().getInt("illegal-items.max-custom-name-length", 128);
            int maxLoreLines = getConfig().getInt("illegal-items.max-lore-lines", 16);

            if (meta.hasDisplayName() && meta.getDisplayName().length() > maxNameLength) {
                item.setAmount(0);
                getLogger().warning("Removed oversized item name from " + player.getName());
                break;
            }
            if (meta.hasLore() && meta.getLore() != null
                    && meta.getLore().size() > maxLoreLines) {
                item.setAmount(0);
                getLogger().warning("Removed oversized item lore from " + player.getName());
                break;
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("aegisguard")) {
            return false;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            sender.sendMessage(ChatColor.GREEN + "AegisGuard configuration reloaded.");
            return true;
        }

        sender.sendMessage(ChatColor.GREEN + "AegisGuard " + getDescription().getVersion()
                + " is running.");
        sender.sendMessage(ChatColor.GRAY + "Use /aegisguard reload to reload the configuration.");
        return true;
    }
}
