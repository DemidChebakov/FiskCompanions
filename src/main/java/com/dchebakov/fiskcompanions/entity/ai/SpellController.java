package com.dchebakov.fiskcompanions.entity.ai;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.potion.Potion;
import net.minecraft.util.AxisAlignedBB;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.client.pack.json.sound.SoundTrigger;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.entity.EntityIllusionDrone;
import com.fiskmods.heroes.common.hero.modifier.Modifier;
import com.fiskmods.heroes.common.hero.power.ModifierEntry;
import com.fiskmods.heroes.common.hero.power.PowerProperty;
import com.fiskmods.heroes.common.spell.Spell;
import com.fiskmods.heroes.common.spell.SpellSet;
import com.fiskmods.heroes.common.spell.SpellTargeted;
import com.fiskmods.heroes.common.spell.SpellType;

/**
 * The spells that are aimed at one opponent and work for a character: blindness and illusion drones. Left out: the
 * duplicates (clients find their owner among the players only, so they could not be drawn), the whip and the shockwave
 * (they hit allies as well) and being swallowed by the earth (there is no way out of it).
 */
public class SpellController {

    /** Hands stay up this long after a cast. */
    private static final int POSE_TICKS = 12;
    private static final int MIN_COOLDOWN = 200;
    private static final Field DRONE_OWNER = ownerField();

    private final EntityFiskHero hero;
    private final Random random = new Random();
    /** Fisk keeps a spell's cooldown in the suit's shared data; characters count their own. */
    private final Map<SpellType, Integer> readyAt = new HashMap<>();
    private int poseTicks;

    SpellController(EntityFiskHero hero) {
        this.hero = hero;
    }

    static boolean supports(Spell spell) {
        return spell.spellType == SpellType.BLINDNESS || spell.spellType == SpellType.DRONES && DRONE_OWNER != null;
    }

    /** Whether the suit has any spell this can cast. */
    public static boolean hasAny(ModifierEntry entry) {
        SpellSet set = FiskBridge.prop(entry, PowerProperty.SPELLS, null);
        return set != null && set.stream()
            .anyMatch(SpellController::supports);
    }

    boolean ready(EntityLivingBase target, double dist) {
        return !castable(target, dist).isEmpty();
    }

    private List<SpellTargeted> castable(EntityLivingBase target, double dist) {
        List<SpellTargeted> list = new ArrayList<>();
        ModifierEntry entry = FiskBridge.enabled(hero, Modifier.SPELLCASTING);
        SpellSet set = entry != null ? FiskBridge.prop(entry, PowerProperty.SPELLS, null) : null;
        if (set == null || target == null) {
            return list;
        }
        for (Spell spell : set) {
            if (supports(spell) && hero.ticksExisted >= readyAt.getOrDefault(spell.spellType, 0)
                && dist <= ((SpellTargeted) spell).getRange(hero)
                && !(spell.spellType == SpellType.BLINDNESS && target.isPotionActive(Potion.blindness))) {
                list.add((SpellTargeted) spell);
            }
        }
        return list;
    }

    /** Casts one of the ready spells; returns its name. */
    String cast(EntityLivingBase target, double dist) {
        List<SpellTargeted> list = castable(target, dist);
        SpellTargeted spell = list.get(random.nextInt(list.size()));
        readyAt.put(spell.spellType, hero.ticksExisted + Math.max(MIN_COOLDOWN, spell.getMaxCooldown()));
        spell.cast(hero, target);
        if (spell.spellType == SpellType.DRONES) {
            adoptDrones();
        }
        spell.dispatchSoundAtEntity(hero, SoundTrigger.CAST);
        hero.swingItem();
        return spell.spellType.getName();
    }

    /** Fisk looks a drone's owner up among the players; tell the new ones who sent them. */
    private void adoptDrones() {
        AxisAlignedBB near = hero.boundingBox.expand(40.0D, 16.0D, 40.0D);
        String id = hero.getUniqueID()
            .toString();
        for (Object o : hero.worldObj.getEntitiesWithinAABB(EntityIllusionDrone.class, near)) {
            EntityIllusionDrone drone = (EntityIllusionDrone) o;
            if (id.equals(drone.func_152113_b())) {
                try {
                    DRONE_OWNER.set(drone, hero);
                } catch (IllegalAccessException e) {
                    FiskCompanions.LOG.warn("Could not hand over a drone", e);
                }
            }
        }
    }

    /** Raises the hands while a spell is prepared and just after. */
    void updatePose(boolean preparing) {
        if (preparing) poseTicks = POSE_TICKS;
        else if (poseTicks > 0) --poseTicks;
        float want = poseTicks > 0 ? 1.0F : 0.0F;
        if (Vars.SPELL_FRACTION.get(hero) != want) {
            Vars.SPELL_FRACTION.set(hero, want)
                .sync();
        }
    }

    void reset() {
        poseTicks = 0;
        updatePose(false);
    }

    private static Field ownerField() {
        try {
            Field f = EntityIllusionDrone.class.getDeclaredField("ownerEntity");
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null; // another Fisk version: no drones
        }
    }
}
