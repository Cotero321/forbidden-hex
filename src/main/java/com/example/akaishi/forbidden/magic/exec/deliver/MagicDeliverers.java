package com.example.akaishi.forbidden.magic.exec.deliver;

import com.example.akaishi.forbidden.api.magic.exec.IDeliverer;
import com.example.akaishi.forbidden.magic.table.MagicDeliveryDef;
import com.example.akaishi.forbidden.magic.table.MagicDeliveryTable;

import java.util.List;

public final class MagicDeliverers {
    private MagicDeliverers() {}

    /** Resolve every binding before the first write to the execution registry. */
    public static List<IDeliverer> builtins() {
        return MagicDeliveryTable.all().values().stream().map(MagicDeliverers::create).toList();
    }

    private static IDeliverer create(MagicDeliveryDef def) {
        return switch (def.executor()) {
            case IMMEDIATE -> new ImmediateDeliverer(def.id());
            case PROJECTILE -> new ProjectileDeliverer();
            case PLACEMENT -> new PlacementDeliverer();
            case ECHO -> new EchoDeliverer();
        };
    }
}
