package com.example.zcombat.common.network;

import com.example.zcombat.common.combat.MeleeCombat;
import com.example.zcombat.common.item.weapon.AbstractCombatItem;
import com.example.zcombat.common.item.weapon.AbstractGunItem;
import com.example.zcombat.common.item.weapon.AbstractMeleeWeapon;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client request. The client has already played the animation / sound / recoil locally;
 * the server validates everything (slot, timers, ammo) and resolves the outcome.
 */
public record C2SWeaponActionPacket(Action action, int slot, float yaw, float pitch, boolean aiming) {
    public enum Action {FIRE, RELOAD, MELEE, SHOVE}

    public static void encode(C2SWeaponActionPacket p, FriendlyByteBuf buf) {
        buf.writeEnum(p.action);
        buf.writeByte(p.slot);
        buf.writeFloat(p.yaw);
        buf.writeFloat(p.pitch);
        buf.writeBoolean(p.aiming);
    }

    public static C2SWeaponActionPacket decode(FriendlyByteBuf buf) {
        return new C2SWeaponActionPacket(buf.readEnum(Action.class), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readBoolean());
    }

    public static void handle(C2SWeaponActionPacket p, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || !player.isAlive() || player.isSpectator() || player.getInventory().selected != p.slot) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof AbstractCombatItem)) {
            return;
        }
        switch (p.action) {
            case FIRE -> {
                if (stack.getItem() instanceof AbstractGunItem gun) {
                    gun.serverFire(player, stack, p.yaw, p.pitch, p.aiming);
                }
            }
            case RELOAD -> {
                if (stack.getItem() instanceof AbstractGunItem gun) {
                    gun.serverReload(player, stack);
                }
            }
            case MELEE -> {
                if (stack.getItem() instanceof AbstractMeleeWeapon melee) {
                    melee.serverAttack(player, stack);
                }
            }
            case SHOVE -> MeleeCombat.shove(player, stack);
        }
    }
}
