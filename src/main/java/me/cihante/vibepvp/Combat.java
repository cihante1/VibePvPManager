package me.cihante.vibepvp;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.*;

public class Combat implements Listener {
    private final VibePvPManager plugin;
    private final Map<UUID, Tag> tags = new HashMap<>();
    private final Set<UUID> loggers = new HashSet<>();

    private static final class Tag {
        long end;
        String opponent;
        final BossBar bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
    }

    public Combat(VibePvPManager plugin) {
        this.plugin = plugin;
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 10, 10);
    }

    private long duration() {
        return Math.max(1, plugin.getConfig().getInt("combat.seconds", 10)) * 1000L;
    }

    private boolean option(String key) {
        return plugin.getConfig().getBoolean("combat." + key, true);
    }

    private void send(Player p, String key) {
        String text = plugin.lang("combat." + key);
        if (!text.isEmpty()) p.sendMessage(VibePvPManager.MM.deserialize(text));
    }

    private Component message(String key, String name, String killer) {
        return VibePvPManager.MM.deserialize(plugin.lang("combat." + key)
                .replace("{name}", name).replace("{killer}", killer));
    }

    private void tag(Player p, Player other) {
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return;
        Tag t = tags.get(p.getUniqueId());
        if (t == null) {
            t = new Tag();
            tags.put(p.getUniqueId(), t);
            send(p, "started");
            p.showBossBar(t.bar);
        }
        t.end = System.currentTimeMillis() + duration();
        t.opponent = other.getName();
        update(t, duration());
    }

    private void update(Tag t, long left) {
        t.bar.name(VibePvPManager.MM.deserialize(plugin.lang("combat.bar")
                .replace("{time}", String.valueOf((left + 999) / 1000))));
        t.bar.progress(Math.min(1f, (float) left / duration()));
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (UUID id : new ArrayList<>(tags.keySet())) {
            Tag t = tags.get(id);
            if (t.end > now) {
                update(t, t.end - now);
                continue;
            }
            Player p = plugin.getServer().getPlayer(id);
            untag(p, id);
            if (p != null) send(p, "ended");
        }
    }

    private Tag untag(Player p, UUID id) {
        Tag t = tags.remove(id);
        if (t != null && p != null) p.hideBossBar(t.bar);
        return t;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!option("enabled") || !(e.getEntity() instanceof Player victim) || plugin.isDisabled(victim.getWorld())) return;
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Player shooter) d = shooter;
        if (!(d instanceof Player attacker) || attacker.equals(victim)) return;
        tag(attacker, victim);
        tag(victim, attacker);
    }

    // LOWEST: ana siniftaki temizlikten once calisir
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        Tag t = untag(p, p.getUniqueId());
        if (t == null || !option("kill-on-logout")) return;
        if (e.getReason() == PlayerQuitEvent.QuitReason.KICKED) return;
        // keepInventory acik olsa da esyalar yere duser
        for (ItemStack item : p.getInventory().getContents()) {
            if (item != null && !item.getType().isAir()
                    && !item.containsEnchantment(org.bukkit.enchantments.Enchantment.VANISHING_CURSE)) {
                p.getWorld().dropItemNaturally(p.getLocation(), item);
            }
        }
        p.getInventory().clear();
        loggers.add(p.getUniqueId());
        plugin.getServer().broadcast(message("logout", p.getName(), t.opponent));
        p.setHealth(0);
        loggers.remove(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player dead = e.getPlayer();
        untag(dead, dead.getUniqueId());
        // Rakibi olen kisinin savasi da biter
        for (UUID id : new ArrayList<>(tags.keySet())) {
            if (!dead.getName().equals(tags.get(id).opponent)) continue;
            Player other = plugin.getServer().getPlayer(id);
            untag(other, id);
            if (other != null) send(other, "ended");
        }
        if (loggers.contains(dead.getUniqueId())) {
            e.deathMessage(null);
            return;
        }
        Player killer = dead.getKiller();
        if (killer != null && !killer.equals(dead) && option("death-message")) {
            e.deathMessage(message("death", dead.getName(), killer.getName()));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!tags.containsKey(e.getPlayer().getUniqueId())) return;
        String cmd = e.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        cmd = cmd.substring(cmd.indexOf(':') + 1);
        if (plugin.getConfig().getStringList("combat.blocked-commands").contains(cmd)) {
            e.setCancelled(true);
            send(e.getPlayer(), "blocked");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent e) {
        if (e.isGliding() && option("block-elytra") && tags.containsKey(e.getEntity().getUniqueId())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPearl(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof EnderPearl pearl) || !(pearl.getShooter() instanceof Player p)) return;
        int seconds = plugin.getConfig().getInt("combat.pearl-cooldown", 8);
        if (seconds > 0 && tags.containsKey(p.getUniqueId())) {
            plugin.getServer().getScheduler().runTask(plugin, () -> p.setCooldown(Material.ENDER_PEARL, seconds * 20));
        }
    }

    public void clear() {
        for (UUID id : new ArrayList<>(tags.keySet())) untag(plugin.getServer().getPlayer(id), id);
    }
}
