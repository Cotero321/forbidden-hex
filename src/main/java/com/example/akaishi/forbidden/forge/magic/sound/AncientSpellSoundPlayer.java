package com.example.akaishi.forbidden.forge.magic.sound;

import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientFields;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStatusFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStrikeFx;
import com.example.akaishi.forbidden.sound.AncientSpellSoundCatalog;
import com.example.akaishi.forbidden.sound.composer.AncientSpellAudioComposer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Routes server-confirmed ancient-spell events to their adopted Foley cues. */
public final class AncientSpellSoundPlayer {
    private static final Map<String, AncientSpell> SPELL_PREFIXES = spellPrefixes();
    private static final Map<String, Long> RECENT = new HashMap<>();
    private static final Set<String> ONCE = new HashSet<>();
    private static ClientLevel world;

    private AncientSpellSoundPlayer() { }

    public static void accept(AncientSpellFx event, ClientLevel level) {
        if (world != level) {
            RECENT.clear();
            ONCE.clear();
            world = level;
        }
        if (event.flags() == AncientSpellFx.OUTLET_SIGNATURE) {
            play(select(event), event);
            updateRecent(event.worldTick());
            return;
        }
        refreshChannelLoop(event);
        play(select(event), event);
        updateRecent(event.worldTick());
    }

    private static void play(List<Playback> playbacks, AncientSpellFx event) {
        for (Playback playback : playbacks) {
            if (playback.cue().equals("mirror_open") && !ONCE.add("mirror_open:" + event.instance())) continue;
            if (admit(playback.cue(), playback.position(), event.worldTick(), event.phase())) {
                SpellSoundHandler.INSTANCE.playPlan(
                        AncientSpellAudioComposer.compose(playback.cue(), playback.position(), event.phase()));
            }
        }
    }

    private static void refreshChannelLoop(AncientSpellFx event) {
        String loop = switch (event.spell()) {
            case FLAME_BREATH -> "flame_loop";
            case LIFE_SIPHON -> "siphon_loop";
            case DISINTEGRATION_RAY -> "ray_loop";
            default -> null;
        };
        if (loop == null) return;

        if (event.phase() == AncientSpellFx.Phase.BEGIN || event.phase() == AncientSpellFx.Phase.CHARGE
                || event.phase() == AncientSpellFx.Phase.COMMIT || event.phase() == AncientSpellFx.Phase.PULSE
                || event.phase() == AncientSpellFx.Phase.UPDATE) {
            if (event.phase() == AncientSpellFx.Phase.PULSE && !SpellSoundHandler.INSTANCE.hasAncientLoop(event.instance())) {
                String start = switch (event.spell()) {
                    case FLAME_BREATH -> "flame_start";
                    case LIFE_SIPHON -> "siphon_start";
                    case DISINTEGRATION_RAY -> "ray_start";
                    default -> null;
                };
                if (start != null) SpellSoundHandler.INSTANCE.playAncientCue(start, event.a());
            }
            SpellSoundHandler.INSTANCE.startAncientLoop(event.instance(), loop, event.a());
        } else if (event.phase() == AncientSpellFx.Phase.STOP || event.phase() == AncientSpellFx.Phase.END
                || event.phase() == AncientSpellFx.Phase.FAIL) {
            SpellSoundHandler.INSTANCE.stopAncientLoop(event.instance());
        }
    }

