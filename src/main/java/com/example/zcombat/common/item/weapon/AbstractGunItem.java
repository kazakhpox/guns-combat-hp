package com.example.zcombat.common.item.weapon;

import com.example.zcombat.common.combat.GunCombat;
import com.example.zcombat.common.combat.ServerCombatState;
import com.example.zcombat.common.config.GunStats;
import com.example.zcombat.common.config.WeaponStats;
import com.example.zcombat.common.item.weapon.WeaponNbt.ReloadPhase;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Base firearm: ammo in NBT, magazine or round-by-round reload, hitscan shots resolved on the server.
 * Subclasses decide the trigger behaviour (auto / semi / manual action).
 */
public abstract class AbstractGunItem extends AbstractCombatItem {
    protected AbstractGunItem(Properties properties) {
        super(properties);
    }

    /** Holding the trigger keeps firing. */
    public abstract boolean isAutomatic();

    /** Pump / bolt action: a round must be chambered by a cycle after each shot. */
    public boolean isManualAction() {
        return false;
    }

    @Nullable
    public GunStats gunStats(boolean clientSide) {
        WeaponStats s = stats(clientSide);
        return s instanceof GunStats g ? g : null;
    }

    // ---------------------------------------------------------------- state accessors

    public int getAmmo(ItemStack stack) {
        return WeaponNbt.getInt(stack, WeaponNbt.AMMO);
    }

    public void setAmmo(ItemStack stack, int ammo) {
        WeaponNbt.putInt(stack, WeaponNbt.AMMO, Math.max(0, ammo));
    }

    /** Rounds available to the player (magazine + chamber). */
    public int displayAmmo(ItemStack stack) {
        return getAmmo(stack);
    }

    public ReloadPhase getReloadPhase(ItemStack stack) {
        return ReloadPhase.of(WeaponNbt.getInt(stack, WeaponNbt.RELOAD_PHASE));
    }

    public boolean isReloading(ItemStack stack) {
        return getReloadPhase(stack) != ReloadPhase.NONE;
    }

    public boolean isCycling(ItemStack stack) {
        return WeaponNbt.getLong(stack, WeaponNbt.CYCLE_END) != 0L;
    }

    protected void setPhase(ItemStack stack, ReloadPhase phase, long now, int duration) {
        WeaponNbt.putInt(stack, WeaponNbt.RELOAD_PHASE, phase.ordinal());
        WeaponNbt.putLong(stack, WeaponNbt.PHASE_START, now);
        WeaponNbt.putLong(stack, WeaponNbt.PHASE_END, now + duration);
    }

    /** Whether a shot can be fired right now (ammo / chamber). */
    public boolean hasRoundReady(ItemStack stack) {
        return getAmmo(stack) > 0;
    }

    protected void consumeRound(ItemStack stack) {
        setAmmo(stack, getAmmo(stack) - 1);
    }

    /** Hook after a successful shot (manual action guns start cycling here). */
    protected void afterShot(ServerPlayer player, ItemStack stack, GunStats stats, long now) {
    }

    // ---------------------------------------------------------------- server actions

    public void serverFire(ServerPlayer player, ItemStack stack, float yaw, float pitch, boolean aiming) {
        GunStats stats = gunStats(false);
        if (stats == null) {
            return;
        }
        long now = player.level().getGameTime();
        ServerCombatState state = ServerCombatState.get(player);
        if (!state.isDrawn(now)) {
            return;
        }
        ReloadPhase phase = getReloadPhase(stack);
        if (phase == ReloadPhase.START || phase == ReloadPhase.INSERT) {
            // Round-by-round reloads can be interrupted by pulling the trigger.
            if (hasRoundReady(stack)) {
                cancelReload(stack);
            } else {
                setPhase(stack, ReloadPhase.END, now, stats.reloadEndTicks);
                return;
            }
        } else if (phase != ReloadPhase.NONE) {
            return;
        }
        if (isCycling(stack) || !hasRoundReady(stack)) {
            return;
        }
        if (!state.tryConsumeShotCredit(stats.shotInterval())) {
            return;
        }
        consumeRound(stack);
        GunCombat.fire(player, stack, stats, yaw, pitch, aiming, state);
        afterShot(player, stack, stats, now);
    }

    public void serverReload(ServerPlayer player, ItemStack stack) {
        GunStats stats = gunStats(false);
        if (stats == null || isReloading(stack) || isCycling(stack)) {
            return;
        }
        long now = player.level().getGameTime();
        if (!ServerCombatState.get(player).isDrawn(now) || getAmmo(stack) >= stats.magazine) {
            return;
        }
        if (countAmmo(player, stats) <= 0) {
            return;
        }
        if (stats.perRoundReload) {
            setPhase(stack, ReloadPhase.START, now, stats.reloadStartTicks);
        } else {
            setPhase(stack, ReloadPhase.MAGAZINE, now, stats.reloadTicks);
        }
    }

    protected void cancelReload(ItemStack stack) {
        WeaponNbt.putInt(stack, WeaponNbt.RELOAD_PHASE, ReloadPhase.NONE.ordinal());
        WeaponNbt.putLong(stack, WeaponNbt.PHASE_END, 0L);
    }

