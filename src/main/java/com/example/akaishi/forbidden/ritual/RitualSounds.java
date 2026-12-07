package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;

/** Server-only, one-shot Foley for committed ritual stages and failed/aborted runs. */
final class RitualSounds {
    private RitualSounds() { }

    static void stage(ServerLevel level, BlockPos core, RitualDefinition.Stage stage) {
        String cue = stage.fx() == null ? null : stage.fx().sound();
        if (cue == null) return;
        // Reuse registered natural material recordings; unknown/absent data stays silent.
        var event = switch (cue) {
            case "ritual_charge" -> AkaishiForbiddenSounds.RITUAL_STAGE_CHARGE;
            case "ritual_surge" -> AkaishiForbiddenSounds.RITUAL_STAGE_SURGE;
            default -> null;
        };
        if (event != null) {
            level.playSound(null, core, event.get(), SoundSource.BLOCKS, 0.65F, 1.0F);
        }
    }

    static void backlash(ServerLevel level, BlockPos core) {
        level.playSound(null, core, AkaishiForbiddenSounds.RITUAL_BACKLASH.get(),
                SoundSource.BLOCKS, 0.7F, 1.0F);
    }
}
