package ru.example.thorhammer;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class ThorHammer extends JavaPlugin implements Listener {

    private static final String ITEM_MARKER =
            ChatColor.BLACK + "THOR_HAMMER_PLUGIN_ITEM";

    private final Map<UUID, Long> lightningCooldowns = new HashMap<>();
    private final Set<UUID> playersWithManagedHaste = new HashSet<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);

        // Пока Тор держит Молот, у него есть Спешка X.
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (!isThor(player)) {
                    continue;
                }

                if (isHoldingThorHammer(player)) {
                    player.addPotionEffect(
                            new PotionEffect(
                                    PotionEffectType.FAST_DIGGING,
                                    40,
                                    9,
                                    true,
                                    false
                            ),
                            true
                    );
                    playersWithManagedHaste.add(player.getUniqueId());
                } else if (playersWithManagedHaste.remove(player.getUniqueId())) {
                    player.removePotionEffect(PotionEffectType.FAST_DIGGING);
                }
            }
        }, 20L, 20L);

        getLogger().info("ThorHammer включён.");
    }

    @Override
    public void onDisable() {
        for (UUID uuid : playersWithManagedHaste) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                player.removePotionEffect(PotionEffectType.FAST_DIGGING);
            }
        }

        playersWithManagedHaste.clear();
        getLogger().info("ThorHammer выключен.");
    }

    private boolean isThor(Player player) {
        String configuredUuid = getConfig().getString("thor-uuid", "");

        if (configuredUuid == null || configuredUuid.trim().isEmpty()) {
            return false;
        }

        try {
            UUID thorUuid = UUID.fromString(configuredUuid.trim());
            return thorUuid.equals(player.getUniqueId());
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private boolean isThorHammer(ItemStack item) {
        if (item == null || item.getType() != Material.DIAMOND_AXE) {
            return false;
        }

        if (!item.hasItemMeta()) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();

        if (!meta.hasDisplayName()
                || !ChatColor.stripColor(meta.getDisplayName())
                    .equals("Молот Тора")) {
            return false;
        }

        return meta.hasLore()
                && meta.getLore().contains(ITEM_MARKER);
    }

    private boolean isHoldingThorHammer(Player player) {
        PlayerInventory inventory = player.getInventory();
        return isThorHammer(inventory.getItemInMainHand());
    }

    private ItemStack createThorHammer() {
        ItemStack hammer = new ItemStack(Material.DIAMOND_AXE);
        ItemMeta meta = hammer.getItemMeta();

        meta.setDisplayName(ChatColor.GOLD + "Молот Тора");

        // Метка позволяет отличить этот предмет от обычного топора
        // с таким же названием.
        meta.setLore(Collections.singletonList(ITEM_MARKER));

        // Топор не ломается.
        meta.setUnbreakable(true);
        hammer.setItemMeta(meta);

        // Уровни выше обычных ванильных, поэтому используется unsafe.
        hammer.addUnsafeEnchantment(Enchantment.DURABILITY, 100);
        hammer.addUnsafeEnchantment(Enchantment.DAMAGE_ALL, 100);
        hammer.addUnsafeEnchantment(Enchantment.FIRE_ASPECT, 10);
        hammer.addUnsafeEnchantment(Enchantment.LOOT_BONUS_BLOCKS, 6);
        hammer.addUnsafeEnchantment(Enchantment.DIG_SPEED, 10);

        return hammer;
    }

    private boolean playerHasHammer(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (isThorHammer(item)) {
                return true;
            }
        }
        return false;
    }

    private void applyThorStats(Player player) {
        if (!isThor(player)) {
            return;
        }

        AttributeInstance maxHealth =
                player.getAttribute(Attribute.GENERIC_MAX_HEALTH);

        if (maxHealth != null) {
            // 24 единицы здоровья — это 12 сердец.
            maxHealth.setBaseValue(24.0);

            if (player.getHealth() > 24.0) {
                player.setHealth(24.0);
            }
        }

        player.setAllowFlight(true);
        player.setFlySpeed(0.2f);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        applyThorStats(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Bukkit.getScheduler().runTask(this, () -> {
            applyThorStats(event.getPlayer());
        });
    }

    @EventHandler
    public void onPlayerUseHammer(PlayerInteractEvent event) {
        Player player = event.getPlayer();

        if (!isThor(player) || !isThorHammer(event.getItem())) {
            return;
        }

        Action action = event.getAction();

        if (action != Action.RIGHT_CLICK_AIR
                && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        long now = System.currentTimeMillis();
        long cooldown = lightningCooldowns.getOrDefault(
                player.getUniqueId(),
                0L
        );

        // Перезарядка — полторы секунды.
        if (now - cooldown < 1500L) {
            return;
        }

        lightningCooldowns.put(player.getUniqueId(), now);

        try {
            org.bukkit.block.Block target =
                    player.getTargetBlock((Set<Material>) null, 100);

            if (target == null || target.getType() == Material.AIR) {
                player.sendMessage(ChatColor.RED
                        + "Не вижу блок, в который можно ударить молнией.");
                return;
            }

            target.getWorld().strikeLightning(
                    target.getLocation().add(0.5, 0.5, 0.5)
            );

            event.setCancelled(true);
        } catch (IllegalArgumentException exception) {
            player.sendMessage(ChatColor.RED
                    + "Не удалось определить точку для молнии.");
        }
    }

    @EventHandler
    public void onPickupHammer(PlayerPickupItemEvent event) {
        if (isThorHammer(event.getItem().getItemStack())
                && !isThor(event.getPlayer())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED
                    + "Поднять Молот Тора может только Тор.");
        }
    }

    @EventHandler
    public void onDropHammer(PlayerDropItemEvent event) {
        if (isThorHammer(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) {
            return;
        }

        Player player = (Player) event.getWhoClicked();

        if (isThor(player)) {
            return;
        }

        if (isThorHammer(event.getCurrentItem())
                || isThorHammer(event.getCursor())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) {
            return;
        }

        Player player = (Player) event.getWhoClicked();

        if (isThor(player)) {
            return;
        }

        for (ItemStack item : event.getNewItems().values()) {
            if (isThorHammer(item)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        // Молот не выпадает из инвентаря Тора после смерти.
        if (!isThor(event.getEntity())) {
            return;
        }

        event.getDrops().removeIf(this::isThorHammer);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        String commandName = command.getName().toLowerCase();

        if (commandName.equals("thorid")) {
            if (sender instanceof Player) {
                Player player = (Player) sender;
                sender.sendMessage(ChatColor.YELLOW
                        + "Твой UUID: "
                        + ChatColor.WHITE
                        + player.getUniqueId());
            } else {
                sender.sendMessage("Эту команду должен выполнить игрок.");
            }
            return true;
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage("Эту команду может выполнить только игрок.");
            return true;
        }

        Player player = (Player) sender;

        if (!isThor(player)) {
            player.sendMessage(ChatColor.RED
                    + "Эта команда доступна только Тору.");
            return true;
        }

        if (commandName.equals("thorgive")) {
            if (playerHasHammer(player)) {
                player.sendMessage(ChatColor.YELLOW
                        + "У тебя уже есть Молот Тора.");
                return true;
            }

            player.getInventory().addItem(createThorHammer());
            player.sendMessage(ChatColor.GOLD
                    + "Ты получил Молот Тора.");
            return true;
        }

        if (commandName.equals("thorflight")) {
            player.setAllowFlight(true);

            if (player.isFlying()) {
                player.setFlying(false);
                player.sendMessage(ChatColor.YELLOW
                        + "Полёт выключен.");
            } else {
                player.setFlySpeed(0.2f);
                player.setFlying(true);
                player.sendMessage(ChatColor.GREEN
                        + "Быстрый полёт включён.");
            }
            return true;
        }

        if (commandName.equals("thorweather")) {
            if (args.length != 1) {
                player.sendMessage(ChatColor.YELLOW
                        + "Использование: /thorweather clear|rain|thunder");
                return true;
            }

            World world = player.getWorld();
            String weather = args[0].toLowerCase();

            if (weather.equals("clear")) {
                world.setStorm(false);
                world.setThundering(false);
                world.setWeatherDuration(20 * 60 * 10);
                player.sendMessage(ChatColor.GREEN + "Погода очищена.");
            } else if (weather.equals("rain")) {
                world.setStorm(true);
                world.setThundering(false);
                world.setWeatherDuration(20 * 60 * 10);
                player.sendMessage(ChatColor.GREEN + "Начался дождь.");
            } else if (weather.equals("thunder")) {
                world.setStorm(true);
                world.setThundering(true);
                world.setWeatherDuration(20 * 60 * 10);
                world.setThunderDuration(20 * 60 * 10);
                player.sendMessage(ChatColor.GREEN + "Началась гроза.");
            } else {
                player.sendMessage(ChatColor.YELLOW
                        + "Варианты: clear, rain, thunder.");
            }

            return true;
        }

        return false;
    }
}