    private static List<Playback> select(AncientSpellFx event) {
        List<Playback> result = switch (event.spell()) {
            case ULTIMATE_FLASH -> ultimateFlash(event);
            case FLAME_BREATH -> channelCue(event, "flame_start", "flame_hit", "flame_stop");
            case LIFE_SIPHON -> channelCue(event, "siphon_start", "siphon_hit", "siphon_stop");
            case DISINTEGRATION_RAY -> disintegrationRay(event);
            case MIRROR_WARD -> mirrorWard(event);
            case GREATER_HEAL -> greaterHeal(event);
            case ARMOR_SPLINTER -> armorSplinter(event);
            case SHIELD_SPLINTER -> shieldSplinter(event);
            case COUNTER_SIGIL -> counterSigil(event);
            case ORBITING_WARD -> orbitingWard(event);
            case DRAGON_BOMB -> switch (event.phase()) {
                case COMMIT -> one("dragon_bomb_launch", event.a());
                case HIT -> one("dragon_bomb_impact", event.a());
                case PULSE -> one("dragon_bomb_ember", event.a());
                default -> List.of();
            };
            case HEALING_BANE -> healingBane(event);
            case KILLING_CURSE -> killingCurse(event);
            case MAGMA_RIFT -> switch (event.phase()) {
                case BEGIN -> fieldCue(event, AncientFields.Cue.FIELD, "magma_rift_split");
                case PULSE -> fieldCue(event, AncientFields.Cue.FIELD_PULSE, "magma_rift_scald");
                default -> List.of();
            };
            case METEOR -> switch (event.phase()) {
                case BEGIN -> fieldCue(event, AncientFields.Cue.FIELD, "meteor_warning");
                case PULSE -> fieldCue(event, AncientFields.Cue.FIELD_PULSE,
                        (event.flags() & 0xffff) == (int) event.p1() ? "meteor_impact" : "meteor_aftershock");
                default -> List.of();
            };
            case SILENCE, DISARM, TEMPORARY_ENCHANT -> event.phase() == AncientSpellFx.Phase.BEGIN
                    ? one(switch (event.spell()) {
                        case SILENCE -> "silence_applied";
                        case DISARM -> "disarm_applied";
                        default -> "temporary_enchant_imbued";
                    }, event.a()) : genericCue(event);
            case COMBAT_STANCE -> event.phase() == AncientSpellFx.Phase.RESIST
                    ? one("combat_stance_parry", event.a()) : genericCue(event);
            case SOUL_CHAIN -> switch (event.phase()) {
                case BEGIN -> one("soul_chain_link", event.a());
                case HIT, PULSE -> one("soul_chain_shared_hit", event.a());
                default -> List.of();
            };
            case BLINK -> twoPointAction(event, AncientSpellFx.Phase.COMMIT, "blink_depart", "blink_arrive");
            case SWAP -> twoPointAction(event, AncientSpellFx.Phase.COMMIT, "swap_origin", "swap_destination");
            default -> genericCue(event);
        };
        return result;
    }

    private static List<Playback> ultimateFlash(AncientSpellFx event) {
        return switch (event.phase()) {
            case CHARGE -> one("flash_charge", event.a());
            case COMMIT -> one("flash_release", event.a());
            case HIT -> one(event.targetId() >= 0 ? "flash_entity" : randomWallCue(event), event.a());
            case FAIL -> isCancelled(event) ? one("flash_cancel", event.a()) : List.of();
            case STOP, END -> isCancelled(event) ? one("flash_cancel", event.a()) : List.of();
            default -> List.of();
        };
    }

    private static List<Playback> channelCue(AncientSpellFx event, String start, String hit, String stop) {
        return switch (event.phase()) {
            case BEGIN, COMMIT -> one(start, event.a());
            case HIT, PULSE -> event.targetId() >= 0 ? one(hit, event.a()) : List.of();
            case STOP, END -> one(stop, event.a());
            default -> List.of();
        };
    }

    private static List<Playback> disintegrationRay(AncientSpellFx event) {
        return switch (event.phase()) {
            case BEGIN, COMMIT -> one("ray_start", event.a());
            case HIT, PULSE -> one(event.targetId() >= 0 ? "ray_hit" : "ray_wall", event.a());
            case STOP, END -> one("ray_stop", event.a());
            default -> List.of();
        };
    }

    private static List<Playback> mirrorWard(AncientSpellFx event) {
        return switch (event.phase()) {
            case BEGIN, UPDATE -> one("mirror_open", event.a());
            case HIT, PULSE -> one(event.p1() > 0 ? "mirror_reflect" : "mirror_block", event.a());
            case RESIST -> one("mirror_reflect", event.a());
            case STOP, END -> one("mirror_stop", event.a());
            default -> List.of();
        };
    }

    private static List<Playback> greaterHeal(AncientSpellFx event) {
        return switch (event.phase()) {
            case COMMIT, BEGIN -> one("heal_cast", event.a());
            case HIT, PULSE -> event.targetId() >= 0 ? one("heal_target", event.b()) : List.of();
            default -> List.of();
        };
    }

    private static List<Playback> armorSplinter(AncientSpellFx event) {
        if (event.phase() != AncientSpellFx.Phase.HIT) return genericCue(event);
        if (event.p0() > 0) {
            return List.of(new Playback("armor_splinter_contact", event.a()),
                    new Playback("armor_splinter_fracture", event.a()));
        }
        return one("armor_splinter_contact", event.a());
    }

    private static List<Playback> healingBane(AncientSpellFx event) {
        if ((event.flags() & 0xff000000) != AncientStatusFx.SIGNATURE) return List.of();
        return switch (event.phase()) {
            case BEGIN -> one("healing_bane_applied", event.a());
            case PULSE -> one("healing_bane_heal_blocked", event.a());
            default -> List.of();
        };
    }

