package mobbound;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;

final class AdminMenu implements Listener {
  final Commands commands;
  final MobBoundPlugin b;

  AdminMenu(Commands commands) {
    this.commands = commands;
    b = commands.b;
  }

  static final class Page implements InventoryHolder {
    final Inventory inventory =
        Bukkit.createInventory(this, 54, Component.text("MOBBOUND · Управление"));
    final Map<Integer, String> actions = new LinkedHashMap<>();

    public Inventory getInventory() {
      return inventory;
    }

    void add(Material icon, String title, String action) {
      int slot = actions.size();
      var item = new ItemStack(icon);
      item.editMeta(meta -> meta.displayName(Component.text(title, NamedTextColor.AQUA)));
      inventory.setItem(slot, item);
      actions.put(slot, action);
    }
  }

  void open(Player p, String[] a) {
    Page page = new Page();
    String section = a.length < 2 ? "home" : a[1];
    if (!section.equals("home")) page.add(Material.COMPASS, "Назад", "gui");
    switch (section) {
      case "home" -> {
        page.add(Material.PLAYER_HEAD, "Игроки", "gui players");
        page.add(Material.ENDER_EYE, "Вселение · " + b.mode(), "gui modes");
        page.add(Material.COMPARATOR, "Настройки", "gui settings");
        page.add(Material.BELL, "Массовые действия", "gui mass");
        page.add(Material.BOOK, "Статус", "status");
      }
      case "players", "blacklist", "whitelist" -> {
        int n = a.length > 2 ? Integer.parseInt(a[2]) : 0;
        List<String> options =
            section.equals("players")
                ? Bukkit.getOnlinePlayers().stream().map(Player::getName).sorted().toList()
                : Arrays.stream(EntityType.values())
                    .filter(
                        t ->
                            t.getEntityClass() != null
                                && Mob.class.isAssignableFrom(t.getEntityClass()))
                    .map(Enum::name)
                    .sorted()
                    .toList();
        Commands.need(n >= 0 && n <= options.size() / 36, "Страница недоступна");
        for (String name : options.stream().skip(n * 36L).limit(36).toList()) {
          if (section.equals("players")) page.add(Material.PLAYER_HEAD, name, "gui player " + name);
          else {
            boolean set = b.getConfig().getStringList(section).contains(name);
            page.add(
                set ? Material.LIME_DYE : Material.GRAY_DYE,
                name,
                section + (set ? " remove " : " add ") + name);
          }
        }
        if (n > 0) page.add(Material.ARROW, "←", "gui " + section + " " + (n - 1));
        if (options.size() > (n + 1) * 36)
          page.add(Material.ARROW, "→", "gui " + section + " " + (n + 1));
      }
      case "player" -> {
        String name = Commands.online(Commands.arg(a, 2)).getName();
        for (String action :
            List.of(
                "role " + name + " human",
                "role " + name + " mob",
                "eject " + name,
                "cooldown reset " + name,
                "cooldown check " + name,
                "block " + name,
                "unblock " + name)) page.add(Material.PAPER, action, action);
        for (String t : List.of("0", "30s", "5m", "10m", "1h", "default"))
          page.add(Material.CLOCK, name + " · " + t, "cooldown player " + name + " " + t);
      }
      case "modes" -> {
        for (var mode : Rules.Mode.values())
          page.add(
              mode == b.mode() ? Material.LIME_CONCRETE : Material.GRAY_CONCRETE,
              mode.name(),
              "gui confirm possession " + mode.name());
      }
      case "settings" -> {
        for (String t : List.of("0", "30s", "5m", "10m", "1h"))
          page.add(Material.CLOCK, "Интервал " + t, "cooldown set " + t);
        for (String key :
            List.of(
                "possession.auto-eject-on-mode-change",
                "possession.auto-eject-on-none",
                "possession.bosses.allowed",
                "possession.cooldown.enabled",
                "possession.whitelist-bypass-category"))
          page.add(b.flag(key) ? Material.LIME_DYE : Material.GRAY_DYE, key, "toggle " + key);
        page.add(Material.WRITABLE_BOOK, "Разрешения", "gui whitelist");
        page.add(Material.BARRIER, "Запреты", "gui blacklist");
        page.add(Material.CHEST, "Сохранить состояния", "gui save");
      }
      case "save" -> {
        b.save();
        b.saveConfig();
        p.sendMessage("✓ data.yml, config.yml");
        return;
      }
      case "mass" -> {
        page.add(Material.FEATHER, "Выселить всех в Spectator", "gui confirm ejectall");
        page.add(Material.CLOCK, "Сбросить все таймеры", "gui confirm cooldown resetall");
        page.add(
            Material.LEVER,
            b.running() ? "Остановить" : "Запустить",
            b.running() ? "gui confirm stop" : "gui confirm start");
      }
      case "confirm" -> {
        String cmd = String.join(" ", Arrays.copyOfRange(a, 2, a.length));
        Commands.need(
            cmd.matches(
                "ejectall|cooldown resetall|start|stop|possession (ALL|NONE|PEACEFUL|HOSTILE)"),
            "Недопустимая операция");
        page.add(Material.RED_CONCRETE, "Подтвердить " + cmd, cmd);
      }
      default -> throw new IllegalArgumentException("Нет раздела");
    }
    if (p.getGameMode() == GameMode.SPECTATOR) {
      page.actions.forEach(
          (slot, cmd) ->
              p.sendMessage(
                  page.inventory
                      .getItem(slot)
                      .getItemMeta()
                      .displayName()
                      .append(commands.button("→", "mobadmin " + cmd))));
    } else p.openInventory(page.inventory);
  }

  @EventHandler
  public void click(InventoryClickEvent e) {
    if (!(e.getView().getTopInventory().getHolder() instanceof Page page)) return;
    e.setCancelled(true);
    var action = page.actions.get(e.getRawSlot());
    if (action == null || !(e.getWhoClicked() instanceof Player p)) return;
    Bukkit.getScheduler()
        .runTask(
            b,
            () -> {
              if (!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder() != page)
                return;
              p.closeInventory();
              p.performCommand("mobadmin " + action);
            });
  }

  @EventHandler
  public void drag(InventoryDragEvent e) {
    if (e.getView().getTopInventory().getHolder() instanceof Page) e.setCancelled(true);
  }
}
