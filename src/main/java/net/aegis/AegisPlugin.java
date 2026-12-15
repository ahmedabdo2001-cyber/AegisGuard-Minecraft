package net.aegis;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AegisPlugin extends JavaPlugin implements Listener {
    private final Map<UUID, Long> lastChat = new ConcurrentHashMap<>();
    private final Map<UUID, Deque<String>> recentMessages = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastCommand = new ConcurrentHashMap<>();
    private final Map<UUID, MovementSample> movementSamples = new HashMap<>();
    private final Map<UUID, Long> lastAlert = new HashMap<>();
    private final Deque<Long> recentJoins = new ArrayDeque<>();
    private long lastBotAlert;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("Aegis enabled.");
    }

    @Override
    public void onDisable() {
        lastChat.clear();
        recentMessages.clear();
        lastCommand.clear();
        movementSamples.clear();
        lastAlert.clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (!getConfig().getBoolean("chat.enabled", true)) {
            return;
        }

        Player player = event.getPlayer();
        if (player.hasPermission("aegis.bypass")) {
            return;
        }

        long now = System.currentTimeMillis();
        long cooldown = getConfig().getLong("chat.cooldown-millis", 700L);
        Long previous = lastChat.put(player.getUniqueId(), now);
        if (previous != null && now - previous < cooldown) {
            event.setCancelled(true);
            player.sendMessage(ChatColor.RED + "Please wait before sending another message.");
            alertStaff(player, "chat spam");
            return;
        }

        String message = event.getMessage().trim().toLowerCase();
        Deque<String> messages = recentMessages.computeIfAbsent(player.getUniqueId(), key -> new ArrayDeque<>());
        synchronized (messages) {
            messages.addLast(message);
            int maxDuplicates = getConfig().getInt("chat.max-duplicates", 3);
            while (messages.size() > maxDuplicates) {
                messages.removeFirst();
            }

            if (messages.size() == maxDuplicates && messages.stream().distinct().count() == 1) {
                event.setCancelled(true);
                player.sendMessage(ChatColor.RED + "Repeated messages are not allowed.");
                alertStaff(player, "repeated chat messages");
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!getConfig().getBoolean("commands.enabled", true)) {
            return;
        }

        Player player = event.getPlayer();
        if (player.hasPermission("aegis.bypass")) {
            return;
        }

        long now = System.currentTimeMillis();
        long cooldown = getConfig().getLong("commands.cooldown-millis", 500L);
        Long previous = lastCommand.put(player.getUniqueId(), now);
        if (previous != null && now - previous < cooldown) {
            event.setCancelled(true);
            player.sendMessage(ChatColor.RED + "Please wait before running another command.");
            alertStaff(player, "command spam");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!getConfig().getBoolean("detections.speed.enabled", true)) {
            return;
        }

        Player player = event.getPlayer();
        if (isExempt(player) || event.getTo() == null) {
            movementSamples.remove(player.getUniqueId());
            return;
        }

        Location from = event.getFrom();
        Location to = event.getTo();
        if (!from.getWorld().equals(to.getWorld())) {
            movementSamples.remove(player.getUniqueId());
            return;
        }

        long now = System.currentTimeMillis();
        MovementSample previous = movementSamples.put(player.getUniqueId(), new MovementSample(to, now, 0));
        if (previous == null || now <= previous.time || now - previous.time > 2_000L) {
            return;
        }

        double distance = Math.hypot(to.getX() - previous.location.getX(), to.getZ() - previous.location.getZ());
        double speed = distance * 1_000.0 / (now - previous.time);
        double limit = getConfig().getDouble("detections.speed.blocks-per-second", 12.0);
        int violations = speed > limit ? previous.violations + 1 : 0;
        movementSamples.put(player.getUniqueId(), new MovementSample(to, now, violations));

        if (violations >= getConfig().getInt("detections.speed.consecutive-samples", 4)) {
            alertStaff(player, "possible speed hack");
            movementSamples.put(player.getUniqueId(), new MovementSample(to, now, 0));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFlightToggle(PlayerToggleFlightEvent event) {
        Player player = event.getPlayer();
        if (getConfig().getBoolean("detections.flight.enabled", true)
                && event.isFlying()
                && !player.getAllowFlight()
                && !player.hasPermission("aegis.bypass")) {
            event.setCancelled(true);
            alertStaff(player, "unauthorized flight toggle");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!getConfig().getBoolean("detections.reach.enabled", true)
                || !(event.getDamager() instanceof Player attacker)
                || !(event.getEntity() instanceof LivingEntity target)
                || attacker.hasPermission("aegis.bypass")) {
            return;
        }

        double reach = attacker.getEyeLocation().distance(target.getLocation().add(0, target.getHeight() / 2.0, 0));
        double limit = getConfig().getDouble("detections.reach.max-distance", 5.0);
        if (reach > limit) {
            alertStaff(attacker, String.format("possible extended reach (%.1f blocks)", reach));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent event) {
        if (!getConfig().getBoolean("illegal-items.enabled", true)) {
            return;
        }

        Player player = event.getPlayer();
        boolean removedItem = false;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item == null || !item.hasItemMeta()) {
                continue;
            }

            ItemMeta meta = item.getItemMeta();
            int maxNameLength = getConfig().getInt("illegal-items.max-custom-name-length", 128);
            int maxLoreLines = getConfig().getInt("illegal-items.max-lore-lines", 16);
            boolean oversizedName = meta.hasDisplayName() && meta.getDisplayName().length() > maxNameLength;
            boolean oversizedLore = meta.hasLore() && meta.getLore() != null
                    && meta.getLore().size() > maxLoreLines;

            if (oversizedName || oversizedLore) {
                item.setAmount(0);
                removedItem = true;
            }
        }

        if (removedItem) {
            getLogger().warning("Removed an item with oversized metadata from " + player.getName());
            alertStaff(player, "oversized item metadata detected");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoinBurst(PlayerJoinEvent event) {
        if (!getConfig().getBoolean("anti-bot.enabled", true)) {
            return;
        }

        long now = System.currentTimeMillis();
        long windowSeconds = getConfig().getLong("anti-bot.window-seconds", 10L);
        long cutoff = now - windowSeconds * 1_000L;
        while (!recentJoins.isEmpty() && recentJoins.peekFirst() < cutoff) {
            recentJoins.removeFirst();
        }
        recentJoins.addLast(now);

        int threshold = getConfig().getInt("anti-bot.joins-threshold", 8);
        long alertCooldown = getConfig().getLong("anti-bot.alert-cooldown-seconds", 30L) * 1_000L;
        if (recentJoins.size() < threshold || now - lastBotAlert < alertCooldown) {
            return;
        }

        lastBotAlert = now;
        String message = ChatColor.DARK_RED + "[Aegis] "
                + ChatColor.YELLOW + "Possible bot join burst: "
                + ChatColor.WHITE + recentJoins.size()
                + " players joined within " + windowSeconds
                + " seconds. Review the server activity.";
        getLogger().warning("Possible bot join burst: " + recentJoins.size()
                + " players joined within " + windowSeconds + " seconds.");
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("aegis.alerts")) {
                online.sendMessage(message);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        lastChat.remove(playerId);
        recentMessages.remove(playerId);
        lastCommand.remove(playerId);
        movementSamples.remove(playerId);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("aegis")) {
            return false;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            sender.sendMessage(ChatColor.GREEN + "Aegis configuration reloaded.");
            return true;
        }

        sender.sendMessage(ChatColor.GREEN + "Aegis " + getDescription().getVersion() + " is running.");
        sender.sendMessage(ChatColor.GRAY + "Use /aegis reload to reload the configuration.");
        return true;
    }

    private boolean isExempt(Player player) {
        return player.hasPermission("aegis.bypass")
                || player.getAllowFlight()
                || player.isFlying()
                || player.isGliding()
                || player.isInsideVehicle()
                || player.getGameMode() == GameMode.CREATIVE
                || player.getGameMode() == GameMode.SPECTATOR
                || player.hasPotionEffect(PotionEffectType.SPEED);
    }

    private void alertStaff(Player player, String reason) {
        Runnable notify = () -> {
            long now = System.currentTimeMillis();
            long cooldown = getConfig().getLong("alerts.cooldown-millis", 5_000L);
            Long previous = lastAlert.get(player.getUniqueId());
            if (previous != null && now - previous < cooldown) {
                return;
            }
            lastAlert.put(player.getUniqueId(), now);

            String message = ChatColor.DARK_RED + "[Aegis] "
                    + ChatColor.YELLOW + player.getName()
                    + ChatColor.GRAY + " may be cheating: "
                    + ChatColor.WHITE + reason;
            getLogger().warning(player.getName() + " flagged: " + reason);
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.hasPermission("aegis.alerts")) {
                    online.sendMessage(message);
                }
            }
        };

        if (Bukkit.isPrimaryThread()) {
            notify.run();
        } else {
            Bukkit.getScheduler().runTask(this, notify);
        }
    }

    private static final class MovementSample {
        private final Location location;
        private final long time;
        private final int violations;

        private MovementSample(Location location, long time, int violations) {
            this.location = location.clone();
            this.time = time;
            this.violations = violations;
        }
    }
}
