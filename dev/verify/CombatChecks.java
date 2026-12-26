import com.destroystokyo.paper.event.server.ServerTickStartEvent;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import me.blockcraft.api.cosmetic.WeaponStyle;
import me.blockcraft.api.cosmetic.WeaponStyles;
import me.blockcraft.api.game.CombatStyle;
import me.blockcraft.api.game.rush.MapPool;
import me.blockcraft.api.game.rush.RushArena;
import me.blockcraft.api.game.rush.RushConfig;
import me.blockcraft.api.game.rush.RushSession;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftAbstractArrow;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

public final class CombatChecks extends JavaPlugin implements Listener {

    private AbstractArrow shot;

    @Override
    public void onEnable() {
        var server = getServer();
        CombatStyle.registerListeners(this);
        server.getPluginManager().registerEvents(this, this);
        server.getScheduler().runTask(this, () -> {
            try {
                checkKnockback();
                checkBow();
                checkRod();
                getLogger().info("COMBAT_CHECKS_PASS");
            } catch (AssertionError | RuntimeException failure) {
                getLogger().log(Level.SEVERE, "COMBAT_CHECKS_FAIL", failure);
            } finally {
                server.shutdown();
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShot(EntityShootBowEvent event) {
        if (event.getProjectile() instanceof AbstractArrow arrow) {
            shot = arrow;
        }
    }

    private void checkKnockback() {
        var config = new RushConfig(5, new RushConfig.ArenaSettings(1, 3, 0, -4), new RushConfig.Kit(64, 2));
        var dimensions = new RushConfig.Dimensions(5, 1, 3, 1, 3, 0, -4);
        var palette = new MapPool.Palette(Material.QUARTZ_BLOCK, Material.RED_CONCRETE, Material.BLUE_CONCRETE);
        var arena = new RushArena(new MapPool.ArenaMap("test", "Test", dimensions, palette));
        var attacker = player(arena.world(), "ProbeAttacker", 0);
        var victim = player(arena.world(), "ProbeVictim", 2);
        CombatStyle.LEGACY.apply(attacker.getBukkitEntity());

        try (var rush = new RushSession(this, config, arena, null, List.of(attacker.getUUID(), victim.getUUID()), null)) {
            if (attack(attacker, victim) != 0 || victim.getHealth() != 20) {
                throw new AssertionError("the countdown must prevent hits before the match starts");
            }
            rush.activate();
            checkStickSkins(attacker, victim, config.kit().knockbackLevel());
        }
    }

    private void checkStickSkins(ServerPlayer attacker, ServerPlayer victim, int knockback) {

        var stick = WeaponStyles.tag(ItemStack.of(Material.STICK));
        stick.addUnsafeEnchantment(Enchantment.KNOCKBACK, knockback);
        double flagPush = hit(attacker, victim, WeaponStyle.SWISS_FLAG.skin(stick), "Swiss flag");
        for (var style : WeaponStyle.values()) {
            var skinned = style.skin(stick);
            if (skinned.getType() != Material.STICK || skinned.getEnchantmentLevel(Enchantment.KNOCKBACK) != knockback
                    || !WeaponStyles.isStick(skinned)) {
                throw new AssertionError(style + " changed gameplay item data");
            }
            if (hit(attacker, victim, skinned, style.name()) != flagPush) {
                throw new AssertionError(style + " changed knockback");
            }
        }

        if (hit(attacker, victim, ItemStack.empty(), "fist") >= flagPush) {
            throw new AssertionError("the stick's enchantment must increase knockback");
        }
    }

    private double hit(ServerPlayer attacker, ServerPlayer victim, ItemStack weapon, String label) {
        attacker.getBukkitEntity().getInventory().setItemInMainHand(weapon);
        victim.getBukkitEntity().setNoDamageTicks(0);
        victim.setDeltaMovement(Vec3.ZERO);
        double push = attack(attacker, victim);
        getLogger().info(label + " knockback=" + push + " health=" + victim.getHealth());
        if (push <= 0 || victim.getHealth() != 20) {
            throw new AssertionError(label + " must push a player without taking health");
        }
        if (attack(attacker, victim) != 0) {
            throw new AssertionError(label + " pushed again during hit immunity");
        }
        return push;
    }

    private static double attack(ServerPlayer attacker, ServerPlayer victim) {
        var channel = (EmbeddedChannel) victim.connection.connection.channel;
        channel.outboundMessages().clear();
        attacker.attack(victim);
        return channel.outboundMessages().stream()
                .filter(ClientboundSetEntityMotionPacket.class::isInstance)
                .map(ClientboundSetEntityMotionPacket.class::cast)
                .filter(packet -> packet.id() == victim.getId())
                .mapToDouble(packet -> packet.movement().horizontalDistance())
                .sum();
    }

    private void checkBow() {
        var world = getServer().getWorlds().getFirst();
        var archer = player(world, "ProbeArcher", 0);
        var target = player(world, "ProbeTarget", 0);
        target.snapTo(0, 1, 12);
        target.level().addNewPlayer(target);
        archer.setYRot(0);
        archer.setKnownMovement(new Vec3(0.30, 0, 0));
        var inventory = archer.getBukkitEntity().getInventory();
        inventory.setItemInMainHand(ItemStack.of(Material.BOW));
        inventory.addItem(ItemStack.of(Material.ARROW, 4));
        for (var style : CombatStyle.values()) {
            style.apply(archer.getBukkitEntity());
            for (int draw : new int[]{5, 20}) {
                shot = null;
                var bow = archer.getMainHandItem();
                archer.startUsingItem(InteractionHand.MAIN_HAND);
                bow.releaseUsing(archer.level(), archer, bow.getUseDuration(archer) - draw);
                archer.stopUsingItem();
                if (shot == null || !shot.isValid()) {
                    throw new AssertionError(style + " bow must launch an arrow");
                }
                var velocity = shot.getVelocity();
                double lateral = style == CombatStyle.LEGACY ? 0 : 0.30;
                double forward = BowItem.getPowerForTime(draw) * 3;
                getLogger().info(style + " bow after " + draw + " ticks: " + velocity);
                if (Math.abs(velocity.getX() - lateral) > 0.15 || Math.abs(velocity.getZ() - forward) > 0.15) {
                    throw new AssertionError(style + " bow must launch with the expected direction and draw strength");
                }
                if (draw == 20) {
                    checkBowCollision(style, target);
                }
            }
        }
    }

    private void checkBowCollision(CombatStyle style, ServerPlayer target) {
        target.setHealth(20);
        target.getBukkitEntity().setNoDamageTicks(0);
        var arrow = ((CraftAbstractArrow) shot).getHandle();
        for (int tick = 0; tick < 8 && !arrow.isRemoved(); tick++) {
            arrow.tick();
        }
        getLogger().info(style + " bow target health at 12 blocks: " + target.getHealth());
        boolean hit = target.getHealth() < 20;
        if (hit != (style == CombatStyle.LEGACY)) {
            throw new AssertionError(style + " bow has the wrong collision outcome for a sideways-moving shooter");
        }
    }

    private void checkRod() {
        var world = getServer().getWorlds().getFirst();
        var angler = player(world, "ProbeAngler", 0);
        var target = player(world, "ProbeHookTarget", 3);
        angler.snapTo(0, 100, 0, 0, 0);
        angler.setYHeadRot(120);
        angler.level().getChunkAt(angler.blockPosition());
        angler.level().addNewPlayer(angler);
        target.snapTo(3, 100, 0);
        target.level().addNewPlayer(target);
        CombatStyle.LEGACY.apply(angler.getBukkitEntity());
        angler.getBukkitEntity().getInventory().setItemInMainHand(ItemStack.of(Material.FISHING_ROD));

        var rod = angler.getMainHandItem();
        rod.use(angler.level(), angler, InteractionHand.MAIN_HAND);
        var hook = angler.fishing;
        if (hook == null) {
            throw new AssertionError("the rod must cast a hook");
        }
        var launch = hook.getDeltaMovement();
        double firstMoveY = launch.y - hook.getDefaultGravity();
        double expectedY = hook.getY() + firstMoveY + (firstMoveY - 0.04) * 0.92;
        advanceHook(hook);
        getLogger().info("Legacy rod cast: " + launch + ", dry-flight Y error: " + (hook.getY() - expectedY));
        if (Math.abs(launch.z - 1.5) > 0.10 || Math.abs(launch.x) > 0.10 || Math.abs(hook.getY() - expectedY) > 1e-6) {
            throw new AssertionError("the legacy hook must follow 1.8 aim, speed and dry-flight gravity");
        }

        hook.setHookedEntity(target);
        if (hook.getHookedIn() != target) {
            throw new AssertionError("the hook must recognize the target before reeling");
        }
        rod.use(angler.level(), angler, InteractionHand.MAIN_HAND);
        int wear = rod.getDamageValue();
        getLogger().info("Legacy rod reel: target motion=" + target.getDeltaMovement() + ", wear=" + wear);
        if (angler.fishing != null || target.getDeltaMovement().lengthSqr() != 0 || wear != 3) {
            throw new AssertionError("the legacy rod must clear the hook without pulling the player and wear by three");
        }
        checkRodCombo(angler, target);
    }

    private void checkRodCombo(ServerPlayer angler, ServerPlayer target) {
        target.snapTo(0.43, 100, 2.4, 180, 0);
        angler.getMainHandItem().use(angler.level(), angler, InteractionHand.MAIN_HAND);
        var hook = angler.fishing;
        if (hook == null) {
            throw new AssertionError("the rod must cast again after reeling");
        }
        hook.setDeltaMovement(new Vec3(0, hook.getDefaultGravity(), 1.5));
        advanceHook(hook);
        getLogger().info("Legacy rod impact: target motion=" + target.getDeltaMovement() + ", health=" + target.getHealth());
        if (hook.getHookedIn() != target || target.getDeltaMovement().z < 0.35 || target.getHealth() < 19.99
                || target.getBukkitEntity().getNoDamageTicks() <= 10) {
            throw new AssertionError("the rod must register a grazing hit and knock back without costing a heart");
        }

        angler.getBukkitEntity().getInventory().setItem(1, ItemStack.of(Material.DIAMOND_SWORD));
        angler.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(1));
        angler.connection.handleAttack(new ServerboundAttackPacket(target.getId()));
        getLogger().info("Legacy sword after rod impact: target health=" + target.getHealth());
        if (Math.abs(target.getHealth() - 12) > 0.0001) {
            throw new AssertionError("the sword hit must land immediately after the rod");
        }
        hook.getBukkitEntity().remove();
    }

    private static void advanceHook(FishingHook hook) {
        hook.commonTick();
        hook.tick();
        new ServerTickStartEvent(1).callEvent();
        hook.commonTick();
        hook.tick();
    }

    private static ServerPlayer player(World world, String name, double x) {
        var level = ((CraftWorld) world).getHandle();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        connection.channel = new EmbeddedChannel();
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
                CommonListenerCookie.createInitial(profile, false));
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        player.snapTo(x, 1, 0);
        player.setYRot(-90);
        player.setXRot(0);
        player.setOnGround(true);
        return player;
    }
}
