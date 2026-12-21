package mobbound;

import static mobbound.Rules.*;

import com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;

public final class MobBoundPlugin extends JavaPlugin implements Listener {
  final Map<UUID, Drive> players = new HashMap<>(), bodies = new HashMap<>();
  final MobRelationshipManager relationships = new MobRelationshipManager(this);
  final MobAbility attack = new NativeAttack(this), special = new Special(this);
  YamlConfiguration data, mobs, abilities, relations, messages;
  final Set<UUID> random = new HashSet<>();
  Path file;
  int tick;
  boolean initialized;

  public void onEnable() {
    if (!"26.2".equals(Bukkit.getMinecraftVersion()))
      throw new IllegalStateException("Requires Paper 26.2");
    saveDefaultConfig();
    file = getDataFolder().toPath().resolve("data.yml");
    data = new YamlConfiguration();
    try {
      if (Files.exists(file)) data.load(file.toFile());
    } catch (Exception ex) {
      throw new IllegalStateException("data.yml invalid", ex);
    }
    var timers = data.getConfigurationSection("recovery");
    if (timers != null)
      for (String key : timers.getKeys(false))
        if (timers.getLong(key) <= System.currentTimeMillis()) timers.set(key, null);
    reloadFiles();
    var commands = new Commands(this);
    for (String name : List.of("mob", "mobadmin")) {
      getCommand(name).setExecutor(commands);
      getCommand(name).setTabCompleter(commands);
    }
    Bukkit.getPluginManager().registerEvents(this, this);
    Bukkit.getPluginManager().registerEvents(new CombatHooks(this), this);
    Bukkit.getPluginManager().registerEvents(new AnimalHooks(this), this);
    initialized = true;
    Bukkit.getOnlinePlayers().forEach(this::apply);
    Bukkit.getScheduler().runTaskTimer(this, this::loop, 1, 1);
  }

  public void onDisable() {
    if (!initialized) return;
    ejectAll();
    if (file != null && data != null && getConfig().getBoolean("game.enabled")) {
      for (Player p : Bukkit.getOnlinePlayers()) applyStop(p);
    }
  }

  YamlConfiguration resource(String name) {
    File f = new File(getDataFolder(), name + ".yml");
    if (!f.exists()) saveResource(f.getName(), false);
    var y = new YamlConfiguration();
    try {
      y.load(f);
    } catch (Exception e) {
      throw new IllegalArgumentException(
          "Не удалось прочитать " + name + ".yml — " + e.getMessage(), e);
    }
    return y;
  }

  void reloadFiles() {
    var checked = resource("config");
    var nextMobs = resource("mobs");
    var nextAbilities = resource("abilities");
    var nextRelations = resource("relationships");
    Settings.validate(checked, nextMobs, nextAbilities, nextRelations);
    var en = resource("messages_en");
    var ru = resource("messages_ru");
    reloadConfig();
    mobs = nextMobs;
    abilities = nextAbilities;
    relations = nextRelations;
    messages = "en".equals(getConfig().getString("interface.language")) ? en : ru;
    mode();
    game();
    for (Drive d : List.copyOf(players.values())) {
      d.factor = factor(d.mob);
      if (d.blocks != null && !flag("abilities.enable-special-abilities")) d.blocks.cancel();
      if (!running() || !eligible(d.mob) || game() == Game.LIMITED_LIVES && lives(d.player) <= 0)
        release(d.player, "restricted");
    }
  }

