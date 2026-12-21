package com.example.akaishi.forbidden.visual.api.client.pipeline;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Render-thread-owned allocator for graph transient textures. The backend owns GPU details while
 * this class handles viewport sizing, graph alias slots, transactional resize and disposal.
 */
public final class TransientTexturePool<T extends TransientTexturePool.Target> implements AutoCloseable {
    /** Per-graph cap for simultaneously live transient color/depth surfaces. */
    public static final long MAX_POOL_BYTES = 64L * 1024L * 1024L;
    public interface Target extends AutoCloseable {
        int framebufferId();
        int textureId();
        int width();
        int height();
        VisualRenderGraph.PixelFormat format();
        void bindWrite(boolean setViewport);
        @Override void close();
    }

    @FunctionalInterface
    public interface Allocator<T extends Target> {
        T create(VisualRenderGraph.TextureDescriptor descriptor, VisualRenderGraph.TextureExtent extent);
    }

    @FunctionalInterface
    public interface RenderThreadGuard {
        void assertRenderThread();
    }

    private record SlotSpec(int slot, VisualRenderGraph.TextureDescriptor descriptor,
                            VisualRenderGraph.TextureExtent extent) { }

    private final Allocator<T> allocator;
    private final RenderThreadGuard threadGuard;
    private final AtomicInteger reloadGeneration = new AtomicInteger();
    private int appliedGeneration;
    private List<SlotSpec> layout = List.of();
    private Map<String, Integer> resourceSlots = Map.of();
    private Map<Integer, T> targets = Map.of();
    private Map<String, VisualRenderGraph.ResourceBinding> bindings = Map.of();
    private boolean closed;

    public TransientTexturePool(Allocator<T> allocator, RenderThreadGuard threadGuard) {
        this.allocator = Objects.requireNonNull(allocator, "allocator");
        this.threadGuard = Objects.requireNonNull(threadGuard, "threadGuard");
    }

    /** Ensures targets for the graph and returns immutable per-resource physical bindings. */
    public Map<String, VisualRenderGraph.ResourceBinding> prepare(
            VisualRenderGraph<?> graph, int viewportWidth, int viewportHeight) {
        threadGuard.assertRenderThread();
        if (closed) throw new IllegalStateException("Transient texture pool is closed");
        Objects.requireNonNull(graph, "graph");
        if (viewportWidth < 1 || viewportHeight < 1) {
            throw new IllegalArgumentException("Viewport dimensions must be positive");
        }

        List<SlotSpec> requested = createLayout(graph, viewportWidth, viewportHeight);
        Map<String, Integer> requestedResourceSlots = createResourceSlots(graph);
        int generation = reloadGeneration.get();
        boolean reload = generation != appliedGeneration;
        if (reload || !requested.equals(layout) || !requestedResourceSlots.equals(resourceSlots)) {
            replaceTargets(graph, requested, requestedResourceSlots);
        }
        if (reload) appliedGeneration = generation;
        return bindings;
    }

    public int allocatedTargetCount() {
        return targets.size();
    }

    /** Returns the live pooled target for a transient resource in the last prepared graph. */
    public T target(String resourceId) {
        threadGuard.assertRenderThread();
        Integer slot = resourceSlots.get(resourceId);
        if (slot == null) throw new IllegalArgumentException("No allocated transient resource " + resourceId);
        T target = targets.get(slot);
        if (target == null) throw new IllegalStateException("Transient target is unavailable for " + resourceId);
        return target;
    }

    /** May be called from a resource-reload listener. Reallocation occurs on the next render pass. */
    public void requestReload() {
        reloadGeneration.incrementAndGet();
    }

    @Override
    public void close() {
        threadGuard.assertRenderThread();
        if (closed) return;
        closed = true;
        Map<Integer, T> previous = targets;
        targets = Map.of();
        bindings = Map.of();
        layout = List.of();
        resourceSlots = Map.of();
        dispose(previous.values());
    }

    private List<SlotSpec> createLayout(VisualRenderGraph<?> graph, int width, int height) {
        Map<Integer, SlotSpec> bySlot = new LinkedHashMap<>();
        Map<String, VisualRenderGraph.Resource> resources = new LinkedHashMap<>();
        for (VisualRenderGraph.Resource resource : graph.resources()) resources.put(resource.id(), resource);
        for (VisualRenderGraph.ResourceLifetime lifetime : graph.resourceLifetimes()) {
            if (lifetime.firstPass() < 0 || lifetime.allocationSlot() < 0) continue;
            VisualRenderGraph.Resource resource = resources.get(lifetime.resourceId());
            if (resource == null || resource.kind() != VisualRenderGraph.ResourceKind.TRANSIENT
                    || resource.texture() == null) {
                throw new IllegalStateException("Missing transient texture declaration for " + lifetime.resourceId());
            }
            SlotSpec spec = new SlotSpec(lifetime.allocationSlot(), resource.texture(),
                    resource.texture().resolve(width, height));
            SlotSpec previous = bySlot.putIfAbsent(spec.slot(), spec);
            if (previous != null && (!previous.descriptor().equals(spec.descriptor())
                    || !previous.extent().equals(spec.extent()))) {
                throw new IllegalStateException("Render graph assigned incompatible resources to slot " + spec.slot());
            }
        }
        List<SlotSpec> result = List.copyOf(bySlot.values());
        long bytes = 0L;
        for (SlotSpec slot : result) {
            long bytesPerSample = slot.descriptor().samples() * switch (slot.descriptor().format()) {
                case R8 -> 1L;
                case DEPTH16 -> 2L;
                case RGBA8, DEPTH24, DEPTH32, DEPTH32F, DEPTH24_STENCIL8 -> 4L;
                case RGBA16F, DEPTH32F_STENCIL8 -> 8L;
            };
            long maxPixels = MAX_POOL_BYTES / bytesPerSample;
            if ((long) slot.extent().width() > maxPixels / slot.extent().height()) {
                throw new IllegalStateException("Transient render graph exceeds the " + MAX_POOL_BYTES
                        + " byte per-graph texture budget");
            }
            long surfaceBytes = (long) slot.extent().width() * slot.extent().height() * bytesPerSample;
            if (surfaceBytes > MAX_POOL_BYTES - bytes) {
                throw new IllegalStateException("Transient render graph exceeds the " + MAX_POOL_BYTES
                        + " byte per-graph texture budget");
            }
            bytes += surfaceBytes;
        }
        return result;
    }

