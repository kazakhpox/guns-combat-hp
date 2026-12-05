package com.example.zcombat.common.item.weapon;

import com.example.zcombat.common.config.GunStats;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Pump / bolt action (Remington 870, Kar98k, AWP).
 * <p>
 * The chamber ({@code Chambered}) is tracked separately from the magazine ({@code Ammo}).
 * Firing empties the chamber and starts a cycle; when the cycle ends a round moves from the
 * magazine into the chamber. If the player switches slot mid-cycle the cycle is aborted and the
 * chamber stays empty, so when the weapon is drawn again the cycle is restarted and must finish
 * before the next shot.
 */
public class ManualActionGunItem extends AbstractGunItem {
    public ManualActionGunItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isAutomatic() {
        return false;
    }

    @Override
    public boolean isManualAction() {
        return true;
    }

    public boolean isChambered(ItemStack stack) {
        return WeaponNbt.getBool(stack, WeaponNbt.CHAMBERED);
    }

    public void setChambered(ItemStack stack, boolean value) {
        WeaponNbt.putBool(stack, WeaponNbt.CHAMBERED, value);
    }

    @Override
    public int displayAmmo(ItemStack stack) {
        return getAmmo(stack) + (isChambered(stack) ? 1 : 0);
    }

    @Override
    public boolean hasRoundReady(ItemStack stack) {
        return isChambered(stack);
    }

    @Override
    protected void consumeRound(ItemStack stack) {
        setChambered(stack, false);
    }

    @Override
    protected void afterShot(ServerPlayer player, ItemStack stack, GunStats stats, long now) {
        startCycle(stack, stats, now);
    }

    private void startCycle(ItemStack stack, GunStats stats, long now) {
        if (getAmmo(stack) > 0 && !isChambered(stack)) {
            WeaponNbt.putLong(stack, WeaponNbt.CYCLE_START, now);
            WeaponNbt.putLong(stack, WeaponNbt.CYCLE_END, now + Math.max(1, stats.cycleTicks));
        }
    }

    private void abortCycle(ItemStack stack) {
        if (isCycling(stack)) {
            WeaponNbt.putLong(stack, WeaponNbt.CYCLE_END, 0L);
        }
    }

    @Override
    protected void onReloadFinished(ServerPlayer player, ItemStack stack, GunStats stats, long now) {
        if (isChambered(stack) || getAmmo(stack) <= 0) {
            return;
        }
        if (stats.perRoundReload) {
            // the "reload_end" animation already racks the action
            setAmmo(stack, getAmmo(stack) - 1);
            setChambered(stack, true);
        } else {
            startCycle(stack, stats, now);
        }
    }

    @Override
    protected void serverTick(ItemStack stack, ServerPlayer player, boolean selected) {
        super.serverTick(stack, player, selected);
        if (!selected) {
            abortCycle(stack);
            return;
        }
        GunStats stats = gunStats(false);
        if (stats == null) {
            return;
        }
        long now = player.level().getGameTime();
        long cycleEnd = WeaponNbt.getLong(stack, WeaponNbt.CYCLE_END);
        if (cycleEnd != 0L) {
            if (now >= cycleEnd) {
                WeaponNbt.putLong(stack, WeaponNbt.CYCLE_END, 0L);
                if (!isChambered(stack) && getAmmo(stack) > 0) {
                    setAmmo(stack, getAmmo(stack) - 1);
                    setChambered(stack, true);
                }
            }
        } else if (!isChambered(stack) && getAmmo(stack) > 0 && !isReloading(stack)
                && com.example.zcombat.common.combat.ServerCombatState.get(player).isDrawn(now)) {
            // Weapon came back un-chambered (cycle was interrupted): finish the cycle first.
            startCycle(stack, stats, now);
        }
    }
}
