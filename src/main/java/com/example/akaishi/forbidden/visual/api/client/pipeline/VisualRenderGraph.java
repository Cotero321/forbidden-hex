package com.example.akaishi.forbidden.visual.api.client.pipeline;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;

/**
 * A deterministic CPU-side render-graph plan for Forbidden Hex visuals.
 *
 * <p>This class describes pass dependencies and resource hazards. It does not allocate GPU
 * resources or call Minecraft's renderer. A host backend can compile the plan into concrete
 * Forge/OpenGL work while keeping the graph contract independent of that host.</p>
 */
public final class VisualRenderGraph<C> {
    public static final String HOST_COLOR = "host_color";
    public static final String HOST_DEPTH = "host_depth";
    /** Same attachment across sequential read and write passes. Never read and write within one pass. */
    public static final String HOST_SURFACE = "host_surface";
    public static final String HOST_OUTPUT = "host_output";

    public enum ResourceKind {
        /** A resource supplied by the host adapter, such as the current scene color or depth. */
        EXTERNAL,
        /** A resource that must be produced by a pass before it is read. */
        TRANSIENT
    }

    public enum Access {
        READ,
        WRITE,
        READ_WRITE
    }

    public enum PassStatus {
        SUCCEEDED,
        FAILED,
        SKIPPED_DEPENDENCY
    }

    public enum PixelFormat {
        R8(false),
        RGBA8(false),
        RGBA16F(false),
        DEPTH16(true),
        DEPTH24(true),
        DEPTH32(true),
        DEPTH32F(true),
        DEPTH24_STENCIL8(true),
        DEPTH32F_STENCIL8(true);

        private final boolean depth;

        PixelFormat(boolean depth) { this.depth = depth; }

        public boolean depth() { return depth; }
    }

    public enum Filter {
        NEAREST,
        LINEAR
    }

    public record TextureExtent(int width, int height) {
        public TextureExtent {
            if (width < 1 || height < 1) throw new IllegalArgumentException("Texture dimensions must be positive");
        }
    }

    /** Immutable transient texture shape. The initial backend supports single-sample targets. */
    public record TextureDescriptor(PixelFormat format, int scaleNumerator, int scaleDenominator,
                                    Filter filter, int samples) {
        public TextureDescriptor {
            Objects.requireNonNull(format, "format");
            Objects.requireNonNull(filter, "filter");
            if (scaleNumerator < 1 || scaleNumerator > 8 || scaleDenominator < 1 || scaleDenominator > 8
                    || scaleNumerator > scaleDenominator * 4) {
                throw new IllegalArgumentException("Texture scale must be positive and no larger than 4x");
            }
            if (samples != 1 && samples != 2 && samples != 4 && samples != 8) {
                throw new IllegalArgumentException("Texture sample count must be 1, 2, 4, or 8");
            }
        }

        public static TextureDescriptor fullResolution(PixelFormat format, Filter filter) {
            return new TextureDescriptor(format, 1, 1, filter, 1);
        }

        public static TextureDescriptor halfResolution(PixelFormat format, Filter filter) {
            return new TextureDescriptor(format, 1, 2, filter, 1);
        }

        public TextureExtent resolve(int viewportWidth, int viewportHeight) {
            if (viewportWidth < 1 || viewportHeight < 1) {
                throw new IllegalArgumentException("Viewport dimensions must be positive");
            }
            int width = scaledDimension(viewportWidth, scaleNumerator, scaleDenominator);
            int height = scaledDimension(viewportHeight, scaleNumerator, scaleDenominator);
            return new TextureExtent(width, height);
        }

        private static int scaledDimension(int value, int numerator, int denominator) {
            long scaled = (long) value * numerator;
            return Math.toIntExact(Math.max(1L, (scaled + denominator - 1L) / denominator));
        }
    }

    public record Resource(String id, ResourceKind kind, TextureDescriptor texture) {
        public Resource {
            id = requireId(id, "resource");
            Objects.requireNonNull(kind, "kind");
            if (kind == ResourceKind.TRANSIENT && texture == null) {
                throw new IllegalArgumentException("Transient texture requires a descriptor: " + id);
            }
        }

