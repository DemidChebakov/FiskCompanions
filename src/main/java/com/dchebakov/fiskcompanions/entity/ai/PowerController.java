package com.dchebakov.fiskcompanions.entity.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.EntityDragon;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.compat.fisk.ability.Abilities;
import com.dchebakov.fiskcompanions.compat.fisk.ability.Quake;
import com.dchebakov.fiskcompanions.compat.fisk.ability.ShotAbility;
import com.dchebakov.fiskcompanions.compat.fisk.ability.ToggleAbility;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.entity.ai.combat.CombatDebug;
import com.fiskmods.heroes.client.pack.json.sound.SoundTrigger;
import com.fiskmods.heroes.common.data.var.DataVar;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.equipment.Equipment;
import com.fiskmods.heroes.common.equipment.EquipmentRapidWebs;
import com.fiskmods.heroes.common.equipment.EquipmentSet;
import com.fiskmods.heroes.common.equipment.EquipmentType;
import com.fiskmods.heroes.common.hero.Hero;
import com.fiskmods.heroes.common.hero.modifier.Modifier;
import com.fiskmods.heroes.common.hero.power.ModifierEntry;
import com.fiskmods.heroes.common.hero.power.PowerProperty;

/**
 * Server-side "key presses" for the mob: flips toggle powers, fires one-shot powers at the attack target, and heals a
 * suited owner. Runs every tick from {@link EntityFiskHero#onUpdate()}, outside the AI task system so it never fights
 * movement tasks for mutex bits.
 */
public class PowerController {

    private static final int RECENT_HURT_TICKS = 60;
    private static final int HEAL_COOLDOWN = 400;
    private static final int BEAM_BURST_MIN = 25, BEAM_BURST_MAX = 50;
    private static final double GADGET_MIN_RANGE = 3.0D;
    private static final double GADGET_MAX_RANGE = 24.0D;
    private static final int GADGET_MIN_COOLDOWN = 20;
    private static final int BEAM_REST_TICKS = 80;

    private final EntityFiskHero hero;
    private final Map<Modifier, Integer> cooldowns = new HashMap<>();
    private final Map<Modifier, Integer> beamTicks = new HashMap<>();
    private final Map<Equipment, Integer> gadgetCooldowns = new HashMap<>();
    /** Ticks between power hits applied to the Ender Dragon while a beam is on it. */
    private static final int DRAGON_BEAM_INTERVAL = 10;
    /** Modifiers whose port threw on this mob; skipped so one broken pack power doesn't spam the log. */
    private final Set<Modifier> broken = new HashSet<>();
    private final TeleportController teleport;
    private final GrabController grab;
    private final SpellController spells;
    private Quake quake;
    private boolean beaming;
    private int beamLength;
    private int healCooldown;
    private int lastHurtTick = -RECENT_HURT_TICKS;
    /** How often each power was used; read by the self-test and handy when debugging a pack hero. */
    private final Map<String, Integer> usage = new TreeMap<>();
    /** Transformation entries already decided by {@link #suitUp}, so each is evaluated once per hero. */
    private final Set<String> triedTransforms = new HashSet<>();
    /** Of those, the ones kept on (re-armed if something switches them off later). */
    private final Set<String> keptTransforms = new HashSet<>();

    public PowerController(EntityFiskHero hero) {
        this.hero = hero;
        teleport = new TeleportController(hero);
        grab = new GrabController(hero);
        spells = new SpellController(hero);
    }

    public void record(String what) {
        usage.merge(what, 1, Integer::sum);
        if (what.equals("dragon-hit")) {
            hero.getCombat().memory.landed(1.0F, hero.ticksExisted); // no hurt event for the dragon
        }
        if (CombatDebug.enabled) {
            CombatDebug.used(hero, what);
        }
    }

    /** Whether a {@link #record} entry is an attack on an opponent, not a toggle, movement or defence. */
    public static boolean isAttack(String use) {
        return use.equals("melee") || use.equals("shield_throw")
            || use.equals("web-zip-target")
            || use.startsWith("shot:")
            || use.startsWith("gun:")
            || use.startsWith("bow:")
            || use.startsWith("gadget:")
            || use.startsWith("beam:")
            || use.startsWith("spell:")
            || use.equals("grab")
            || use.startsWith("toggle:") && !use.contains("blade") && !use.contains("punch");
    }

