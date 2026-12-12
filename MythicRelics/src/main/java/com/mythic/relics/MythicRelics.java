package com.mythic.relics;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.GameMode;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

public final class MythicRelics extends JavaPlugin implements Listener, TabExecutor {

    private NamespacedKey relicKey;
    /** player -> (relic -> time when it is ready again) */
    private final Map<UUID, Map<Relic, Long>> cooldowns = new HashMap<>();

    // ------------------------------------------------------------------
    //  RELIC DEFINITIONS - add or tweak relics here
    // ------------------------------------------------------------------
    public enum Relic {
        AMETHYST("Amethyst Relic", Material.AMETHYST_SHARD, Color.fromRGB(170, 60, 255),
                TextColor.color(0xAA3CFF), 8.0, 1500,
                "Fires a violet beam that slows and marks foes.",
                (p, t) -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 2));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0));
                }),

        RUBY("Ruby Relic", Material.FIRE_CHARGE, Color.fromRGB(230, 20, 40),
                TextColor.color(0xE61428), 7.0, 1500,
                "A crimson beam that sets enemies ablaze.",
                (p, t) -> t.setFireTicks(120)),

        EMERALD("Emerald Relic", Material.EMERALD, Color.fromRGB(30, 220, 90),
                TextColor.color(0x1EDC5A), 6.0, 1500,
                "A verdant beam that poisons its target.",
                (p, t) -> t.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 120, 1))),

        SAPPHIRE("Sapphire Relic", Material.LAPIS_LAZULI, Color.fromRGB(40, 110, 255),
                TextColor.color(0x286EFF), 6.0, 1500,
                "A frost-blue beam that freezes enemies in place.",
                (p, t) -> {
                    t.setFreezeTicks(t.getMaxFreezeTicks() + 100);
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 3));
                }),

        TOPAZ("Topaz Relic", Material.GLOWSTONE_DUST, Color.fromRGB(255, 200, 30),
                TextColor.color(0xFFC81E), 5.0, 2000,
                "A golden beam that calls down a bolt of lightning.",
                (p, t) -> {
                    t.getWorld().strikeLightningEffect(t.getLocation());
                    t.damage(5.0, p);
                }),

        ROSE_QUARTZ("Rose Quartz Relic", Material.QUARTZ, Color.fromRGB(255, 130, 200),
                TextColor.color(0xFF82C8), 5.0, 1500,
                "A rosy beam that heals you when it strikes.",
                (p, t) -> {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1));
                    p.getWorld().spawnParticle(Particle.HEART, p.getLocation().add(0, 2, 0), 6, 0.4, 0.2, 0.4, 0);
                }),

        VOID("Void Relic", Material.ECHO_SHARD, Color.fromRGB(70, 0, 110),
                TextColor.color(0x46006E), 9.0, 2500,
                "A black-violet beam that withers and blinds.",
                (p, t) -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 80, 0));
                });

        final String displayName;
        final Material material;
        final Color color;
        final TextColor textColor;
        final double damage;
        final long cooldownMs;
        final String description;
        final BiConsumer<Player, LivingEntity> onHit;

        Relic(String displayName, Material material, Color color, TextColor textColor,
              double damage, long cooldownMs, String description,
              BiConsumer<Player, LivingEntity> onHit) {
            this.displayName = displayName;
            this.material = material;
            this.color = color;
            this.textColor = textColor;
            this.damage = damage;
            this.cooldownMs = cooldownMs;
            this.description = description;
            this.onHit = onHit;
        }
    }

    // ------------------------------------------------------------------
    //  LIFECYCLE
    // ------------------------------------------------------------------
    @Override
    public void onEnable() {
        relicKey = new NamespacedKey(this, "relic");
        getServer().getPluginManager().registerEvents(this, this);
        var cmd = getCommand("relic");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
        getLogger().info("MythicRelics enabled with " + Relic.values().length + " relics.");
    }

    // ------------------------------------------------------------------
    //  ITEM CREATION
    // ------------------------------------------------------------------
    public ItemStack createRelic(Relic relic) {
        ItemStack item = new ItemStack(relic.material);
        ItemMeta meta = item.getItemMeta();

        meta.displayName(Component.text(relic.displayName, relic.textColor, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));

        List<Component> lore = new ArrayList<>();
        lore.add(Component.text(relic.description, NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty());
        lore.add(Component.text("Right-click to fire a beam", relic.textColor)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Damage: " + (relic.damage / 2.0) + " hearts", NamedTextColor.DARK_GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Cooldown: " + (relic.cooldownMs / 1000.0) + "s", NamedTextColor.DARK_GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty());
        lore.add(Component.text("MYTHIC RELIC", relic.textColor, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);

        meta.setEnchantmentGlintOverride(true);
        meta.setMaxStackSize(1);
        meta.getPersistentDataContainer().set(relicKey, PersistentDataType.STRING, relic.name());

        item.setItemMeta(meta);
        return item;
    }

    private Relic getRelic(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer()
                .get(relicKey, PersistentDataType.STRING);
        if (id == null) return null;
        try {
            return Relic.valueOf(id);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    //  USING A RELIC
    // ------------------------------------------------------------------
    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Relic relic = getRelic(event.getItem());
        if (relic == null) return;

        event.setCancelled(true); // stop placing fire, etc.

        Player player = event.getPlayer();
        if (!player.hasPermission("mythicrelics.use")) return;

        long now = System.currentTimeMillis();
        Map<Relic, Long> map = cooldowns.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>());
        long readyAt = map.getOrDefault(relic, 0L);
        if (now < readyAt) {
            double left = (readyAt - now) / 1000.0;
            player.sendActionBar(Component.text(String.format(Locale.US, "%s recharging... %.1fs",
                    relic.displayName, left), NamedTextColor.RED));
            return;
        }
        map.put(relic, now + relic.cooldownMs);

        fireBeam(player, relic);
    }

    private void fireBeam(Player player, Relic relic) {
        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        double range = 40.0;

        RayTraceResult result = world.rayTrace(
                eye, dir, range, FluidCollisionMode.NEVER, true, 0.3,
                e -> e instanceof LivingEntity
                        && !e.equals(player)
                        && !(e instanceof Player p && p.getGameMode() == GameMode.SPECTATOR));

        double dist = range;
        if (result != null && result.getHitPosition() != null) {
            dist = result.getHitPosition().distance(eye.toVector());
        }

        Particle.DustOptions dust = new Particle.DustOptions(relic.color, 1.4f);
        Particle.DustOptions dustSmall = new Particle.DustOptions(relic.color, 0.8f);

        // Start slightly below the eyes so it looks like it comes from your hand
        Location start = eye.clone().add(0, -0.25, 0);
        int step = 0;
        for (double d = 0.8; d <= dist; d += 0.25, step++) {
            Location point = start.clone().add(dir.clone().multiply(d));
            world.spawnParticle(Particle.DUST, point, 2, 0.04, 0.04, 0.04, 0, dust);
            if (step % 3 == 0) {
                world.spawnParticle(Particle.DUST, point, 1, 0.2, 0.2, 0.2, 0, dustSmall);
            }
            if (step % 8 == 0) {
                world.spawnParticle(Particle.END_ROD, point, 1, 0.05, 0.05, 0.05, 0.01);
            }
        }

        // Sounds
        world.playSound(eye, Sound.ENTITY_EVOKER_CAST_SPELL, 0.8f, 1.4f);
        world.playSound(eye, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1.0f, 1.2f);

        if (result == null) return;

        Location hit = result.getHitPosition().toLocation(world);
        world.spawnParticle(Particle.DUST, hit, 40, 0.35, 0.35, 0.35, 0,
                new Particle.DustOptions(relic.color, 1.8f));
        world.spawnParticle(Particle.FLASH, hit, 1, 0, 0, 0, 0, relic.color);
        world.playSound(hit, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 1.0f, 0.8f);

        if (result.getHitEntity() instanceof LivingEntity target) {
            target.damage(relic.damage, player);
            relic.onHit.accept(player, target);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cooldowns.remove(event.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------
    //  COMMAND: /relic give <type> [player]   |   /relic list
    // ------------------------------------------------------------------
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(Component.text("Usage: /relic <give|list> [type] [player]", NamedTextColor.YELLOW));
            return true;
        }

        if (args[0].equalsIgnoreCase("list")) {
            sender.sendMessage(Component.text("Available relics:", NamedTextColor.GOLD));
            for (Relic r : Relic.values()) {
                sender.sendMessage(Component.text(" - " + r.name().toLowerCase(Locale.ROOT)
                        + " (" + r.displayName + ")", r.textColor));
            }
            return true;
        }

        if (args[0].equalsIgnoreCase("give")) {
            if (args.length < 2) {
                sender.sendMessage(Component.text("Usage: /relic give <type> [player]", NamedTextColor.RED));
                return true;
            }
            Relic relic;
            try {
                relic = Relic.valueOf(args[1].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                sender.sendMessage(Component.text("Unknown relic. Use /relic list", NamedTextColor.RED));
                return true;
            }

            Player target;
            if (args.length >= 3) {
                target = getServer().getPlayerExact(args[2]);
                if (target == null) {
                    sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED));
                    return true;
                }
            } else if (sender instanceof Player p) {
                target = p;
            } else {
                sender.sendMessage(Component.text("Specify a player from console.", NamedTextColor.RED));
                return true;
            }

            var leftover = target.getInventory().addItem(createRelic(relic));
            leftover.values().forEach(i -> target.getWorld().dropItemNaturally(target.getLocation(), i));
            sender.sendMessage(Component.text("Gave " + relic.displayName + " to " + target.getName(), relic.textColor));
            return true;
        }

        sender.sendMessage(Component.text("Usage: /relic <give|list> [type] [player]", NamedTextColor.YELLOW));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("give", "list")) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            for (Relic r : Relic.values()) {
                String n = r.name().toLowerCase(Locale.ROOT);
                if (n.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(n);
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            for (Player p : getServer().getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(p.getName());
            }
        }
        return out;
    }
}