        public Resource(String id, ResourceKind kind) {
            this(id, kind, null);
        }
    }

    public record ResourceUse(String resourceId, Access access) {
        public ResourceUse {
            resourceId = requireId(resourceId, "resource use");
            Objects.requireNonNull(access, "access");
        }

        public static ResourceUse read(String resourceId) {
            return new ResourceUse(resourceId, Access.READ);
        }

        public static ResourceUse write(String resourceId) {
            return new ResourceUse(resourceId, Access.WRITE);
        }

        public static ResourceUse readWrite(String resourceId) {
            return new ResourceUse(resourceId, Access.READ_WRITE);
        }
    }

    /** A physical view of a graph resource supplied by the render backend for one frame. */
    public record ResourceBinding(String resourceId, int framebufferId, int textureId,
                                  int width, int height, PixelFormat format,
                                  boolean external, boolean readable, boolean writable) {
        public ResourceBinding {
            resourceId = requireId(resourceId, "resource binding");
            if (framebufferId < 0 || textureId < 0 || width < 1 || height < 1) {
                throw new IllegalArgumentException("Invalid physical binding for " + resourceId);
            }
            if (!external && format == null) {
                throw new IllegalArgumentException("Transient binding requires a format: " + resourceId);
            }
            if (!readable && !writable) {
                throw new IllegalArgumentException("Resource binding must allow read or write: " + resourceId);
            }
        }

        public boolean aliases(ResourceBinding other) {
            return other != null && textureId != 0 && textureId == other.textureId;
        }
    }

