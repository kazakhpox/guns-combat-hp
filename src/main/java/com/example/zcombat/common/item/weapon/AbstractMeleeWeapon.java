package com.example.zcombat.common.item.weapon;

import com.example.zcombat.common.combat.MeleeCombat;
import com.example.zcombat.common.combat.ServerCombatState;
import com.example.zcombat.common.config.MeleeStats;
import com.example.zcombat.common.config.WeaponStats;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Melee weapon with a three phase swing: WINDUP -&gt; SWING -&gt; RECOVERY.
 * Damage is applied on the server when the swing phase starts ({@code windup_ticks} after the
 * click), using a fan of rays so a single swing can cut through a group of zombies.
 */
public abstract class AbstractMeleeWeapon extends AbstractCombatItem {
    public enum Phase {IDLE, WINDUP, SWING, RECOVERY}

    protected AbstractMeleeWeapon(Properties properties) {
        super(properties);
    }

    @Nullable
    public MeleeStats meleeStats(boolean clientSide) {
        WeaponStats s = stats(clientSide);
        return s instanceof MeleeStats m ? m : null;
    }

    public static Phase phaseAt(MeleeStats stats, long swingStart, double time) {
        if (swingStart <= 0) {
            return Phase.IDLE;
        }
        double t = time - swingStart;
        if (t < 0) {
            return Phase.IDLE;
        }
        if (t < stats.windupTicks) {
            return Phase.WINDUP;
        }
        if (t < stats.windupTicks + stats.swingTicks) {
            return Phase.SWING;
        }
        if (t < stats.totalTicks()) {
            return Phase.RECOVERY;
        }
        return Phase.IDLE;
    }

    public void serverAttack(ServerPlayer player, ItemStack stack) {
        MeleeStats stats = meleeStats(false);
        if (stats == null) {
            return;
        }
        long now = player.level().getGameTime();
        if (!ServerCombatState.get(player).isDrawn(now)) {
            return;
        }
        long start = WeaponNbt.getLong(stack, WeaponNbt.SWING_START);
        // allow buffering the next swing during the last tick of recovery (network latency)
        if (start > 0 && now - start < stats.totalTicks() - 1) {
            return;
        }
        WeaponNbt.putLong(stack, WeaponNbt.SWING_START, now);
        WeaponNbt.putBool(stack, WeaponNbt.SWING_RESOLVED, false);
        MeleeCombat.playSwingSound(player, stats);
    }

    @Override
    protected void serverTick(ItemStack stack, ServerPlayer player, boolean selected) {
        long start = WeaponNbt.getLong(stack, WeaponNbt.SWING_START);
        if (start <= 0 || WeaponNbt.getBool(stack, WeaponNbt.SWING_RESOLVED)) {
            return;
        }
        if (!selected) {
            WeaponNbt.putBool(stack, WeaponNbt.SWING_RESOLVED, true); // swing cancelled by switching
            return;
        }
        MeleeStats stats = meleeStats(false);
        if (stats == null) {
            return;
        }
        long now = player.level().getGameTime();
        if (now - start >= stats.windupTicks) {
            WeaponNbt.putBool(stack, WeaponNbt.SWING_RESOLVED, true);
            MeleeCombat.resolveSwing(player, stack, stats);
        }
    }

    @Override
    public int getEnchantmentValue() {
        return 12;
    }

    @Override
    public boolean canApplyAtEnchantingTable(ItemStack stack, Enchantment enchantment) {
        return enchantment.category == EnchantmentCategory.WEAPON || enchantment.category == EnchantmentCategory.BREAKABLE;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        MeleeStats stats = meleeStats(true);
        if (stats == null) {
            return;
        }
        tooltip.add(Component.translatable("tooltip.zcombat.damage", AbstractGunItem.fmt(stats.damage)).withStyle(ChatFormatting.DARK_GREEN));
        tooltip.add(Component.translatable("tooltip.zcombat.targets", stats.maxTargets).withStyle(ChatFormatting.DARK_GREEN));
        tooltip.add(Component.translatable("tooltip.zcombat.swing_time", String.format("%.2f", stats.totalTicks() / 20f)).withStyle(ChatFormatting.DARK_GRAY));
    }
}