    private static List<Playback> fieldCue(AncientSpellFx event, AncientFields.Cue expected, String cue) {
        return AncientFields.Cue.from(event.flags()) == expected ? one(cue, event.a()) : List.of();
    }

    private static List<Playback> killingCurse(AncientSpellFx event) {
        if (event.phase() == AncientSpellFx.Phase.COMMIT) return one("killing_curse_release", event.a());
        if (event.phase() != AncientSpellFx.Phase.PULSE) return List.of();
        AncientFields.Cue cue = AncientFields.Cue.from(event.flags());
        if (cue == AncientFields.Cue.SOUL_RISE) return one("killing_curse_soul_rise", event.a());
        return cue == AncientFields.Cue.ACTION && (event.flags() & 0xffff) == 1
                ? one("killing_curse_hit", event.b()) : List.of();
    }

    private static List<Playback> shieldSplinter(AncientSpellFx event) {
        if (event.phase() == AncientSpellFx.Phase.PULSE) {
            return one(event.p1() > 0 ? "shield_splinter_shield" : "shield_splinter_entity", event.b());
        }
        return genericCue(event);
    }

    private static List<Playback> counterSigil(AncientSpellFx event) {
        if (event.phase() == AncientSpellFx.Phase.PULSE) return one("counter_sigil_spent", event.a());
        if (event.phase() == AncientSpellFx.Phase.HIT) return one("counter_sigil_counter_hit", event.b());
        return genericCue(event);
    }

    private static List<Playback> orbitingWard(AncientSpellFx event) {
        if ((event.flags() & 0xff000000) == com.example.akaishi.forbidden.magic.ancient.AncientStatusFx.SIGNATURE
                && (event.phase() == AncientSpellFx.Phase.HIT || event.phase() == AncientSpellFx.Phase.PULSE)) {
            if (event.phase() == AncientSpellFx.Phase.PULSE) return one("orbiting_ward_block", event.a());
            return one(event.p0() <= 1 ? "orbiting_ward_last_break" : "orbiting_ward_plate_break", event.a());
        }
        return genericCue(event);
    }

    private static List<Playback> twoPointAction(AncientSpellFx event, AncientSpellFx.Phase phase,
                                                 String origin, String destination) {
        AncientSpellFx.Phase expected = phase == AncientSpellFx.Phase.COMMIT ? AncientSpellFx.Phase.PULSE : phase;
        if (event.phase() != expected) return List.of();
        return List.of(new Playback(origin, event.a()), new Playback(destination, event.b()));
    }

    private static List<Playback> genericCue(AncientSpellFx event) {
        List<String> candidates = new ArrayList<>();
        for (String cue : AncientSpellSoundCatalog.cues()) {
            if (spellForCue(cue) == event.spell() && matchesPhase(cue, event.phase())
                    && matchesTarget(cue, event)) {
                candidates.add(cue);
            }
        }
        if (candidates.isEmpty()) return List.of();
        candidates.sort(Comparator.naturalOrder());
        String selected = candidates.get(0);
        if (event.spell() == AncientSpell.CHAIN_LIGHTNING && event.phase() == AncientSpellFx.Phase.PULSE) {
            selected = (event.instance() & 1) == 0 ? "chain_lightning_arc_a" : "chain_lightning_arc_b";
        }
        return one(selected, cuePosition(selected, event));
    }

    private static boolean matchesPhase(String cue, AncientSpellFx.Phase phase) {
        if (cue.endsWith("_loop")) return false;
        if (cue.endsWith("_resist")) return phase == AncientSpellFx.Phase.RESIST;
        if (cue.endsWith("_rejected")) return phase == AncientSpellFx.Phase.FAIL;
        if (isStopCue(cue)) return phase == AncientSpellFx.Phase.STOP || phase == AncientSpellFx.Phase.END;
        if (isStartCue(cue)) {
            return phase == AncientSpellFx.Phase.BEGIN || phase == AncientSpellFx.Phase.COMMIT
                    || phase == AncientSpellFx.Phase.CHARGE;
        }
        return phase == AncientSpellFx.Phase.HIT || phase == AncientSpellFx.Phase.PULSE;
    }