    /** Per-pass view of the host context and the resources declared by that pass. */
    public record PassContext<C>(String passId, C frame, List<ResourceUse> resources,
                                 Map<String, ResourceBinding> bindings) {
        public PassContext {
            passId = requireId(passId, "pass context");
            Objects.requireNonNull(frame, "frame");
            resources = List.copyOf(resources);
            bindings = Collections.unmodifiableMap(new LinkedHashMap<>(bindings));
        }

        public PassContext(String passId, C frame, List<ResourceUse> resources) {
            this(passId, frame, resources, Map.of());
        }

        public boolean reads(String resourceId) {
            return resources.stream().anyMatch(use -> use.resourceId().equals(resourceId)
                    && (use.access() == Access.READ || use.access() == Access.READ_WRITE));
        }

        public boolean writes(String resourceId) {
            return resources.stream().anyMatch(use -> use.resourceId().equals(resourceId)
                    && (use.access() == Access.WRITE || use.access() == Access.READ_WRITE));
        }

        /** Returns a bound resource declared by this pass and validates its access capability. */
        public ResourceBinding resource(String resourceId) {
            ResourceUse use = resources.stream().filter(value -> value.resourceId().equals(resourceId))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException(
                            "Pass " + passId + " did not declare resource " + resourceId));
            ResourceBinding binding = bindings.get(resourceId);
            if (binding == null) throw new IllegalStateException("No physical binding for resource " + resourceId);
            if ((use.access() == Access.READ || use.access() == Access.READ_WRITE) && !binding.readable()) {
                throw new IllegalStateException("Pass " + passId + " reads write-only resource " + resourceId);
            }
            if ((use.access() == Access.WRITE || use.access() == Access.READ_WRITE) && !binding.writable()) {
                throw new IllegalStateException("Pass " + passId + " writes read-only resource " + resourceId);
            }
            return binding;
        }
    }

    @FunctionalInterface
    public interface PassAction<C> {
        void execute(PassContext<C> context) throws Exception;
    }

    @FunctionalInterface
    public interface PassExecutor<C> {
        void execute(PassContext<C> context, PassAction<C> action) throws Exception;
    }

    @FunctionalInterface
    public interface FailureHandler<C> {
        void onFailure(String passId, Exception failure, C context);
    }

    public record PassResult(String passId, PassStatus status, Exception failure) {
        public PassResult {
            passId = requireId(passId, "pass result");
            Objects.requireNonNull(status, "status");
            if (status == PassStatus.FAILED && failure == null) {
                throw new IllegalArgumentException("A failed pass must include its exception");
            }
            if (status != PassStatus.FAILED && failure != null) {
                throw new IllegalArgumentException("Only a failed pass may include an exception");
            }
        }
    }

    /** Inclusive pass indexes in the compiled order. Unused resources have indexes -1/-1. */
    public record ResourceLifetime(String resourceId, int firstPass, int lastPass, int allocationSlot) {
        public ResourceLifetime {
            resourceId = requireId(resourceId, "resource lifetime");
            if (firstPass < -1 || lastPass < -1 || (firstPass == -1) != (lastPass == -1)
                    || (firstPass >= 0 && lastPass < firstPass) || allocationSlot < -1
                    || (firstPass == -1 && allocationSlot != -1)) {
                throw new IllegalArgumentException("Invalid lifetime range for " + resourceId);
            }
        }
    }

    public record ExecutionReport(List<PassResult> passes) {
        public ExecutionReport {
            passes = List.copyOf(passes);
        }

        public long succeededCount() {
            return passes.stream().filter(result -> result.status() == PassStatus.SUCCEEDED).count();
        }

        public long failedCount() {
            return passes.stream().filter(result -> result.status() == PassStatus.FAILED).count();
        }

        public long skippedCount() {
            return passes.stream().filter(result -> result.status() == PassStatus.SKIPPED_DEPENDENCY).count();
        }

        public boolean succeeded() {
            return failedCount() == 0 && skippedCount() == 0;
        }
    }

    private record PassDefinition<C>(String id, List<ResourceUse> uses, PassAction<C> action,
                                     int declarationIndex) { }

    private final List<PassDefinition<C>> passes;
    private final List<Resource> resources;
    private final Map<String, List<String>> dependencies;
    private final List<ResourceLifetime> resourceLifetimes;

    private VisualRenderGraph(List<PassDefinition<C>> passes, List<Resource> resources,
                              Map<String, List<String>> dependencies,
                              List<ResourceLifetime> resourceLifetimes) {
        this.passes = List.copyOf(passes);
        this.resources = List.copyOf(resources);
        this.dependencies = Collections.unmodifiableMap(new LinkedHashMap<>(dependencies));
        this.resourceLifetimes = List.copyOf(resourceLifetimes);
    }

    public static <C> Builder<C> builder() {
        return new Builder<>();
    }

    public List<String> passOrder() {
        return passes.stream().map(PassDefinition::id).toList();
    }

    public List<Resource> resources() {
        return resources;
    }

    public List<ResourceLifetime> resourceLifetimes() {
        return resourceLifetimes;
    }

    public List<String> dependenciesOf(String passId) {
        List<String> result = dependencies.get(requireId(passId, "pass"));
        if (result == null) throw new IllegalArgumentException("Unknown pass: " + passId);
        return result;
    }

    /** Returns the merged access modes used by passes for one declared resource. */
    public List<Access> accessesOf(String resourceId) {
        requireId(resourceId, "resource");
        if (resources.stream().noneMatch(resource -> resource.id().equals(resourceId))) {
            throw new IllegalArgumentException("Unknown resource: " + resourceId);
        }
        return passes.stream().flatMap(pass -> pass.uses().stream())
                .filter(use -> use.resourceId().equals(resourceId))
                .map(ResourceUse::access).distinct().toList();
    }

    /**
     * Executes independent passes even if another pass fails. A pass is skipped only when one of
     * its declared dependencies failed or was skipped. GPU state restoration belongs to the
     * backend's pass action and failure handler.
     */
    public ExecutionReport execute(C context, FailureHandler<C> failureHandler) {
        return executeCore(context, Map.of(), (pass, action) -> action.execute(pass), failureHandler, false);
    }

    /** Executes the graph using physical resource bindings prepared by a render backend. */
    public ExecutionReport execute(C context, Map<String, ResourceBinding> bindings,
                                   FailureHandler<C> failureHandler) {
        return execute(context, bindings, (pass, action) -> action.execute(pass), failureHandler);
    }

    /** Executes each pass through a host backend that binds outputs and restores render state. */
    public ExecutionReport execute(C context, Map<String, ResourceBinding> bindings,
                                   PassExecutor<C> passExecutor, FailureHandler<C> failureHandler) {
        return executeCore(context, bindings, passExecutor, failureHandler, true);
    }

    private ExecutionReport executeCore(C context, Map<String, ResourceBinding> bindings,
                                        PassExecutor<C> passExecutor, FailureHandler<C> failureHandler,
                                        boolean requireBindings) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(bindings, "bindings");
        Objects.requireNonNull(passExecutor, "passExecutor");
        Objects.requireNonNull(failureHandler, "failureHandler");
        if (requireBindings) validateBindings(bindings);
        Map<String, PassStatus> statuses = new LinkedHashMap<>();
        List<PassResult> results = new ArrayList<>(passes.size());
        for (PassDefinition<C> pass : passes) {
            boolean blocked = dependencies.get(pass.id()).stream()
                    .anyMatch(dependency -> statuses.get(dependency) != PassStatus.SUCCEEDED);
            if (blocked) {
                statuses.put(pass.id(), PassStatus.SKIPPED_DEPENDENCY);
                results.add(new PassResult(pass.id(), PassStatus.SKIPPED_DEPENDENCY, null));
                continue;
            }
            try {
                Map<String, ResourceBinding> passBindings = new LinkedHashMap<>();
                if (requireBindings) {
                    for (ResourceUse use : pass.uses()) passBindings.put(use.resourceId(), bindings.get(use.resourceId()));
                    validateNoFeedback(pass, passBindings);
                }
                passExecutor.execute(new PassContext<>(pass.id(), context, pass.uses(), passBindings), pass.action());
                statuses.put(pass.id(), PassStatus.SUCCEEDED);
                results.add(new PassResult(pass.id(), PassStatus.SUCCEEDED, null));
            } catch (Exception failure) {
                statuses.put(pass.id(), PassStatus.FAILED);
                results.add(new PassResult(pass.id(), PassStatus.FAILED, failure));
                try {
                    failureHandler.onFailure(pass.id(), failure, context);
                } catch (RuntimeException reportingFailure) {
                    failure.addSuppressed(reportingFailure);
                }
            }
        }
        return new ExecutionReport(results);
    }

    private void validateBindings(Map<String, ResourceBinding> bindings) {
        for (Map.Entry<String, ResourceBinding> entry : bindings.entrySet()) {
            if (!entry.getKey().equals(entry.getValue().resourceId())) {
                throw new IllegalArgumentException("Binding map key does not match resource " + entry.getKey());
            }
            Resource declaration = resources.stream().filter(resource -> resource.id().equals(entry.getKey()))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException(
                            "Binding provided for undeclared resource " + entry.getKey()));
            if (entry.getValue().external() != (declaration.kind() == ResourceKind.EXTERNAL)) {
                throw new IllegalArgumentException("Binding ownership does not match resource " + entry.getKey());
            }
            if (declaration.texture() != null && entry.getValue().format() != declaration.texture().format()) {
                throw new IllegalArgumentException("Binding format does not match resource " + entry.getKey());
            }
        }
        for (PassDefinition<C> pass : passes) {
            for (ResourceUse use : pass.uses()) {
                ResourceBinding binding = bindings.get(use.resourceId());
                if (binding == null) throw new IllegalArgumentException("No physical binding for resource " + use.resourceId());
                if (use.access() == Access.READ && !binding.readable()
                        || use.access() == Access.WRITE && !binding.writable()
                        || use.access() == Access.READ_WRITE && (!binding.readable() || !binding.writable())) {
                    throw new IllegalArgumentException("Binding access does not satisfy " + use.resourceId()
                            + " in pass " + pass.id());
                }
            }
        }
        for (int i = 0; i < resourceLifetimes.size(); i++) {
            ResourceLifetime first = resourceLifetimes.get(i);
            ResourceBinding firstBinding = bindings.get(first.resourceId());
            if (firstBinding == null || first.firstPass() < 0) continue;
            for (int j = i + 1; j < resourceLifetimes.size(); j++) {
                ResourceLifetime second = resourceLifetimes.get(j);
                ResourceBinding secondBinding = bindings.get(second.resourceId());
                if (secondBinding == null || second.firstPass() < 0 || !firstBinding.aliases(secondBinding)) continue;
                boolean lifetimesOverlap = first.firstPass() <= second.lastPass()
                        && second.firstPass() <= first.lastPass();
                if (lifetimesOverlap && (hasWrite(first.resourceId()) || hasWrite(second.resourceId()))) {
                    throw new IllegalArgumentException("Aliased writable resource lifetimes overlap: "
                            + first.resourceId() + " and " + second.resourceId());
                }
            }
        }
    }

    private boolean hasWrite(String resourceId) {
        return passes.stream().flatMap(pass -> pass.uses().stream())
                .anyMatch(use -> use.resourceId().equals(resourceId)
                        && (use.access() == Access.WRITE || use.access() == Access.READ_WRITE));
    }

    private void validateNoFeedback(PassDefinition<C> pass, Map<String, ResourceBinding> bindings) {
        for (ResourceUse read : pass.uses()) {
            if (read.access() != Access.READ && read.access() != Access.READ_WRITE) continue;
            for (ResourceUse write : pass.uses()) {
                if (write.access() != Access.WRITE && write.access() != Access.READ_WRITE) continue;
                if (read.resourceId().equals(write.resourceId())) {
                    throw new IllegalStateException("Pass " + pass.id() + " cannot sample and write resource "
                            + read.resourceId() + " in one pass");
                }
                var source = bindings.get(read.resourceId());
                var destination = bindings.get(write.resourceId());
                if (source.aliases(destination) || (source.framebufferId() > 0
                        && source.framebufferId() == destination.framebufferId())) {
                    throw new IllegalStateException("Pass " + pass.id() + " has a texture feedback loop between "
                            + read.resourceId() + " and " + write.resourceId());
                }
            }
        }
    }

    public static final class Builder<C> {
        private final Map<String, Resource> resources = new LinkedHashMap<>();
        private final Map<String, PassDefinition<C>> passes = new LinkedHashMap<>();
        private final Map<String, LinkedHashSet<String>> explicitDependencies = new LinkedHashMap<>();

        private Builder() { }

        public Builder<C> resource(String id, ResourceKind kind) {
            Resource resource = new Resource(id, kind);
            if (resources.putIfAbsent(resource.id(), resource) != null) {
                throw new IllegalArgumentException("Duplicate resource: " + resource.id());
            }
            return this;
        }

        public Builder<C> texture(String id, ResourceKind kind, TextureDescriptor descriptor) {
            Resource resource = new Resource(id, kind, Objects.requireNonNull(descriptor, "descriptor"));
            if (resources.putIfAbsent(resource.id(), resource) != null) {
                throw new IllegalArgumentException("Duplicate resource: " + resource.id());
            }
            return this;
        }

        public Builder<C> pass(String id, PassAction<C> action, ResourceUse... uses) {
            String checkedId = requireId(id, "pass");
            Objects.requireNonNull(action, "action");
            Objects.requireNonNull(uses, "uses");
            List<ResourceUse> checkedUses = new ArrayList<>(uses.length);
            for (ResourceUse use : uses) checkedUses.add(Objects.requireNonNull(use, "resource use"));
            PassDefinition<C> pass = new PassDefinition<>(checkedId, List.copyOf(checkedUses), action, passes.size());
            if (passes.putIfAbsent(checkedId, pass) != null) {
                throw new IllegalArgumentException("Duplicate pass: " + checkedId);
            }
            explicitDependencies.put(checkedId, new LinkedHashSet<>());
            return this;
        }

        /** Adds an explicit ordering dependency, in addition to resource hazards. */
        public Builder<C> dependsOn(String passId, String dependencyId) {
            String pass = requireId(passId, "pass dependency target");
            String dependency = requireId(dependencyId, "pass dependency");
            LinkedHashSet<String> declared = explicitDependencies.get(pass);
            if (declared == null) throw new IllegalArgumentException("Unknown pass: " + pass);
            if (pass.equals(dependency)) throw new IllegalArgumentException("A pass cannot depend on itself: " + pass);
            declared.add(dependency);
            return this;
        }

        public VisualRenderGraph<C> compile() {
            if (passes.isEmpty()) throw new IllegalStateException("A render graph must contain at least one pass");
            Map<String, Integer> declarationIndexes = new LinkedHashMap<>();
            List<PassDefinition<C>> declaredPasses = new ArrayList<>(passes.values());
            for (PassDefinition<C> pass : declaredPasses) declarationIndexes.put(pass.id(), pass.declarationIndex());

            Map<String, LinkedHashSet<String>> predecessors = new LinkedHashMap<>();
            for (PassDefinition<C> pass : declaredPasses) predecessors.put(pass.id(), new LinkedHashSet<>());
            for (Map.Entry<String, LinkedHashSet<String>> entry : explicitDependencies.entrySet()) {
                for (String dependency : entry.getValue()) {
                    if (!passes.containsKey(dependency)) {
                        throw new IllegalStateException("Pass " + entry.getKey() + " depends on unknown pass " + dependency);
                    }
                    predecessors.get(entry.getKey()).add(dependency);
                }
            }

            Map<String, String> lastWriter = new LinkedHashMap<>();
            Map<String, LinkedHashSet<String>> readersSinceWrite = new LinkedHashMap<>();
            for (Resource resource : resources.values()) readersSinceWrite.put(resource.id(), new LinkedHashSet<>());
            for (PassDefinition<C> pass : declaredPasses) {
                Map<String, Access> mergedUses = mergeUses(pass);
                for (Map.Entry<String, Access> use : mergedUses.entrySet()) {
                    String resourceId = use.getKey();
                    Resource resource = resources.get(resourceId);
                    if (resource == null) {
                        throw new IllegalStateException("Pass " + pass.id() + " uses undeclared resource " + resourceId);
                    }
                    String writer = lastWriter.get(resourceId);
                    LinkedHashSet<String> readers = readersSinceWrite.get(resourceId);
                    Access access = use.getValue();
                    boolean reads = access == Access.READ || access == Access.READ_WRITE;
                    boolean writes = access == Access.WRITE || access == Access.READ_WRITE;

                    if (reads && writer == null && resource.kind() == ResourceKind.TRANSIENT) {
                        throw new IllegalStateException("Pass " + pass.id() + " reads transient resource "
                                + resourceId + " before any pass writes it");
                    }
                    if (writer != null) predecessors.get(pass.id()).add(writer);
                    if (writes) {
                        predecessors.get(pass.id()).addAll(readers);
                        readers.clear();
                        lastWriter.put(resourceId, pass.id());
                    } else if (reads) {
                        readers.add(pass.id());
                    }
                }
            }
            for (Map.Entry<String, LinkedHashSet<String>> entry : predecessors.entrySet()) {
                entry.getValue().remove(entry.getKey());
            }

            List<PassDefinition<C>> orderedPasses = topologicalOrder(declaredPasses, predecessors, declarationIndexes);
            Map<String, List<String>> orderedDependencies = new LinkedHashMap<>();
            for (PassDefinition<C> pass : orderedPasses) {
                List<String> ordered = predecessors.get(pass.id()).stream()
                        .sorted(Comparator.comparingInt(declarationIndexes::get)).toList();
                orderedDependencies.put(pass.id(), ordered);
            }
            List<ResourceLifetime> lifetimes = calculateLifetimes(orderedPasses, resources.values());
            return new VisualRenderGraph<>(orderedPasses, new ArrayList<>(resources.values()),
                    orderedDependencies, lifetimes);
        }

        private Map<String, Access> mergeUses(PassDefinition<C> pass) {
            Map<String, Access> merged = new LinkedHashMap<>();
            for (ResourceUse use : pass.uses()) {
                Access previous = merged.get(use.resourceId());
                if (previous == null) {
                    merged.put(use.resourceId(), use.access());
                } else if (previous != use.access()) {
                    merged.put(use.resourceId(), Access.READ_WRITE);
                }
            }
            return merged;
        }

        private List<PassDefinition<C>> topologicalOrder(List<PassDefinition<C>> declaredPasses,
                                                          Map<String, LinkedHashSet<String>> predecessors,
                                                          Map<String, Integer> declarationIndexes) {
            Map<String, List<String>> successors = new LinkedHashMap<>();
            Map<String, Integer> indegree = new LinkedHashMap<>();
            for (PassDefinition<C> pass : declaredPasses) {
                successors.put(pass.id(), new ArrayList<>());
                indegree.put(pass.id(), predecessors.get(pass.id()).size());
            }
            for (Map.Entry<String, LinkedHashSet<String>> entry : predecessors.entrySet()) {
                for (String dependency : entry.getValue()) successors.get(dependency).add(entry.getKey());
            }
            PriorityQueue<String> ready = new PriorityQueue<>(Comparator.comparingInt(declarationIndexes::get));
            indegree.forEach((id, degree) -> { if (degree == 0) ready.add(id); });
            List<PassDefinition<C>> result = new ArrayList<>(declaredPasses.size());
            while (!ready.isEmpty()) {
                String id = ready.remove();
                result.add(passes.get(id));
                for (String successor : successors.get(id)) {
                    int next = indegree.compute(successor, (ignored, degree) -> degree - 1);
                    if (next == 0) ready.add(successor);
                }
            }
            if (result.size() != declaredPasses.size()) {
                List<String> cycle = indegree.entrySet().stream().filter(entry -> entry.getValue() > 0)
                        .map(Map.Entry::getKey).toList();
                throw new IllegalStateException("Render graph contains a dependency cycle involving " + cycle);
            }
            return result;
        }

        private List<ResourceLifetime> calculateLifetimes(List<PassDefinition<C>> orderedPasses,
                                                           Iterable<Resource> declaredResources) {
            Map<String, int[]> ranges = new LinkedHashMap<>();
            Map<String, Resource> resourceById = new LinkedHashMap<>();
            for (Resource resource : declaredResources) {
                ranges.put(resource.id(), new int[] {-1, -1});
                resourceById.put(resource.id(), resource);
            }
            for (int passIndex = 0; passIndex < orderedPasses.size(); passIndex++) {
                for (ResourceUse use : orderedPasses.get(passIndex).uses()) {
                    int[] range = ranges.get(use.resourceId());
                    if (range[0] == -1) range[0] = passIndex;
                    range[1] = passIndex;
                }
            }

            List<String> transients = ranges.entrySet().stream()
                    .filter(entry -> entry.getValue()[0] >= 0)
                    .map(Map.Entry::getKey)
                    .filter(id -> resourceById.get(id).kind() == ResourceKind.TRANSIENT)
                    .sorted(Comparator.<String>comparingInt(id -> ranges.get(id)[0]).thenComparing(id -> id))
                    .toList();
            Map<String, Integer> slots = new LinkedHashMap<>();
            List<TextureSlot> allocatedSlots = new ArrayList<>();
            for (String id : transients) {
                Resource resource = resourceById.get(id);
                int first = ranges.get(id)[0];
                int reusable = -1;
                for (int slotIndex = 0; slotIndex < allocatedSlots.size(); slotIndex++) {
                    TextureSlot slot = allocatedSlots.get(slotIndex);
                    if (slot.descriptor().equals(resource.texture()) && slot.lastPass() < first) {
                        reusable = slotIndex;
                        break;
                    }
                }
                if (reusable < 0) {
                    reusable = allocatedSlots.size();
                    allocatedSlots.add(new TextureSlot(resource.texture(), ranges.get(id)[1]));
                } else {
                    allocatedSlots.set(reusable, new TextureSlot(resource.texture(), ranges.get(id)[1]));
                }
                slots.put(id, reusable);
            }

            List<ResourceLifetime> lifetimes = new ArrayList<>(ranges.size());
            ranges.forEach((id, range) -> lifetimes.add(new ResourceLifetime(id, range[0], range[1],
                    range[0] < 0 ? -1 : resourceById.get(id).kind() == ResourceKind.TRANSIENT
                            ? slots.get(id) : -1)));
            return List.copyOf(lifetimes);
        }

        private record TextureSlot(TextureDescriptor descriptor, int lastPass) { }
    }

    private static String requireId(String id, String kind) {
        Objects.requireNonNull(id, kind + " id");
        String normalized = id.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException(kind + " id must not be blank");
        return normalized;
    }
}