    public Map<String, Integer> getUsage() {
        return usage;
    }

    /** Dev self-test. */
    public void rechargeTeleportForTest() {
        teleport.recharge();
    }

    public GrabController getGrab() {
        return grab;
    }

    public void startQuake(Quake quake) {
        this.quake = quake;
    }

    /** The fight is over or the opponent changed: nothing half done may carry over. */
    public void dropTarget() {
        grab.release();
        teleport.reset();
    }

    /** Charging or firing a beam, or holding someone: hands full, no other attacks. */
    public boolean isBeaming() {
        return beaming;
    }

    public void onHurt() {
        lastHurtTick = hero.ticksExisted;
    }

    /** Switches every power off, e.g. after the hero or alignment changes. */
    public void reset() {
        for (ToggleAbility toggle : Abilities.TOGGLES) {
            setVar(toggle.var, false);
        }
        setVar(Vars.AIMING, false);
        dropTarget();
        spells.reset();
        quake = null;
        beaming = false;
        cooldowns.clear();
        beamTicks.clear();
        gadgetCooldowns.clear();
        broken.clear();
        triedTransforms.clear();
        keptTransforms.clear();
    }

    public void update() {
        cooldowns.replaceAll((m, t) -> t - 1);
        cooldowns.values()
            .removeIf(t -> t <= 0);
        gadgetCooldowns.replaceAll((g, t) -> t == Integer.MAX_VALUE ? t : t - 1);
        gadgetCooldowns.values()
            .removeIf(t -> t <= 0);
        if (healCooldown > 0) --healCooldown;
        if (quake != null && !quake.tick()) quake = null;

        Hero h = FiskBridge.hero(hero);
        if (h == null) {
            dropTarget();
            beaming = false;
            return;
        }
        if (hero.ticksExisted % 20 == 1 && !Boolean.getBoolean("fiskcompanions.nosuitup")) {
            suitUp(h);
        }
        EntityLivingBase target = hero.getAttackTarget();
        if (target != null && !target.isEntityAlive()) {
            target = null;
        }
        double dist = target != null ? hero.getDistanceToEntity(target) : Double.MAX_VALUE;
        boolean sees = target != null && hero.getEntitySenses()
            .canSee(target);

        // Many heroes only enable their blasts while aiming, so raise the pose before asking what is enabled.
        boolean ranged = h.getModifiers()
            .stream()
            .anyMatch(Abilities::isRanged);
        ranged |= hero.getWeapons()
            .holdsGun();
        boolean shielding = hero.getShield()
            .isBlocking();
        // No aiming behind a raised shield: some suits (Mk85) disable their shield while aiming.
        // A running beam keeps the pose up close too: letting go would cut it off at once for suits that need it.
        setVar(Vars.AIMING, sees && ranged && (dist > 3.0D || beaming) && !shielding);

        Modifier pick = sees && !beaming ? hero.getCombat()
            .powerToUse() : null;
        if (pick != null && !readyPowers(h, dist).contains(pick)) {
            pick = null; // no longer possible: the brain gives up on it soon and picks again
        }
        boolean wasBeaming = beaming;
        beaming = updateToggles(h, target, dist, sees && !shielding, pick);
        beaming |= updateChargedBeam(h, target, pick);
        boolean holding = grab.update(target);
        teleport.update(target);
        spells.updatePose(
            sees && hero.getCombat()
                .isPreparing(Modifier.SPELLCASTING));
        beaming |= holding;
        if (!wasBeaming && beaming) {
            hero.getCombat()
                .beamStarted();
        }
        if (sees && hero.getCombat()
            .isWindingUp()) {
            hero.aimAt(target);
        }
        if (beaming && !holding) {
            hero.aimAt(target);
            if (sees && hero.ticksExisted % DRAGON_BEAM_INTERVAL == 0) {
                hitDragon(target, activeBeam(h), 4.0F);
            }
        }
        if (pick == Modifier.EQUIPMENT) {
            useGadget(h, target, dist);
        } else if (pick == Modifier.TELEPORTATION) {
            if (teleport.start(target)) {
                record("teleport");
            }
            hero.getCombat()
                .used(pick.getName(), false);
        } else if (pick == Modifier.TELEKINESIS && !beaming) {
            grab.start(target);
            beaming = true;
            hero.getCombat()
                .beamStarted();
            record("grab");
        } else if (pick == Modifier.SPELLCASTING && !beaming) {
            castSpell(target, dist);
        } else if (pick != null && !beaming) {
            fireShot(h, target, pick);
        }
        healOwner();
    }

