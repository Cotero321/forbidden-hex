package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.sound.composer.ModSoundRouter;
import com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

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
            ModSoundRouter.broadcast(level, WorldAndUiAudioComposer.ritual(event.get(), core, false));
        }
    }

    static void backlash(ServerLevel level, BlockPos core) {
        ModSoundRouter.broadcast(level, WorldAndUiAudioComposer.ritual(
                AkaishiForbiddenSounds.RITUAL_BACKLASH.get(), core, true));
    }
}
