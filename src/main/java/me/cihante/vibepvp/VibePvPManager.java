package me.cihante.vibepvp;

import com.sun.net.httpserver.HttpServer;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.zip.*;

public class VibePvPManager extends JavaPlugin implements Listener {
    private static final List<String> ANIMS = List.of("totem", "lightning", "fire", "blood", "victory");
    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("vibepvpmanager".getBytes());
    private HttpServer http;
    private volatile byte[] pack;
    private byte[] hash;
    private volatile String host;
    static final MiniMessage MM = MiniMessage.miniMessage();
    private final Map<UUID, Combo> combos = new HashMap<>();
    private final Map<UUID, Integer> streaks = new HashMap<>();
    private final Map<UUID, BukkitTask> anims = new HashMap<>();
    // Her hit'te config okumamak icin onbellek
    private Set<String> disabledWorlds;
    private Particle particle;
    private int noDamageTicks, textTicks, comboMs, particleCount;
    private boolean soundOn, textOn;
    private String hitSound, critSound, format, critFormat;
    private float volume, pitch;

    private record Combo(UUID victim, int count, long time) {}

    // Secili dilde yoksa Turkce'ye, o da yoksa bos metne duser
    String lang(String key) {
        String tr = getConfig().getString("languages.tr." + key, "");
        return getConfig().getString("languages." + getConfig().getString("language", "tr") + "." + key, tr);
    }

    private void breakCombo(UUID id) {
        Combo old = combos.remove(id);
        Player p = getServer().getPlayer(id);
        if (old == null || p == null || old.count < getConfig().getInt("combo.break-min", 2)) return;
        String sound = getConfig().getString("combo.break-sound", "minecraft:block.anvil.destroy");
        if (!sound.isEmpty()) p.playSound(p.getLocation(), sound, SoundCategory.MASTER, 1f, 1f);
    }

    private Combat combat;

    boolean isDisabled(World world) {
        return disabledWorlds.contains(world.getName());
    }

    private void loadSettings() {
        var c = getConfig();
        disabledWorlds = new HashSet<>(c.getStringList("disabled-worlds"));
        noDamageTicks = c.getInt("hit.no-damage-ticks", 20);
        textOn = c.getBoolean("text.enabled");
        format = lang("format");
        critFormat = lang("critical");
        textTicks = c.getInt("text.duration-ticks", 20);
        comboMs = c.getInt("combo.timeout-seconds", 3) * 1000;
        soundOn = c.getBoolean("sound.enabled");
        hitSound = c.getString("sound.hit", "");
        critSound = c.getString("sound.critical", "minecraft:entity.arrow.hit_player");
        volume = (float) c.getDouble("sound.volume", 1);
        pitch = (float) c.getDouble("sound.pitch", 1);
        particleCount = c.getBoolean("particle.enabled") ? c.getInt("particle.amount", 6) : 0;
        try {
            particle = Particle.valueOf(c.getString("particle.type", "CRIT").toUpperCase(Locale.ROOT));
            if (particle.getDataType() != Void.class) throw new IllegalArgumentException();
        } catch (IllegalArgumentException ex) {
            getLogger().warning("Gecersiz particle.type, CRIT kullaniliyor.");
            particle = Particle.CRIT;
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        combos.remove(id);
        streaks.remove(id);
        BukkitTask task = anims.remove(id);
        if (task != null) task.cancel();
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();
        new File(getDataFolder(), "sounds").mkdirs();
        buildPack();
        startHttp();
        findHost();
        // Suresi dolan kombolari yarim saniyede bir kontrol et
        getServer().getScheduler().runTaskTimer(this, () -> {
            long now = System.currentTimeMillis();
            for (UUID id : new ArrayList<>(combos.keySet())) {
                if (now - combos.get(id).time > comboMs) breakCombo(id);
            }
        }, 10, 10);
        getServer().getPluginManager().registerEvents(this, this);
        combat = new Combat(this);
        getServer().getPluginManager().registerEvents(combat, this);
    }

    @Override
    public void onDisable() {
        if (combat != null) combat.clear();
        if (http != null) http.stop(0);
    }

    private void buildPack() {
        pack = null;
        File[] files = new File(getDataFolder(), "sounds").listFiles((d, n) -> n.endsWith(".ogg"));
        if (files == null || files.length == 0) return;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            StringJoiner json = new StringJoiner(",", "{", "}");
            try (ZipOutputStream zip = new ZipOutputStream(out)) {
                for (File f : files) {
                    String name = f.getName().substring(0, f.getName().length() - 4);
                    if (!name.matches("[a-z0-9_-]+")) {
                        getLogger().warning("Atlandi (kucuk harf, rakam, _ - kullan): " + f.getName());
                        continue;
                    }
                    add(zip, "assets/vibepvpmanager/sounds/" + name + ".ogg", Files.readAllBytes(f.toPath()));
                    json.add("\"" + name + "\":{\"sounds\":[\"vibepvpmanager:" + name + "\"]}");
                }
                add(zip, "assets/vibepvpmanager/sounds.json", json.toString().getBytes(StandardCharsets.UTF_8));
                add(zip, "pack.mcmeta", "{\"pack\":{\"description\":\"VibePvPManager\",\"min_format\":75,\"max_format\":75}}"
                        .getBytes(StandardCharsets.UTF_8));
            }
            pack = out.toByteArray();
            hash = MessageDigest.getInstance("SHA-1").digest(pack);
        } catch (Exception e) {
            getLogger().severe("Ses paketi olusturulamadi: " + e.getMessage());
        }
    }