    @Override
    protected void serverTick(ItemStack stack, ServerPlayer player, boolean selected) {
        ReloadPhase phase = getReloadPhase(stack);
        if (phase == ReloadPhase.NONE) {
            return;
        }
        if (!selected) {
            cancelReload(stack); // switching away aborts the reload
            return;
        }
        GunStats stats = gunStats(false);
        if (stats == null) {
            cancelReload(stack);
            return;
        }
        long now = player.level().getGameTime();
        if (now < WeaponNbt.getLong(stack, WeaponNbt.PHASE_END)) {
            return;
        }
        switch (phase) {
            case MAGAZINE -> {
                int needed = stats.magazine - getAmmo(stack);
                setAmmo(stack, getAmmo(stack) + takeAmmo(player, stats, needed));
                cancelReload(stack);
                onReloadFinished(player, stack, stats, now);
            }
            case START, INSERT -> {
                if (phase == ReloadPhase.INSERT) {
                    setAmmo(stack, getAmmo(stack) + takeAmmo(player, stats, 1));
                }
                if (getAmmo(stack) < stats.magazine && countAmmo(player, stats) > 0) {
                    setPhase(stack, ReloadPhase.INSERT, now, stats.reloadInsertTicks);
                } else {
                    setPhase(stack, ReloadPhase.END, now, stats.reloadEndTicks);
                }
            }
            case END -> {
                cancelReload(stack);
                onReloadFinished(player, stack, stats, now);
            }
            default -> cancelReload(stack);
        }
    }

    protected void onReloadFinished(ServerPlayer player, ItemStack stack, GunStats stats, long now) {
    }

    // ---------------------------------------------------------------- ammo in inventory

    @Nullable
    public static Item ammoItem(GunStats stats) {
        return stats.ammo != null ? ForgeRegistries.ITEMS.getValue(stats.ammo) : null;
    }

    public static int countAmmo(Player player, GunStats stats) {
        if (player.getAbilities().instabuild) {
            return Integer.MAX_VALUE;
        }
        Item ammo = ammoItem(stats);
        if (ammo == null) {
            return 0;
        }
        int total = 0;
        for (ItemStack s : player.getInventory().items) {
            if (s.is(ammo)) {
                total += s.getCount();
            }
        }
        return total * stats.ammoPerItem;
    }

    /** Removes up to {@code rounds} rounds from the inventory, returns how many were taken. */
    public static int takeAmmo(Player player, GunStats stats, int rounds) {
        if (rounds <= 0) {
            return 0;
        }
        if (player.getAbilities().instabuild) {
            return rounds;
        }
        Item ammo = ammoItem(stats);
        if (ammo == null) {
            return 0;
        }
        int itemsNeeded = Mth.positiveCeilDiv(rounds, stats.ammoPerItem);
        int taken = 0;
        for (ItemStack s : player.getInventory().items) {
            if (taken >= itemsNeeded) {
                break;
            }
            if (s.is(ammo)) {
                int t = Math.min(s.getCount(), itemsNeeded - taken);
                s.shrink(t);
                taken += t;
            }
        }
        return Math.min(rounds, taken * stats.ammoPerItem);
    }

    // ---------------------------------------------------------------- presentation

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return gunStats(true) != null;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        GunStats stats = gunStats(true);
        if (stats == null) {
            return 0;
        }
        return Math.round(13f * Mth.clamp(displayAmmo(stack) / (float) stats.magazine, 0f, 1f));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return isReloading(stack) ? 0x5AA0FF : 0xE8C547;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        GunStats stats = gunStats(true);
        if (stats == null) {
            return;
        }
        tooltip.add(Component.translatable("tooltip.zcombat.ammo", displayAmmo(stack), stats.magazine).withStyle(ChatFormatting.GOLD));
        Item ammo = ammoItem(stats);
        if (ammo != null) {
            tooltip.add(Component.translatable("tooltip.zcombat.ammo_type", ammo.getDescription()).withStyle(ChatFormatting.GRAY));
        }
        String dmg = stats.pellets > 1 ? stats.pellets + "×" + fmt(stats.damage) : fmt(stats.damage);
        tooltip.add(Component.translatable("tooltip.zcombat.damage", dmg).withStyle(ChatFormatting.DARK_GREEN));
        tooltip.add(Component.translatable("tooltip.zcombat.rpm", Math.round(stats.rpm)).withStyle(ChatFormatting.DARK_GREEN));
        tooltip.add(Component.translatable(isAutomatic() ? "tooltip.zcombat.mode.auto"
                : isManualAction() ? "tooltip.zcombat.mode.manual" : "tooltip.zcombat.mode.semi").withStyle(ChatFormatting.DARK_GRAY));
    }

    protected static String fmt(float v) {
        return v == (int) v ? Integer.toString((int) v) : String.format("%.1f", v);
    }

    /** Fire sound playback for observers (the shooter already heard it locally). */
    protected static SoundSource soundSource() {
        return SoundSource.PLAYERS;
    }
}