    /**
     * Switches toggle-able TRANSFORMATION modifiers the way a player would with the transform key, but only those that
     * actually suit the hero up. "Transformation on" means suited for some heroes (Iron Man Mk50's nanites, Hulk, Moon
     * Knight) and unsuited for others (SecretHeroes' speedster suits dematerialise), so each one is tried once: it is
     * kept if it enables more of the hero's powers or makes its punches stronger, otherwise reverted. Pack JS key
     * functions are player-only and not
     * covered.
     */
    private void suitUp(Hero h) {
        for (ModifierEntry entry : FiskBridge.toggleTransformations(hero, h)) {
            if (!triedTransforms.add(entry.id)) {
                // Kept before but switched off since (e.g. Mk50's nanites time out): suit up again once recharged.
                if (keptTransforms.contains(entry.id) && FiskBridge.reArm(hero, h, entry)) {
                    suitedUp(entry);
                    record("transform-rearm");
                }
                continue;
            }
            switch (FiskBridge.trySuitUp(hero, h, entry)) {
                case KEPT:
                    keptTransforms.add(entry.id);
                    suitedUp(entry);
                    record("transform");
                    break;
                case REVERTED:
                    record("transform-skipped"); // never synced, so clients see no change
                    break;
                default:
                    break;
            }
        }
    }

    private void suitedUp(ModifierEntry entry) {
        entry.broadcastSoundAtEntity(hero, SoundTrigger.ENABLE);
        FiskBridge.transformation(entry).toggle.get()
            .sync(hero);
        hero.getSize()
            .grow(); // size-changing transformations (Hulk) grow, as their key does for a player
    }

    /**
     * CHARGED_BEAM: a player holds the key; Fisk's modifier then charges, fires for its duration and clears
     * {@code BEAM_CHARGING} itself, for any entity. So start a charge when the target is visible and in range, and keep
     * facing it until the beam is done. Returns true while charging or firing.
     */
    private boolean updateChargedBeam(Hero h, EntityLivingBase target, Modifier pick) {
        ModifierEntry entry = h.getEnabledModifier(hero, Modifier.CHARGED_BEAM);
        boolean charging = Vars.BEAM_CHARGING.get(hero);
        if (entry == null || target == null) {
            if (charging) setVar(Vars.BEAM_CHARGING, false);
            return false;
        }
        if (charging) {
            return true;
        }
        if (pick == Modifier.CHARGED_BEAM) {
            setVar(Vars.BEAM_CHARGING, true);
            // At least 5 s between beams: a charged beam with big knockback (Hulk's Thunderclap) would otherwise keep
            // every
            // opponent blasted out of melee range.
            cooldowns
                .put(Modifier.CHARGED_BEAM, Math.max(100, FiskBridge.prop(entry, PowerProperty.COOLDOWN_TIME, 40)));
            record("beam:" + Modifier.CHARGED_BEAM.getName());
            return true;
        }
        return false;
    }

    /** One beam at a time: a beam that is on runs its burst, a new one starts only when it is the {@code pick}. */
    private boolean updateToggles(Hero h, EntityLivingBase target, double dist, boolean sees, Modifier pick) {
        boolean beaming = false;
        for (ToggleAbility toggle : Abilities.TOGGLES) {
            if (!h.getModifiers()
                .contains(toggle.modifier)) {
                continue;
            }
            ModifierEntry entry = h.getEnabledModifier(hero, toggle.modifier);
            boolean want = false;
            if (entry != null && target != null) {
                switch (toggle.mode) {
                    case BEAM:
                        want = sees && dist <= toggle.range(entry)
                            && !beaming
                            && (beamTicks.containsKey(toggle.modifier) || toggle.modifier == pick);
                        break;
                    case MELEE:
                        want = dist <= toggle.range(entry);
                        break;
                }
            }
            if (toggle.mode == ToggleAbility.Mode.BEAM) {
                // Bursts, not a held beam: a beam with knockback would otherwise juggle its target out of reach
                // forever.
                int on = want ? beamTicks.merge(toggle.modifier, 1, Integer::sum) : 0;
                if (!want) {
                    beamTicks.remove(toggle.modifier);
                } else if (on == 1) {
                    beamLength = BEAM_BURST_MIN + hero.getRNG()
                        .nextInt(BEAM_BURST_MAX - BEAM_BURST_MIN + 1);
                } else if (on > beamLength) {
                    want = false;
                    beamTicks.remove(toggle.modifier);
                    cooldowns.put(toggle.modifier, BEAM_REST_TICKS);
                }
            }
            if (setVar(toggle.var, want) && want) {
                record("toggle:" + toggle.modifier.getName());
            }
            beaming |= want && toggle.mode == ToggleAbility.Mode.BEAM;
        }
        return beaming;
    }