  void save() {
    try {
      Path tmp = file.resolveSibling("data.tmp");
      Files.writeString(tmp, data.saveToString());
      Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  boolean flag(String key) {
    return getConfig().getBoolean(key);
  }

  boolean running() {
    return flag("game.enabled");
  }

  String msg(String key) {
    return messages.getString(key, key);
  }

  void tell(Player p, String key) {
    p.sendMessage("[MOBBOUND] " + msg(key));
  }

  String id(OfflinePlayer p) {
    return "players." + p.getUniqueId();
  }

  Role role(OfflinePlayer p) {
    return Role.valueOf(
        data.getString(
            id(p) + ".role",
            getConfig()
                .getString(
                    p.isOp() ? "roles.default-op-role" : "roles.default-player-role",
                    p.isOp() ? "HUMAN" : "MOB")));
  }

  Game game() {
    return Game.valueOf(getConfig().getString("game.default-mode", "NATURAL_POSSESSION"));
  }

  Mode mode() {
    return Mode.valueOf(getConfig().getString("possession.mode", "ALL"));
  }

  long left(OfflinePlayer p) {
    return Rules.left(data.getLong(id(p) + ".until"), System.currentTimeMillis());
  }

  long battleLeft(OfflinePlayer p) {
    return flag("possession.prevent-switch-during-combat")
        ? Rules.left(data.getLong(id(p) + ".combat"), System.currentTimeMillis())
        : 0;
  }

  long duration(OfflinePlayer p) {
    return data.getLong(
        id(p) + ".seconds", getConfig().getLong("possession.cooldown.default-seconds", 300));
  }

  int lives(Player p) {
    return data.getInt(id(p) + ".lives", getConfig().getInt("game.lives", 3));
  }

  double factor(Mob m) {
    return Math.clamp(mobs.getDouble(m.getType() + ".speed", 1), 0.05, 1);
  }

  int radius() {
    return Math.clamp(getConfig().getInt("possession.possession-radius", 48), 1, 96);
  }

  boolean eligible(Mob m) {
    String type = m.getType().name();
    if (disabled.contains(type)
        || !mobs.getBoolean(type + ".enabled", true)
        || m instanceof Boss && !flag("possession.bosses.allowed")) return false;
    return accepts(
        mode(),
        family(type, m instanceof Monster),
        flag("possession.neutral-mobs.peaceful"),
        flag("possession.neutral-mobs.hostile"),
        getConfig().getStringList("blacklist").contains(type),
        flag("possession.whitelist-bypass-category")
            && getConfig().getStringList("whitelist").contains(type));
  }

  void applyStop(Player p) {
    String k = id(p) + ".beforeGame";
    if (data.contains(id(p) + ".origin")) restore(p, false);
    if (data.contains(k) && !data.contains(id(p) + ".origin")) {
      p.setGameMode(GameMode.valueOf(data.getString(k)));
      data.set(k, null);
      save();
    }
  }

  void apply(Player p) {
    String k = id(p);
    if (!running()) {
      applyStop(p);
      return;
    }
    if (!data.contains(k + ".beforeGame")) {
      data.set(k + ".beforeGame", p.getGameMode().name());
      save();
    }
    if (role(p) == Role.HUMAN) {
      release(p, "released");
      if (data.contains(k + ".origin")) restore(p, true);
      else if (p.getGameMode() != GameMode.SURVIVAL) p.setGameMode(GameMode.SURVIVAL);
      return;
    }
    if (!data.contains(k + ".origin")) {
      data.set(k + ".origin", p.getLocation());
      data.set(k + ".previous", p.getGameMode().name());
      save();
    }
    p.leaveVehicle();
    p.setGameMode(GameMode.SPECTATOR);
    if (p.getGameMode() == GameMode.SPECTATOR && p.getSpectatorTarget() != null)
      p.setSpectatorTarget(null);
    tell(p, "welcome");
  }

  void restore(Player p, boolean human) {
    String k = id(p);
    Location loc = data.getLocation(k + ".origin");
    if (loc == null || !loc.isWorldLoaded()) loc = p.getWorld().getSpawnLocation();
    if (human
        && (!loc.getBlock().isPassable()
            || !loc.clone().add(0, 1, 0).getBlock().isPassable()
            || !loc.clone().subtract(0, 1, 0).getBlock().isSolid()
            || loc.getBlock().isLiquid())) loc = loc.getWorld().getSpawnLocation();
    if (!p.teleport(loc)) {
      tell(p, "restore");
      return;
    }
    GameMode destination =
        human ? GameMode.SURVIVAL : GameMode.valueOf(data.getString(k + ".previous", "SPECTATOR"));
    p.setGameMode(destination);
    if (p.getGameMode() == destination) {
      data.set(k + ".origin", null);
      data.set(k + ".previous", null);
      save();
    }
  }

  String denial(Player p, Mob m, boolean force) {
    if (!running()
        || role(p) != Role.MOB
        || p.getGameMode() != GameMode.SPECTATOR
        || p.isDead()
        || data.getBoolean(id(p) + ".blocked")
        || !force && !p.hasPermission("mobbound.use")) return msg("restricted");
    if (players.containsKey(p.getUniqueId()) || bodies.containsKey(m.getUniqueId()))
      return msg("busy");
    if (m instanceof Creeper c && (c.isIgnited() || c.getFuseTicks() > 0)) return msg("combat");
    if (!eligible(m)
        || !m.isValid()
        || m.isDead()
        || !m.hasAI()
        || !m.isAware()
        || m.getWorld() != p.getWorld()
        || !p.canSee(m)) return msg("restricted");
    if (players.size() >= getConfig().getInt("performance.maximum-controlled-mobs", 50))
      return msg("limit");
    if (game() == Game.LIMITED_LIVES && lives(p) <= 0) return msg("limit");
    if (!force) {
      if (battleLeft(p) > 0) return msg("combat");
      if (game() != Game.FREE_POSSESSION && flag("possession.cooldown.enabled") && left(p) > 0)
        return msg("wait") + " " + left(p) + "s";
      if (p.getLocation().distanceSquared(m.getLocation()) > radius() * radius()
          || !p.hasLineOfSight(m)) return msg("range");
    }
    return null;
  }

  boolean possess(Player p, Mob m, boolean force) {
    String reason = denial(p, m, force);
    if (reason != null) {
      p.sendMessage(reason);
      return false;
    }
    if (p.getSpectatorTarget() != null) p.setSpectatorTarget(null);
    if (p.getSpectatorTarget() != null) return false;
    Drive d = new Drive(m, p, factor(m));
    d.lock =
        (int)
                Math.clamp(
                    data.getLong("recovery." + m.getUniqueId()) - System.currentTimeMillis(),
                    0L,
                    3600000L)
            / 50;
    players.put(p.getUniqueId(), d);
    bodies.put(m.getUniqueId(), d);
    try {
      d.install();
      d.input.freezeCamera();
      p.hideEntity(this, m);
      d.input.follow(m);
      if (game() != Game.FREE_POSSESSION
          && flag("possession.cooldown.enabled")
          && duration(p) > 0) {
        long end = System.currentTimeMillis() + duration(p) * 1000;
        data.set(id(p) + ".until", Math.max(data.getLong(id(p) + ".until"), end));
        save();
      }
      random.remove(p.getUniqueId());
      tell(p, "entered");
      if (flag("performance.debug-logging"))
        getLogger().info(p.getName() + " -> " + m.getUniqueId());
      return true;
    } catch (RuntimeException | LinkageError e) {
      release(p, "released");
      throw e;
    }
  }

  boolean release(Player p, String reason) {
    Drive d = players.remove(p.getUniqueId());
    if (d == null) return false;
    bodies.remove(d.mob.getUniqueId());
    d.released = true;
    try {
      d.uninstall();
    } finally {
      try {
        d.input.close();
      } finally {
        p.showEntity(this, d.mob);
        if (p.getGameMode() == GameMode.SPECTATOR && p.getSpectatorTarget() != null)
          p.setSpectatorTarget(null);
        tell(p, reason);
        if (d.combat > System.currentTimeMillis()) {
          data.set(id(p) + ".combat", d.combat);
          save();
        }
        if (d.lock > 0) {
          data.set("recovery." + d.mob.getUniqueId(), System.currentTimeMillis() + 50L * d.lock);
          save();
        }
      }
    }
    return true;
  }

  int ejectAll() {
    int n = players.size();
    random.clear();
    for (Drive d : List.copyOf(players.values())) {
      try {
        release(d.player, "ejected");
      } catch (Exception | LinkageError e) {
        getLogger().log(Level.SEVERE, "Release", e);
      }
    }
    return n;
  }

  void death(Drive d) {
    if (players.get(d.player.getUniqueId()) != d) return;
    d.combat = 0;
    if (!release(d.player, "death")) return;
    if (game() == Game.LIMITED_LIVES) {
      data.set(id(d.player) + ".lives", Math.max(0, lives(d.player) - 1));
      save();
    }
    if (game() == Game.RANDOM_MOB) random.add(d.player.getUniqueId());
  }

  List<Mob> nearby(Player p) {
    int r = radius();
    return p.getNearbyEntities(r, r, r).stream()
        .filter(Mob.class::isInstance)
        .map(Mob.class::cast)
        .filter(
            m ->
                p.canSee(m)
                    && m.getLocation().distanceSquared(p.getLocation()) <= r * r
                    && p.hasLineOfSight(m))
        .sorted(Comparator.comparingDouble(m -> p.getLocation().distanceSquared(m.getLocation())))
        .toList();
  }

  void loop() {
    tick++;
    if (!running()) return;
    for (Drive d : List.copyOf(players.values())) {
      try {
        step(d);
      } catch (Exception | LinkageError ex) {
        getLogger().log(Level.SEVERE, "Control " + d.mob.getUniqueId(), ex);
        release(d.player, "released");
      }
    }
    if (tick % 20 != 0) return;
    for (Player p : Bukkit.getOnlinePlayers()) {
      if (role(p) != Role.MOB) continue;
      long time = left(p);
      if (time == 0 && data.contains(id(p) + ".until")) {
        data.set(id(p) + ".until", null);
        save();
        if (flag("possession.cooldown.notify-on-finish")) tell(p, "ready");
      }
      if (players.containsKey(p.getUniqueId())) continue;
      if (time > 0 && flag("interface.show-cooldown"))
        p.sendActionBar(Component.text(msg("wait") + " " + time + "s"));
      if (time == 0
          && random.contains(p.getUniqueId())
          && game() == Game.RANDOM_MOB
          && tick % 60 == 0) {
        var pool = new ArrayList<>(nearby(p));
        Collections.shuffle(pool);
        for (Mob m : pool) if (denial(p, m, false) == null && possess(p, m, false)) break;
      }
    }
  }

  void step(Drive d) {
    Mob m = d.mob;
    Player p = d.player;
    if (d.released
        || !m.isValid()
        || m.isDead()
        || !p.isOnline()
        || p.getWorld() != m.getWorld()
        || p.getGameMode() != GameMode.SPECTATOR
        || !m.hasAI()
        || !m.isAware()) {
      release(p, "released");
      return;
    }
    d.sense();
    boolean use = d.input.use.getAndSet(false), hit = d.input.attack.getAndSet(false);
    // Consume an explicit cancel before advancing the final tick of a draw.
    if (!(use && d.sequence != null && flag("abilities.enable-special-abilities")))
      AttackSequence.update(this, d);
    if (d.released) return;
    d.input.follow(m);
    if (use || hit) {
      String result = (use ? special : attack).activate(d);
      if (flag("interface.show-attack-denied-reason")) {
        p.sendActionBar(Component.text(result));
        d.message = d.sequence == null ? 25 : 5;
      }
    }
    if (!d.released && tick % 5 == 0 && d.message == 0 && flag("interface.actionbar"))
      p.sendActionBar(Component.text(status(d)));
  }

  String status(Drive d) {
    Mob m = d.mob;
    String owner =
        m instanceof Tameable t && t.getOwner() != null ? " · " + t.getOwner().getName() : "";
    return m.getType()
        + " · ♥ "
        + Math.ceil(m.getHealth())
        + "/"
        + m.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()
        + " · "
        + MobAbility.describe(m)
        + (d.blocks != null && d.blocks.active() ? " · Блок ⌛" : "")
        + " · "
        + (d.forced()
            ? msg("forced")
            : d.sequence != null
                ? d.sequence.progress(d)
                : d.action > 0 ? "▶" : d.lock > 0 ? (d.lock + 19) / 20 + "s" : "✓")
        + owner;
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void external(PlayerTeleportEvent e) {
    if (players.containsKey(e.getPlayer().getUniqueId())
        && e.getCause() != PlayerTeleportEvent.TeleportCause.SPECTATE)
      release(e.getPlayer(), "released");
  }

  @EventHandler(ignoreCancelled = true)
  public void inventory(org.bukkit.event.inventory.InventoryOpenEvent e) {
    if (players.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
  }

  @EventHandler
  public void join(PlayerJoinEvent e) {
    apply(e.getPlayer());
  }

  @EventHandler
  public void quit(PlayerQuitEvent e) {
    random.remove(e.getPlayer().getUniqueId());
    release(e.getPlayer(), "released");
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void died(EntityDeathEvent e) {
    Drive d = bodies.get(e.getEntity().getUniqueId());
    if (d != null) death(d);
  }

  @EventHandler
  public void removed(EntityRemoveEvent e) {
    Drive d = bodies.get(e.getEntity().getUniqueId());
    if (d == null) return;
    if (Rules.terminal(e.getCause())) {
      death(d);
      return;
    }
    Bukkit.getScheduler()
        .runTask(
            this,
            () -> {
              if (!d.released) release(d.player, "released");
            });
  }

  @EventHandler(ignoreCancelled = true)
  public void spectate(PlayerStartSpectatingEntityEvent e) {
    Player p = e.getPlayer();
    if (!running() || role(p) != Role.MOB || e.getNewSpectatorTarget().equals(p)) return;
    e.setCancelled(true);
    if (players.containsKey(p.getUniqueId())) return;
    if (e.getNewSpectatorTarget() instanceof Mob m)
      Bukkit.getScheduler()
          .runTask(
              this,
              () -> {
                if (p.isOnline() && !players.containsKey(p.getUniqueId())) possess(p, m, false);
              });
  }

  @EventHandler(ignoreCancelled = true)
  public void teleport(PlayerTeleportEvent e) {
    if (running()
        && role(e.getPlayer()) == Role.MOB
        && e.getCause() == PlayerTeleportEvent.TeleportCause.SPECTATE) e.setCancelled(true);
  }
}