    private void add(ZipOutputStream zip, String path, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(data);
        zip.closeEntry();
    }

    private void startHttp() {
        try {
            http = HttpServer.create(new InetSocketAddress(getConfig().getInt("package.port")), 0);
            http.createContext("/pack.zip", ex -> {
                byte[] data = pack;
                if (data == null) {
                    ex.sendResponseHeaders(404, -1);
                } else {
                    ex.sendResponseHeaders(200, data.length);
                    ex.getResponseBody().write(data);
                }
                ex.close();
            });
            http.start();
        } catch (IOException e) {
            getLogger().severe("Paket portu acilamadi: " + e.getMessage());
        }
    }

    private void findHost() {
        host = getConfig().getString("package.host", "auto");
        if (!host.equalsIgnoreCase("auto")) return;
        host = null;
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            try (InputStream in = java.net.URI.create("https://api.ipify.org").toURL().openStream()) {
                host = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
                getLogger().info("Paket adresi: " + host + ":" + getConfig().getInt("package.port"));
                getServer().getScheduler().runTask(this, () -> getServer().getOnlinePlayers().forEach(this::sendPack));
            } catch (IOException e) {
                getLogger().warning("IP bulunamadi, config'de paket.host yaz.");
            }
        });
    }

    private void sendPack(Player p) {
        if (pack == null || host == null) return;
        String url = "http://" + host + ":" + getConfig().getInt("package.port") + "/pack.zip";
        p.addResourcePack(PACK_ID, url, hash, lang("pack-prompt"), getConfig().getBoolean("package.required"));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        sendPack(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof LivingEntity victim)) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) return;
        Entity damager = e.getDamager();
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player shooter) damager = shooter;
        if (disabledWorlds.contains(victim.getWorld().getName())) return;
        if (!(damager instanceof Player p) || p.equals(victim)) return;

        if (noDamageTicks != 20) getServer().getScheduler().runTask(this, () -> victim.setNoDamageTicks(noDamageTicks));
        String sound = e.isCritical() ? critSound : hitSound;
        if (soundOn && !sound.isEmpty()) p.playSound(p.getLocation(), sound, SoundCategory.MASTER, volume, pitch);
        if (particleCount > 0) {
            p.spawnParticle(particle, victim.getLocation().add(0, victim.getHeight() / 2, 0), particleCount, 0.3, 0.4, 0.3, 0.1);
        }
        long now = System.currentTimeMillis();
        Combo old = combos.get(p.getUniqueId());
        int count = old != null && old.victim.equals(victim.getUniqueId()) && now - old.time <= comboMs ? old.count + 1 : 1;
        if (old != null && count == 1) breakCombo(p.getUniqueId()); // hedef degisti ya da sure doldu
        combos.put(p.getUniqueId(), new Combo(victim.getUniqueId(), count, now));
        if (victim instanceof Player) breakCombo(victim.getUniqueId()); // vurulanin kombosu bozulur

        double left = Math.max(0, victim.getHealth() - e.getFinalDamage());
        if (textOn && left > 0) {
            String text = (e.isCritical() ? critFormat : format)
                    .replace("{hearts}", hearts(e.getFinalDamage()))
                    .replace("{health}", hearts(left))
                    .replace("{name}", victim.getName())
                    .replace("{combo}", String.valueOf(count));
            if (getConfig().getString("text.position", "actionbar").equalsIgnoreCase("actionbar")) {
                p.sendActionBar(MM.deserialize(text));
            } else {
                title(p, "", text, textTicks);
            }
        }
    }

    private String hearts(double damage) {
        return String.valueOf(Math.round(damage * 5) / 10.0);
    }

    private void title(Player p, String main, String sub, int ticks) {
        p.showTitle(Title.title(MM.deserialize(main), MM.deserialize(sub),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(ticks * 50L), Duration.ofMillis(150))));
    }

    @EventHandler(ignoreCancelled = true)
    public void onKnockback(EntityKnockbackEvent e) {
        if (!getConfig().getBoolean("knockback.enabled") || disabledWorlds.contains(e.getEntity().getWorld().getName())) return;
        if (e.getCause() != EntityKnockbackEvent.Cause.ENTITY_ATTACK) return;
        Vector v = e.getKnockback().clone();
        double h = getConfig().getDouble("knockback.horizontal", 1);
        v.setX(v.getX() * h);
        v.setZ(v.getZ() * h);
        v.setY(v.getY() * getConfig().getDouble("knockback.vertical", 1));
        e.setKnockback(v);
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        Player k = e.getEntity().getKiller();
        if (disabledWorlds.contains(e.getEntity().getWorld().getName())) return;
        if (e.getEntity() instanceof Player dead) {
            streaks.remove(dead.getUniqueId());
            breakCombo(dead.getUniqueId());
        }
        if (k == null || k.equals(e.getEntity())) return;
        if (e.getEntity() instanceof Player) {
            int n = streaks.merge(k.getUniqueId(), 1, Integer::sum);
            String msg = lang("streak." + n);
            if (!msg.isEmpty()) getServer().broadcast(MM.deserialize(msg.replace("{name}", k.getName())));
        }
        String killSound = getConfig().getString("kill.sound", "");
        if (!killSound.isEmpty()) k.playSound(k.getLocation(), killSound, SoundCategory.MASTER, 1f, 1f);
        String a = getConfig().getString("kill.animation");
        if (!ANIMS.contains(a)) a = ANIMS.get(ThreadLocalRandom.current().nextInt(ANIMS.size()));
        Combo last = combos.get(k.getUniqueId());
        int combo = last != null && last.victim.equals(e.getEntity().getUniqueId()) ? last.count : 1;
        String name = e.getEntity().getName();
        String streak = String.valueOf(streaks.getOrDefault(k.getUniqueId(), 0));
        combos.remove(k.getUniqueId()); // kill ile biten kombo ses cikarmaz
        animate(k, a, fill(lang("kill.title"), name, combo, streak), fill(lang("kill.subtitle"), name, combo, streak));
    }

    private String fill(String text, String name, int combo, String streak) {
        return text.replace("{name}", name).replace("{combo}", String.valueOf(combo)).replace("{streak}", streak);
    }

    private void animate(Player p, String type, String main, String sub) {
        if (type.equals("totem")) {
            p.playEffect(EntityEffect.PROTECTED_FROM_DEATH);
            title(p, main, sub, 40);
            return;
        }
        BukkitTask previous = anims.remove(p.getUniqueId());
        if (previous != null) previous.cancel();
        anims.put(p.getUniqueId(), new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || t >= 30) {
                    cancel();
                    return;
                }
                Location c = p.getLocation();
                Location front = p.getEyeLocation().add(c.getDirection().multiply(2.5));
                switch (type) {
                    case "lightning" -> {
                        if (t % 10 == 0) p.playSound(c, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 1.4f);
                        p.spawnParticle(Particle.ELECTRIC_SPARK, front, 25, 0.6, 1, 0.6, 0.2);
                        title(p, main, sub, 5);
                    }
                    case "fire" -> {
                        for (int i = 0; i < 3; i++) {
                            double ang = t * 0.4 + i * 2.1;
                            p.spawnParticle(Particle.FLAME, c.clone().add(Math.cos(ang) * 1.2, t * 0.08, Math.sin(ang) * 1.2), 3, 0, 0, 0, 0);
                        }
                        if (t == 0) p.playSound(c, Sound.ITEM_FIRECHARGE_USE, 1f, 0.8f);
                        title(p, main, sub, 5);
                    }
                    case "blood" -> {
                        p.spawnParticle(Particle.DUST, front, 20, 0.8, 0.6, 0.8, new Particle.DustOptions(Color.RED, 1.2f));
                        if (t % 10 == 0) p.playSound(c, Sound.ENTITY_WARDEN_HEARTBEAT, 1f, 1f);
                        title(p, main, sub, 5);
                    }
                    default -> {
                        title(p, main, sub, 5);
                        p.spawnParticle(Particle.FIREWORK, front, 8, 0.8, 0.8, 0.8, 0.1);
                        if (t == 0) p.playSound(c, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                    }
                }
                t += 2;
            }
        }.runTaskTimer(this, 0, 2));
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!s.isOp() || a.length != 1 || !a[0].equals("reload")) return false;
        reloadConfig();
        loadSettings();
        buildPack();
        if (http != null) http.stop(0);
        http = null;
        startHttp();
        findHost();
        getServer().getOnlinePlayers().forEach(this::sendPack);
        s.sendMessage(MM.deserialize(lang("reloaded")));
        return true;
    }
}