    /**
     * Powers that could be used on the target right now: beams, shots and gadgets that are enabled, ready, in range.
     */
    public List<Modifier> readyPowers(double dist) {
        Hero h = FiskBridge.hero(hero);
        return h != null ? readyPowers(h, dist) : new ArrayList<>();
    }

    private List<Modifier> readyPowers(Hero h, double dist) {
        List<Modifier> ready = new ArrayList<>();
        EntityLivingBase target = hero.getAttackTarget();
        for (ToggleAbility toggle : Abilities.TOGGLES) {
            if (toggle.mode == ToggleAbility.Mode.BEAM && !cooldowns.containsKey(toggle.modifier)) {
                ModifierEntry entry = h.getEnabledModifier(hero, toggle.modifier);
                if (entry != null && dist <= toggle.range(entry)) {
                    ready.add(toggle.modifier);
                }
            }
        }
        ModifierEntry charged = h.getEnabledModifier(hero, Modifier.CHARGED_BEAM);
        if (charged != null && dist <= FiskBridge.prop(charged, PowerProperty.RANGE, 32.0F)
            && Vars.BEAM_CHARGE.get(hero) <= 0.0F
            && !cooldowns.containsKey(Modifier.CHARGED_BEAM)) {
            ready.add(Modifier.CHARGED_BEAM);
        }
        for (ShotAbility shot : Abilities.SHOTS) {
            if (!cooldowns.containsKey(shot.modifier) && !broken.contains(shot.modifier)) {
                ModifierEntry entry = h.getEnabledModifier(hero, shot.modifier);
                if (entry != null && target != null && shot.ready(hero, target, entry, dist)) {
                    ready.add(shot.modifier);
                }
            }
        }
        if (teleport.ready(target, dist)) ready.add(Modifier.TELEPORTATION);
        if (grab.ready(target, dist)) ready.add(Modifier.TELEKINESIS);
        if (!broken.contains(Modifier.SPELLCASTING) && spells.ready(target, dist)) {
            ready.add(Modifier.SPELLCASTING);
        }
        if (!readyGadgets(h, dist).isEmpty()) {
            ready.add(Modifier.EQUIPMENT);
        }
        return ready;
    }

    private void castSpell(EntityLivingBase target, double dist) {
        hero.faceEntity(target);
        try {
            record("spell:" + spells.cast(target, dist));
        } catch (RuntimeException e) {
            broken.add(Modifier.SPELLCASTING);
            FiskCompanions.LOG.warn("Spell failed for hero {}; disabled on this mob", hero.getHeroKey(), e);
        }
        hero.getCombat()
            .used(Modifier.SPELLCASTING.getName(), false);
    }

    private void fireShot(Hero h, EntityLivingBase target, Modifier pick) {
        for (ShotAbility shot : Abilities.SHOTS) {
            if (shot.modifier != pick) {
                continue;
            }
            ModifierEntry entry = h.getEnabledModifier(hero, shot.modifier);
            hero.faceEntity(target);
            try {
                shot.fire(hero, target, entry);
            } catch (RuntimeException e) {
                broken.add(shot.modifier);
                FiskCompanions.LOG.warn(
                    "Power {} failed for hero {}; disabled on this mob",
                    shot.modifier.getName(),
                    hero.getHeroKey(),
                    e);
                return;
            }
            record("shot:" + shot.modifier.getName());
            cooldowns.put(shot.modifier, shot.cooldown(entry));
            hero.getCombat()
                .used(
                    shot.modifier.getName(),
                    shot.modifier == Modifier.GROUND_SMASH || shot.modifier == Modifier.EARTHQUAKE);
            hitDragon(target, entry, 4.0F);
            return;
        }
    }