    private static boolean isStartCue(String cue) {
        return cue.endsWith("_release") || cue.endsWith("_launch") || cue.endsWith("_form")
                || cue.endsWith("_open") || cue.endsWith("_place") || cue.endsWith("_apply")
                || cue.endsWith("_armed") || cue.endsWith("_inscribe") || cue.endsWith("_establish")
                || cue.endsWith("_appear") || cue.endsWith("_search") || cue.endsWith("_send")
                || cue.endsWith("_enable") || cue.endsWith("_cast") || cue.endsWith("_gather")
                || cue.endsWith("_warning") || cue.endsWith("_summon") || cue.endsWith("_latch")
                || cue.endsWith("_tether") || cue.endsWith("_seal") || cue.endsWith("_sleep")
                || cue.endsWith("_acquired") || cue.endsWith("_lit") || cue.endsWith("_enter")
                || cue.endsWith("_start") || cue.endsWith("_locked");
    }

    private static boolean isStopCue(String cue) {
        return cue.endsWith("_stop") || cue.endsWith("_expire") || cue.endsWith("_close")
                || cue.endsWith("_collapse") || cue.endsWith("_decay") || cue.endsWith("_thaw")
                || cue.endsWith("_wake") || cue.endsWith("_untether") || cue.endsWith("_unseal")
                || cue.endsWith("_leave") || cue.endsWith("_depart");
    }

    private static boolean matchesTarget(String cue, AncientSpellFx event) {
        if (cue.endsWith("_wall")) return event.targetId() < 0;
        if (cue.endsWith("_entity")) return event.targetId() >= 0;
        if (cue.endsWith("_move")) return event.a().distanceToSqr(event.b()) > 0.04d;
        if (cue.endsWith("_contact") && (event.spell() == AncientSpell.REPULSE || event.spell() == AncientSpell.PULL))
            return event.a().distanceToSqr(event.b()) <= 0.04d;
        return true;
    }

    private static Vec3 cuePosition(String cue, AncientSpellFx event) {
        if (cue.endsWith("_destination") || cue.endsWith("_arrive") || cue.endsWith("_located")
                || cue.endsWith("_return") || cue.endsWith("_target")) return event.b();
        return event.a();
    }

    private static boolean isCancelled(AncientSpellFx event) {
        return (event.flags() & 0xff000000) == AncientStrikeFx.FEEDBACK
                && (event.flags() & 0xff) == AncientStrikeFx.CANCEL;
    }

    private static String randomWallCue(AncientSpellFx event) {
        return (event.instance() & 1) == 0 ? "flash_wall_a" : "flash_wall_b";
    }

    private static boolean admit(String cue, Vec3 position, long tick, AncientSpellFx.Phase phase) {
        long interval = phase == AncientSpellFx.Phase.PULSE ? 4L : 1L;
        String key = cue + ':' + Math.floor(position.x / 2d) + ':' + Math.floor(position.y / 2d)
                + ':' + Math.floor(position.z / 2d);
        Long previous = RECENT.get(key);
        if (previous != null && tick - previous < interval) return false;
        RECENT.put(key, tick);
        return true;
    }

    private static void updateRecent(long tick) {
        if (RECENT.size() > 512) RECENT.entrySet().removeIf(entry -> tick - entry.getValue() > 80L);
        if (ONCE.size() > 512) ONCE.clear();
    }

    private static List<Playback> one(String cue, Vec3 position) {
        return List.of(new Playback(cue, position));
    }

    private static AncientSpell spellForCue(String cue) {
        for (Map.Entry<String, AncientSpell> entry : SPELL_PREFIXES.entrySet()) {
            if (cue.startsWith(entry.getKey() + "_")) return entry.getValue();
        }
        return null;
    }

    private static Map<String, AncientSpell> spellPrefixes() {
        Map<String, AncientSpell> prefixes = new HashMap<>();
        for (AncientSpell spell : AncientSpell.values()) prefixes.put(spell.id(), spell);
        prefixes.put("flash", AncientSpell.ULTIMATE_FLASH);
        prefixes.put("flame", AncientSpell.FLAME_BREATH);
        prefixes.put("siphon", AncientSpell.LIFE_SIPHON);
        prefixes.put("ray", AncientSpell.DISINTEGRATION_RAY);
        prefixes.put("mirror", AncientSpell.MIRROR_WARD);
        prefixes.put("heal", AncientSpell.GREATER_HEAL);
        Map<String, AncientSpell> sorted = new java.util.LinkedHashMap<>();
        prefixes.entrySet().stream()
                .sorted((left, right) -> Integer.compare(right.getKey().length(), left.getKey().length()))
                .forEach(entry -> sorted.put(entry.getKey(), entry.getValue()));
        return java.util.Collections.unmodifiableMap(sorted);
    }

    private record Playback(String cue, Vec3 position) { }
}
