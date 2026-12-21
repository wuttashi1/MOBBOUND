package mobbound;

import static mobbound.Rules.*;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.*;

final class Commands implements TabExecutor {
  final MobBoundPlugin b;
  final AdminMenu menu;
  static final String ADMIN =
      "gui eject ejectall forceleave role possession mode cooldown block unblock possess list"
          + " status start stop reload debug blacklist whitelist toggle lives";
  static final String USER =
      "leave info status abilities nearby enter attack use cancel block favorite favorites busy";

  Commands(MobBoundPlugin plugin) {
    b = plugin;
    menu = new AdminMenu(this);
    Bukkit.getPluginManager().registerEvents(menu, b);
  }

  boolean admin(CommandSender s) {
    return !(s instanceof Player) && s.isOp()
        || s.isOp() && b.flag("administration.op-has-access")
        || s.hasPermission(b.getConfig().getString("administration.permission", "mobbound.admin"));
  }

  static void need(boolean ok, String msg) {
    if (!ok) throw new IllegalArgumentException(msg);
  }

  static String arg(String[] a, int i) {
    need(a.length > i, "Недостаточно аргументов. Используйте Tab");
    return a[i];
  }

  static String up(String s) {
    return s.toUpperCase(Locale.ROOT);
  }

  static Player player(CommandSender s) {
    need(s instanceof Player, "Требуется игрок");
    return (Player) s;
  }

  static OfflinePlayer find(String name) {
    OfflinePlayer p = Bukkit.getPlayerExact(name);
    if (p == null) p = Bukkit.getOfflinePlayerIfCached(name);
    if (p == null && name.length() == 36) p = Bukkit.getOfflinePlayer(UUID.fromString(name));
    need(p != null, "Игрок не найден. Для офлайн-игрока укажите UUID");
    return p;
  }

  static Player online(String name) {
    Player p = Bukkit.getPlayerExact(name);
    need(p != null, "Игрок не в сети");
    return p;
  }

  static Mob mob(String id) {
    Entity e = Bukkit.getEntity(UUID.fromString(id));
    need(e instanceof Mob, "Существо не загружено");
    return (Mob) e;
  }

  static String type(String name) {
    EntityType type = EntityType.valueOf(up(name));
    need(
        type.getEntityClass() != null && Mob.class.isAssignableFrom(type.getEntityClass()),
        "Требуется вид моба");
    return type.name();
  }

  public boolean onCommand(CommandSender s, Command command, String label, String[] args) {
    try {
      if (command.getName().equals("mob")) user(player(s), args);
      else execute(s, args);
    } catch (IllegalArgumentException ex) {
      s.sendMessage("[MOBBOUND] " + ex.getMessage());
    } catch (RuntimeException | LinkageError e) {
      b.getLogger().log(java.util.logging.Level.SEVERE, "Command", e);
      s.sendMessage("Ошибка MOBBOUND. Проверьте журнал.");
    }
    return true;
  }

  Component button(String text, String cmd) {
    return Component.text(" [" + text + "]", NamedTextColor.AQUA)
        .clickEvent(ClickEvent.runCommand("/" + cmd));
  }