    /** The enabled beam power currently switched on (toggle beam or charged beam), for its damage. */
    private ModifierEntry activeBeam(Hero h) {
        for (ToggleAbility toggle : Abilities.TOGGLES) {
            if (toggle.mode == ToggleAbility.Mode.BEAM && toggle.var.get(hero)) {
                ModifierEntry entry = h.getEnabledModifier(hero, toggle.modifier);
                if (entry != null) return entry;
            }
        }
        return h.getEnabledModifier(hero, Modifier.CHARGED_BEAM);
    }

    /**
     * Fisk's projectiles and beams do hit the Ender Dragon's body parts, but the dragon discards any damage that isn't
     * from a player or an explosion. So when a power is used on a dragon, its damage is applied here instead (the
     * same kind of port as the player-only interactions in {@code ability/}).
     */
    private void hitDragon(EntityLivingBase target, ModifierEntry entry, float fallback) {
        EntityDragon dragon = FiskBridge.dragonOf(target);
        if (dragon != null && FiskBridge.damageDragon(dragon, hero, FiskBridge.powerDamage(entry, fallback), false)) {
            record("dragon-hit");
        }
    }

    /**
     * EQUIPMENT gadgets (batarangs, grenades, smoke pellets, throwing stars, web shooters…). {@code Equipment.onUsed}
     * spawns the projectile for any entity; Fisk tracks gadget cooldowns client-side per player, so the mob keeps its
     * own per gadget, from the suit's cooldown setting.
     */
    private void useGadget(Hero h, EntityLivingBase target, double dist) {
        List<Equipment> ready = readyGadgets(h, dist);
        Equipment gadget = ready.get(
            hero.getRNG()
                .nextInt(ready.size()));
        String name = String.valueOf(EquipmentType.REGISTRY.getNameForObject(gadget.equipmentType));
        hero.faceEntity(target);
        try {
            if (gadget instanceof EquipmentRapidWebs) {
                for (int i = 0; i < 3; ++i) {
                    ((EquipmentRapidWebs) gadget).shoot(hero); // its onUsed only arms a player's web burst
                }
            } else {
                gadget.onUsed(hero);
            }
        } catch (RuntimeException e) {
            gadgetCooldowns.put(gadget, Integer.MAX_VALUE);
            FiskCompanions.LOG.warn("Gadget {} failed for hero {}; disabled on this mob", name, hero.getHeroKey(), e);
            return;
        }
        hero.swingItem();
        gadget.dispatchSoundAtEntity(hero, SoundTrigger.USE);
        gadgetCooldowns.put(gadget, Math.max(GADGET_MIN_COOLDOWN, gadget.getMaxCooldown()));
        hero.getCombat()
            .used(Modifier.EQUIPMENT.getName(), false);
        record("gadget:" + name);
    }

    private List<Equipment> readyGadgets(Hero h, double dist) {
        List<Equipment> ready = new ArrayList<>();
        if (dist < GADGET_MIN_RANGE || dist > GADGET_MAX_RANGE) {
            return ready;
        }
        ModifierEntry entry = h.getEnabledModifier(hero, Modifier.EQUIPMENT);
        EquipmentSet set = entry != null ? FiskBridge.prop(entry, PowerProperty.EQUIPMENT, null) : null;
        if (set != null) {
            for (Equipment gadget : set) {
                if (gadget.equipmentType != EquipmentType.FISTS && !gadgetCooldowns.containsKey(gadget)) {
                    ready.add(gadget);
                }
            }
        }
        return ready;
    }

    private void healOwner() {
        if (healCooldown > 0 || hero.getAlignment() != Alignment.HERO) {
            return;
        }
        EntityPlayer owner = hero.getOwner();
        if (owner != null && FiskBridge.isSuited(owner)
            && owner.getHealth() < owner.getMaxHealth() * 0.6F
            && hero.getDistanceSqToEntity(owner) < 64.0D) {
            owner.addPotionEffect(new PotionEffect(Potion.regeneration.id, 100, 1));
            hero.worldObj.playSoundAtEntity(owner, "random.orb", 0.6F, 1.5F);
            healCooldown = HEAL_COOLDOWN;
        }
    }

    /** Returns true if the value changed. */
    private boolean setVar(DataVar<Boolean> var, boolean value) {
        if (var.get(hero) == value) {
            return false;
        }
        var.set(hero, value)
            .sync();
        return true;
    }
}
