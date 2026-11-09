package com.sk89q.worldedit.fabric.internal;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Chunk writes must run on the server thread ({@code LevelChunk}, the light engine
 * and client synchronisation are server-only), but FAWE's queue runs on its own
 * pool. {@code FabricChunkGet.call} therefore only records the apply here and
 * returns; the task runs either before the next command or at the start of the
 * next server tick.
 *
 * <p>Both drains are budgeted. A large undo can leave thousands of chunk applies
 * pending, so they are spread over ticks instead of stalling one tick or one
 * command indefinitely.</p>
 */
public final class FabricPendingApplies {

    /** Leave most of the tick to the server; a big edit catches up over a few ticks. */
    private static final long TICK_BUDGET_NS = 8_000_000L;
    /** A command may block briefly, but must not freeze on a huge backlog. */
    private static final long COMMAND_BUDGET_NS = 20_000_000L;

    private static final Map<ServerLevel, ConcurrentLinkedQueue<Task>> PENDING = new ConcurrentHashMap<>();

    private FabricPendingApplies() {
    }

    /**
     * Registers {@code apply} and returns a one-shot task that runs it at most once,
     * whether it is run here or picked up later by the tick handler.
     */
    public static Runnable register(ServerLevel level, Runnable apply) {
        ConcurrentLinkedQueue<Task> tasks = PENDING.computeIfAbsent(level, ignored -> new ConcurrentLinkedQueue<>());
        Task task = new Task(level, tasks, apply);
        tasks.add(task);
        return task;
    }

    /** Runs pending applies for one server, within this tick's budget. */
    public static void tick(MinecraftServer server) {
        drain(server, TICK_BUDGET_NS);
    }

    /**
     * Runs pending applies for the current server thread before a command reads the
     * world, within {@link #COMMAND_BUDGET_NS}. Anything left stays queued for the
     * tick handler.
     */
    public static void drainAll() {
        drain(null, COMMAND_BUDGET_NS);
    }

    private static int drain(MinecraftServer server, long budgetNanos) {
        if (PENDING.isEmpty()) {
            return 0;
        }
        long start = System.nanoTime();
        boolean unbounded = budgetNanos == Long.MAX_VALUE;
        long deadline = unbounded ? Long.MAX_VALUE : start + budgetNanos;
        int applied = 0;
        boolean deferred = false;

        for (Map.Entry<ServerLevel, ConcurrentLinkedQueue<Task>> entry : PENDING.entrySet()) {
            ServerLevel level = entry.getKey();
            MinecraftServer owner = level.getServer();
            if (owner == null || !owner.isSameThread()) {
                continue;
            }
            if (server != null && owner != server) {
                continue;
            }
            Task task;
            while ((task = entry.getValue().poll()) != null) {
                task.run();
                applied++;
                if (!unbounded && System.nanoTime() >= deadline) {
                    deferred = true;
                    break;
                }
            }
            if (deferred) {
                break;
            }
            if (entry.getValue().isEmpty()) {
                PENDING.remove(level, entry.getValue());
            }
        }

        return applied;
    }

    private static final class Task implements Runnable {

        private final ServerLevel level;
        private final ConcurrentLinkedQueue<Task> owner;
        private final Runnable apply;
        private final AtomicBoolean done = new AtomicBoolean();

        private Task(ServerLevel level, ConcurrentLinkedQueue<Task> owner, Runnable apply) {
            this.level = level;
            this.owner = owner;
            this.apply = apply;
        }

        @Override
        public void run() {
            if (!done.compareAndSet(false, true)) {
                return;
            }
            owner.remove(this);
            if (owner.isEmpty()) {
                PENDING.remove(level, owner);
            }
            apply.run();
        }
    }
}