  void user(Player p, String[] a) {
    need(b.running() && b.role(p) == Role.MOB, b.msg("restricted"));
    Drive d = b.players.get(p.getUniqueId());
    String cmd = a.length == 0 ? "menu" : a[0].toLowerCase(Locale.ROOT);
    switch (cmd) {
      case "menu" -> {
        p.sendMessage(
            Component.text("MOBBOUND", NamedTextColor.GOLD)
                .append(button("Рядом", "mob nearby"))
                .append(button("★", "mob favorites"))
                .append(button("Заняты", "mob busy"))
                .append(button("Статус", "mob status"))
                .append(button("Выход", "mob leave")));
        if (d != null)
          p.sendMessage(
              button("Атака", "mob attack")
                  .append(button("Способность", "mob use"))
                  .append(button("Помощь", "mob abilities"))
                  .append(button("Отмена", "mob cancel")));
      }
      case "abilities" -> {
        need(d != null, b.msg("restricted"));
        p.sendMessage(b.status(d));
        p.sendMessage(MobAbility.hint(d.mob));
        if (d.blocks != null) p.sendMessage(button("Блок", "mob block"));
        if (d.sequence != null || d.blocks != null && d.blocks.active())
          p.sendMessage(button("Отмена", "mob cancel"));
      }
      case "status", "info" ->
          p.sendMessage(
              (d == null ? "Spectator" : b.status(d))
                  + " · "
                  + b.mode()
                  + " · "
                  + b.left(p)
                  + "s · "
                  + b.duration(p)
                  + "s"
                  + (b.game() == Game.LIMITED_LIVES ? " · ♥ " + b.lives(p) : ""));
      case "block" -> {
        need(d != null && d.blocks != null, "Только для эндермена");
        need(
            !d.forced() && !d.busy() && b.flag("abilities.enable-special-abilities"),
            "Действие недоступно");
        p.sendMessage(d.blocks.request() + " · /mob cancel");
      }
      case "cancel" -> {
        need(
            d != null && (d.sequence != null || d.blocks != null && d.blocks.active()),
            "Нет подготовки для отмены");
        if (d.blocks != null) d.blocks.cancel();
        AttackSequence.cancel(d);
        p.sendMessage("Действие отменено");
      }
      case "attack", "use" -> {
        need(d != null, b.msg("restricted"));
        (cmd.equals("attack") ? d.input.attack : d.input.use).set(true);
      }
      case "enter" -> b.possess(p, mob(arg(a, 1)), false);
      case "leave" -> {
        need(d != null, b.msg("restricted"));
        need(
            (!b.flag("possession.prevent-switch-during-combat")
                    || d.combat <= System.currentTimeMillis())
                && !d.busy()
                && !d.mob.isInLava()
                && d.mob.getFireTicks() <= 0
                && d.mob.getFallDistance() < 3
                && !(d.mob instanceof Creeper c && (c.isIgnited() || c.getFuseTicks() > 0)),
            b.msg("combat"));
        b.release(p, "released");
      }
      case "favorite" -> {
        String k = b.id(p) + ".favorites", name = type(arg(a, 1));
        var list = b.data.getStringList(k);
        if (!list.remove(name)) list.add(name);
        b.data.set(k, list);
        b.save();
        p.sendMessage("★ " + list);
      }
      case "nearby", "favorites", "busy" -> {
        var favorites = b.data.getStringList(b.id(p) + ".favorites");
        var list =
            b.nearby(p).stream()
                .filter(
                    m ->
                        b.eligible(m)
                            && (cmd.equals("busy") == b.bodies.containsKey(m.getUniqueId()))
                            && (!cmd.equals("favorites") || favorites.contains(m.getType().name())))
                .toList();
        int page = a.length > 1 ? Integer.parseInt(a[1]) : 1;
        need(page >= 1 && page <= Math.max(1, (list.size() + 7) / 8), "Нет страницы");
        p.sendMessage("MOBBOUND · " + list.size() + " · " + page);
        for (Mob m : list.stream().skip(8L * (page - 1)).limit(8).toList()) {
          var line =
              Component.text(
                  m.getType()
                      + " · "
                      + Math.round(m.getLocation().distance(p.getLocation()))
                      + "m · ♥ "
                      + Math.ceil(m.getHealth())
                      + " · "
                      + MobAbility.describe(m));
          if (!cmd.equals("busy")) line = line.append(button("→", "mob enter " + m.getUniqueId()));
          p.sendMessage(
              line.append(
                  button(
                      favorites.contains(m.getType().name()) ? "★" : "☆",
                      "mob favorite " + m.getType())));
        }
        if (page * 8 < list.size()) p.sendMessage(button("Далее", "mob " + cmd + " " + (page + 1)));
      }
      default -> throw new IllegalArgumentException(USER);
    }
  }

  void config(String key, Object value) {
    b.getConfig().set(key, value);
    b.saveConfig();
  }