    private void replaceTargets(VisualRenderGraph<?> graph, List<SlotSpec> requested,
                               Map<String, Integer> requestedResourceSlots) {
        Map<Integer, T> replacements = new LinkedHashMap<>();
        Map<String, VisualRenderGraph.ResourceBinding> nextBindings;
        try {
            for (SlotSpec slot : requested) {
                T target = Objects.requireNonNull(allocator.create(slot.descriptor(), slot.extent()),
                        "allocator returned null target for slot " + slot.slot());
                if (target.framebufferId() < 0 || target.textureId() <= 0) {
                    target.close();
                    throw new IllegalStateException("Allocator returned invalid target for slot " + slot.slot());
                }
                if (target.width() != slot.extent().width() || target.height() != slot.extent().height()
                        || target.format() != slot.descriptor().format()) {
                    target.close();
                    throw new IllegalStateException("Allocator returned an incompatible target for slot " + slot.slot());
                }
                replacements.put(slot.slot(), target);
            }
            nextBindings = createBindings(graph, requested, replacements);
        } catch (RuntimeException failure) {
            dispose(replacements.values());
            throw failure;
        }
        Map<Integer, T> previous = targets;
        targets = Collections.unmodifiableMap(replacements);
        layout = requested;
        resourceSlots = requestedResourceSlots;
        bindings = nextBindings;
        dispose(previous.values());
    }

    private Map<String, Integer> createResourceSlots(VisualRenderGraph<?> graph) {
        Map<String, Integer> result = new LinkedHashMap<>();
        for (VisualRenderGraph.ResourceLifetime lifetime : graph.resourceLifetimes()) {
            if (lifetime.firstPass() >= 0 && lifetime.allocationSlot() >= 0) {
                result.put(lifetime.resourceId(), lifetime.allocationSlot());
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private Map<String, VisualRenderGraph.ResourceBinding> createBindings(VisualRenderGraph<?> graph,
                                                                            List<SlotSpec> requested,
                                                                            Map<Integer, T> physical) {
        Map<String, VisualRenderGraph.ResourceLifetime> lifetimes = new LinkedHashMap<>();
        for (VisualRenderGraph.ResourceLifetime lifetime : graph.resourceLifetimes()) {
            lifetimes.put(lifetime.resourceId(), lifetime);
        }
        Map<String, VisualRenderGraph.Resource> declarations = new LinkedHashMap<>();
        for (VisualRenderGraph.Resource resource : graph.resources()) declarations.put(resource.id(), resource);
        Map<Integer, SlotSpec> slotSpecs = new LinkedHashMap<>();
        for (SlotSpec spec : requested) slotSpecs.put(spec.slot(), spec);
        Map<String, VisualRenderGraph.ResourceBinding> result = new LinkedHashMap<>();
        for (Map.Entry<String, VisualRenderGraph.ResourceLifetime> entry : lifetimes.entrySet()) {
            VisualRenderGraph.ResourceLifetime lifetime = entry.getValue();
            if (lifetime.firstPass() < 0 || lifetime.allocationSlot() < 0) continue;
            VisualRenderGraph.Resource resource = declarations.get(entry.getKey());
            SlotSpec spec = slotSpecs.get(lifetime.allocationSlot());
            T target = physical.get(lifetime.allocationSlot());
            if (resource == null || spec == null || target == null) {
                throw new IllegalStateException("Missing allocation for transient resource " + entry.getKey());
            }
            boolean readable = false;
            boolean writable = false;
            for (VisualRenderGraph.Access access : graph.accessesOf(resource.id())) {
                readable |= access == VisualRenderGraph.Access.READ || access == VisualRenderGraph.Access.READ_WRITE;
                writable |= access == VisualRenderGraph.Access.WRITE || access == VisualRenderGraph.Access.READ_WRITE;
            }
            result.put(resource.id(), new VisualRenderGraph.ResourceBinding(resource.id(), target.framebufferId(),
                    target.textureId(), spec.extent().width(), spec.extent().height(), resource.texture().format(),
                    false, readable, writable));
        }
        return Collections.unmodifiableMap(result);
    }

    private void dispose(Iterable<T> values) {
        RuntimeException first = null;
        for (T target : values) {
            try {
                target.close();
            } catch (RuntimeException failure) {
                if (first == null) first = failure;
                else first.addSuppressed(failure);
            }
        }
        if (first != null) throw first;
    }
}
