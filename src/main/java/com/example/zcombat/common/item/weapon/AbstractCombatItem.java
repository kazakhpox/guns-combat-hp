package com.example.zcombat.common.item.weapon;

import com.example.zcombat.ZCombatMod;
import com.example.zcombat.common.combat.ServerCombatState;
import com.example.zcombat.common.config.WeaponStats;
import com.example.zcombat.common.config.WeaponStatsManager;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Common ancestor of every Z-Combat weapon: disables vanilla swinging/re-equip bobbing,
 * routes the per-tick server logic and exposes datapack-driven stats.
 */
public abstract class AbstractCombatItem extends Item {
    private static final UUID MOVE_SPEED_UUID = UUID.fromString("4b0f6e51-3f0a-4d6c-9a1e-6f2d3c8b7a10");

    protected AbstractCombatItem(Properties properties) {
        super(properties);
    }

    public ResourceLocation weaponId() {
        return ForgeRegistries.ITEMS.getKey(this);
    }

    /** Stats for the given logical side (server copy is authoritative). */
    @Nullable
    public WeaponStats stats(boolean clientSide) {
        return WeaponStatsManager.get(weaponId(), clientSide);
    }

    @Nullable
    public WeaponStats stats(Level level) {
        return stats(level.isClientSide);
    }

    /** Stats from whichever side has them (for side-agnostic callbacks such as attribute modifiers). */
    @Nullable
    public WeaponStats anyStats() {
        WeaponStats s = stats(false);
        return s != null ? s : stats(true);
    }

    // ---------------------------------------------------------------- vanilla behaviour overrides

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        // NBT timers / ammo change every shot: never bob the weapon down for that.
        if (newStack.getItem() instanceof AbstractCombatItem) {
            return false;
        }
        return slotChanged || !ItemStack.isSameItem(oldStack, newStack);
    }

    @Override
    public boolean onEntitySwing(ItemStack stack, LivingEntity entity) {
        return true; // block the vanilla arm swing, attacks are driven by our own state machine
    }

    @Override
    public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) {
        return true; // vanilla melee attack is replaced
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return false;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.fail(player.getItemInHand(hand));
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        WeaponStats stats = anyStats();
        if (slot == EquipmentSlot.MAINHAND && stats != null && stats.moveSpeed != 1.0f) {
            return ImmutableMultimap.of(Attributes.MOVEMENT_SPEED, new AttributeModifier(MOVE_SPEED_UUID,
                    "zcombat weapon weight", stats.moveSpeed - 1.0f, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        return super.getAttributeModifiers(slot, stack);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(ZCombatMod.clientItemExtensions());
    }

    // ---------------------------------------------------------------- ticking

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && entity instanceof ServerPlayer player) {
            if (selected) {
                WeaponStats stats = stats(false);
                ServerCombatState.get(player).onSelectedTick(player, stack, stats != null ? stats.drawTicks : 10);
            }
            serverTick(stack, player, selected);
        }
    }

    /** Called every server tick while the stack is in the player's inventory. */
    protected abstract void serverTick(ItemStack stack, ServerPlayer player, boolean selected);
}