  void validate() {
    for (Drive d : List.copyOf(b.players.values()))
      if (!b.eligible(d.mob)) b.release(d.player, "restricted");
  }

  void execute(CommandSender s, String[] a) {
    need(admin(s), "Недостаточно прав");
    if (a.length == 0) {
      s.sendMessage("/mobadmin " + ADMIN);
      return;
    }
    if (b.flag("administration.log-admin-actions"))
      b.getLogger().info(s.getName() + " /mobadmin " + String.join(" ", a));
    String cmd = a[0].toLowerCase(Locale.ROOT);
    switch (cmd) {
      case "gui" -> {
        need(b.flag("interface.admin-gui"), "GUI отключён");
        menu.open(player(s), a);
        return;
      }
      case "start", "stop" -> {
        boolean run = cmd.equals("start");
        config("game.enabled", run);
        if (!run) b.ejectAll();
        Bukkit.getOnlinePlayers().forEach(b::apply);
      }
      case "reload" -> {
        b.reloadFiles();
        Bukkit.getOnlinePlayers().forEach(b::apply);
      }
      case "mode" -> {
        config("game.default-mode", Game.valueOf(up(arg(a, 1))).name());
        b.random.clear();
        if (b.game() == Game.LIMITED_LIVES)
          for (Drive d : List.copyOf(b.players.values()))
            if (b.lives(d.player) <= 0) b.release(d.player, "restricted");
      }
      case "debug" -> config("performance.debug-logging", !b.flag("performance.debug-logging"));
      case "toggle" -> {
        String key = arg(a, 1);
        need(
            List.of(
                    "possession.auto-eject-on-mode-change",
                    "possession.bosses.allowed",
                    "possession.whitelist-bypass-category",
                    "possession.auto-eject-on-none",
                    "possession.cooldown.enabled")
                .contains(key),
            "Недоступная настройка");
        config(key, !b.flag(key));
        if (key.contains("bosses") || key.contains("whitelist")) validate();
      }
      case "possession" -> {
        Mode mode = Mode.valueOf(up(arg(a, 1)));
        config("possession.mode", mode.name());
        if (b.flag(
            mode == Mode.NONE
                ? "possession.auto-eject-on-none"
                : "possession.auto-eject-on-mode-change")) validate();
      }
      case "role", "block", "unblock", "lives" -> {
        OfflinePlayer p = find(arg(a, 1));
        String k = b.id(p);
        if (cmd.equals("role")) {
          Role role = Role.valueOf(up(arg(a, 2)));
          b.data.set(k + ".role", role.name());
        } else if (cmd.equals("lives")) {
          int n = Integer.parseInt(arg(a, 2));
          need(n >= 0, "Минимум 0");
          b.data.set(k + ".lives", n);
        } else b.data.set(k + ".blocked", cmd.equals("block"));
        b.save();
        if (p.getPlayer() != null) {
          Player x = p.getPlayer();
          if (cmd.equals("block") || b.game() == Game.LIMITED_LIVES && b.lives(x) == 0)
            b.release(x, "restricted");
          if (cmd.equals("role")) b.apply(x);
        }
      }
      case "eject", "forceleave" ->
          need(b.release(online(arg(a, 1)), "ejected"), "Игрок не управляет мобом");
      case "ejectall" -> {
        s.sendMessage("Выселено игроков: " + b.ejectAll());
        return;
      }
      case "possess" ->
          need(b.possess(online(arg(a, 1)), mob(arg(a, 2)), true), "Вселение недоступно");
      case "cooldown" -> cooldown(s, a);
      case "blacklist", "whitelist" -> {
        var list = b.getConfig().getStringList(cmd);
        String sub = arg(a, 1);
        if (sub.equals("list")) {
          s.sendMessage(cmd + " " + list);
          return;
        }
        String name = type(a.length == 2 ? sub : arg(a, 2));
        need(a.length == 2 || sub.equals("add") || sub.equals("remove"), "add/remove/list");
        if (sub.equals("remove")) list.remove(name);
        else if (!list.contains(name)) list.add(name);
        config(cmd, list);
        validate();
      }
      case "list", "status" -> {
        int h = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
          if (b.role(p) == Role.HUMAN) h++;
          Drive d = b.players.get(p.getUniqueId());
          if (cmd.equals("list"))
            s.sendMessage(
                p.getName()
                    + " "
                    + b.role(p)
                    + " "
                    + p.getWorld().getName()
                    + " "
                    + (d == null ? p.getGameMode() : b.status(d) + " " + d.mob.getUniqueId())
                    + " · "
                    + b.left(p)
                    + "s");
        }
        s.sendMessage(
            "MOBBOUND "
                + b.running()
                + " "
                + b.game()
                + " "
                + b.mode()
                + " · "
                + b.getConfig().getLong("possession.cooldown.default-seconds")
                + "s · HUMAN "
                + h
                + " · Spectator "
                + (Bukkit.getOnlinePlayers().size() - h - b.players.size())
                + " · Mob "
                + b.players.size()
                + " · Blacklist "
                + b.getConfig().getStringList("blacklist").size());
        return;
      }
      default -> throw new IllegalArgumentException(ADMIN);
    }
    s.sendMessage("[MOBBOUND] ✓ " + String.join(" ", a));
  }

  void cooldown(CommandSender s, String[] a) {
    String key = "possession.cooldown.default-seconds";
    switch (arg(a, 1)) {
      case "info" -> s.sendMessage(b.getConfig().getLong(key) + "s");
      case "set" -> config(key, seconds(arg(a, 2)));
      case "resetall" -> {
        var section = b.data.getConfigurationSection("players");
        if (section != null)
          for (String uuid : section.getKeys(false)) section.set(uuid + ".until", null);
        b.save();
      }
      case "check", "reset", "player" -> {
        OfflinePlayer p = find(arg(a, 2));
        String k = b.id(p);
        if (a[1].equals("reset")) b.data.set(k + ".until", null);
        if (a[1].equals("player"))
          b.data.set(k + ".seconds", arg(a, 3).equals("default") ? null : seconds(a[3]));
        b.save();
        s.sendMessage("Осталось " + b.left(p) + "s · Интервал " + b.duration(p) + "s");
      }
      default -> throw new IllegalArgumentException("info/set/check/reset/resetall/player");
    }
  }

  public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
    boolean op = c.getName().equals("mobadmin");
    if (op && !admin(s)) return List.of();
    String choices = a.length == 1 ? (op ? ADMIN : USER) : "";
    if (a.length == 2)
      choices =
          switch (a[0]) {
            case "mode" ->
                "natural_possession survival_hunt limited_lives free_possession random_mob";
            case "possession" -> "peaceful hostile all none";
            case "blacklist", "whitelist" -> "add remove list";
            case "cooldown" -> "set info check reset resetall player";
            case "role", "block", "unblock", "eject", "forceleave", "possess", "lives" -> "@";
            case "favorite" -> "#";
            default -> "";
          };
    if (a.length == 3)
      choices =
          switch (a[0]) {
            case "role" -> "human mob";
            case "blacklist", "whitelist" -> "#";
            case "cooldown" -> a[1].equals("set") ? "30s 5m 1h 1d 0" : "@";
            default -> "";
          };
    if (a.length == 4 && a[0].equals("cooldown")) choices = "default 0 30s 5m 1h 1d";
    var stream =
        switch (choices) {
          case "@" -> Bukkit.getOnlinePlayers().stream().map(Player::getName);
          case "#" ->
              Arrays.stream(EntityType.values())
                  .filter(
                      t ->
                          t.getEntityClass() != null
                              && Mob.class.isAssignableFrom(t.getEntityClass()))
                  .map(Enum::name);
          default -> Arrays.stream(choices.split(" "));
        };
    return stream.filter(v -> !v.isEmpty() && up(v).startsWith(up(a[a.length - 1]))).toList();
  }
}
