package com.example.zcombat.common.combat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Transient (not saved) per-player combat state kept on the server:
 * draw timer, fire-rate limiter, accuracy bloom, measured movement speed and shove cooldown.
 */
public final class ServerCombatState {
    private static final Map<UUID, ServerCombatState> STATES = new ConcurrentHashMap<>();

    private ItemStack lastStack = ItemStack.EMPTY;
    private long lastSelectedTick = Long.MIN_VALUE;
    private long drawEnd;
    private double shotCredit = 2.0;
    private long lastCreditNanos = System.nanoTime();
    private float bloom;
    private long bloomTick;
    private Vec3 prevPos = Vec3.ZERO;
    private double speed;
    private long speedTick;
    public long shoveReadyTick;

    public static ServerCombatState get(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), u -> new ServerCombatState());
    }

    public static void remove(UUID id) {
        STATES.remove(id);
    }

    /** Called every tick for the selected combat item: detects weapon swaps and measures movement. */
    public void onSelectedTick(ServerPlayer player, ItemStack stack, int drawTicks) {
        long now = player.level().getGameTime();
        if (stack != lastStack || lastSelectedTick < now - 1) {
            drawEnd = now + drawTicks;
            shotCredit = 2.0;
            bloom = 0;
            prevPos = player.position();
        }
        lastStack = stack;
        lastSelectedTick = now;
        if (speedTick != now) {
            Vec3 pos = player.position();
            double dx = pos.x - prevPos.x, dz = pos.z - prevPos.z;
            speed = speed * 0.5 + Math.sqrt(dx * dx + dz * dz) * 0.5;
            prevPos = pos;
            speedTick = now;
        }
    }

    /** Small tolerance so that a client finishing its draw animation is not rejected by latency. */
    public boolean isDrawn(long now) {
        return now >= drawEnd - 2;
    }

    /**
     * Token bucket fire-rate limiter. Credits accrue at the weapon's fire rate; a burst of at most
     * two shots is tolerated to absorb packets that arrive bunched together.
     */
    public boolean tryConsumeShotCredit(float intervalTicks) {
        long nanos = System.nanoTime();
        double seconds = (nanos - lastCreditNanos) / 1.0e9;
        lastCreditNanos = nanos;
        shotCredit = Math.min(2.0, shotCredit + seconds / (intervalTicks / 20.0));
        if (shotCredit < 0.8) {
            return false;
        }
        shotCredit -= 1.0;
        return true;
    }

    public float currentBloom(long now, float recoveryPerTick) {
        bloom = Math.max(0f, bloom - (now - bloomTick) * recoveryPerTick);
        bloomTick = now;
        return bloom;
    }

    public void addBloom(float amount, float max) {
        bloom = Math.min(max, bloom + amount);
    }

    /** Horizontal speed in blocks per tick. */
    public double speed() {
        return speed;
    }
}
