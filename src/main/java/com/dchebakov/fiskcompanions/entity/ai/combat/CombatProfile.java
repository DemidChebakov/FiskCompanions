package com.dchebakov.fiskcompanions.entity.ai.combat;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;

import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.compat.fisk.ability.Abilities;
import com.dchebakov.fiskcompanions.compat.fisk.ability.ShotAbility;
import com.dchebakov.fiskcompanions.compat.fisk.ability.ToggleAbility;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.entity.ai.SpellController;
import com.fiskmods.heroes.common.hero.Hero;
import com.fiskmods.heroes.common.hero.HeroIteration;
import com.fiskmods.heroes.common.hero.modifier.Modifier;
import com.fiskmods.heroes.common.hero.power.ModifierEntry;
import com.fiskmods.heroes.common.hero.power.PowerProperty;
import com.fiskmods.heroes.common.item.weapon.IGun;
import com.fiskmods.heroes.common.item.weapon.ItemCapsShield;
import com.fiskmods.heroes.common.item.weapon.ItemCompoundBow;

/**
 * What a suit can do in a fight, read from the powers it declares (never from the hero's name), so heropack suits work
 * without any setup. Whether a power is enabled at this moment is asked right before using it.
 */
public final class CombatProfile {

    public enum Style {
        MELEE,
        MIXED,
        RANGED
    }

    public enum Shield {
        NONE,
        /** Part of the suit. */
        SUIT,
        /** Held, like Captain America's. */
        ITEM
    }

    public enum PowerKind {
        BEAM,
        CHARGED_BEAM,
        SHOT,
        /** Around the character. */
        AREA,
        GADGETS,
        SPELLS,
        /** Telekinesis. */
        GRAB,
        /** Teleportation. */
        MOVE
    }

    public static final class Power {

        public final Modifier modifier;
        public final PowerKind kind;
        public final float range, damage;

        Power(Modifier modifier, PowerKind kind, float range, float damage) {
            this.modifier = modifier;
            this.kind = kind;
            this.range = range;
            this.damage = damage;
        }

        @Override
        public String toString() {
            return String.format("%s(%s, range %.0f, damage %.1f)", modifier.getName(), kind, range, damage);
        }
    }

    public final List<Power> powers = new ArrayList<>();
    public final Shield shield;
    public final boolean flies, superSpeed, webs, gun, bow;
    /** Reacts faster than an ordinary person. */
    public final boolean fastReflexes;
    public final float punchDamage;
    public final Style style;
    /** How often (percent) it prefers to stay at range between attacks. */
    public final int keepsRange;

    private CombatProfile(EntityFiskHero mob, HeroIteration iter) {
        Hero hero = iter.hero;
        for (ToggleAbility a : Abilities.TOGGLES) {
            ModifierEntry e = a.mode == ToggleAbility.Mode.BEAM ? FiskBridge.declared(mob, a.modifier) : null;
            if (e != null) add(e, PowerKind.BEAM, a.range(e));
        }
        ModifierEntry charged = FiskBridge.declared(mob, Modifier.CHARGED_BEAM);
        if (charged != null) {
            add(charged, PowerKind.CHARGED_BEAM, FiskBridge.prop(charged, PowerProperty.RANGE, 32.0F));
        }
        for (ShotAbility a : Abilities.SHOTS) {
            ModifierEntry e = FiskBridge.declared(mob, a.modifier);
            if (e != null) {
                add(
                    e,
                    a.modifier == Modifier.GROUND_SMASH || a.modifier == Modifier.EARTHQUAKE ? PowerKind.AREA
                        : PowerKind.SHOT,
                    a.range(e));
            }
        }
        ModifierEntry gadgets = FiskBridge.declared(mob, Modifier.EQUIPMENT);
        if (gadgets != null) add(gadgets, PowerKind.GADGETS, 24.0F);
        ModifierEntry spells = FiskBridge.declared(mob, Modifier.SPELLCASTING);
        if (spells != null && SpellController.hasAny(spells)) add(spells, PowerKind.SPELLS, 24.0F);
        ModifierEntry grab = FiskBridge.declared(mob, Modifier.TELEKINESIS);
        if (grab != null) add(grab, PowerKind.GRAB, FiskBridge.prop(grab, PowerProperty.RANGE, 10.0F));
        ModifierEntry teleport = FiskBridge.declared(mob, Modifier.TELEPORTATION);
        if (teleport != null) add(teleport, PowerKind.MOVE, 32.0F);

        boolean itemShield = false, hasGun = false, hasBow = false;
        for (ItemStack stack : hero.getWeaponStacks()) {
            if (stack == null) continue;
            itemShield |= stack.getItem() instanceof ItemCapsShield;
            hasGun |= stack.getItem() instanceof IGun;
        }
        for (ItemStack stack : hero.getEquipmentStacks()) {
            hasBow |= stack != null && stack.getItem() instanceof ItemCompoundBow;
        }
        gun = hasGun;
        bow = hasBow;
        shield = hero.getModifiers()
            .contains(Modifier.SHIELD) ? Shield.SUIT : itemShield ? Shield.ITEM : Shield.NONE;
        flies = FiskBridge.canFly(iter);
        superSpeed = hero.getModifiers()
            .contains(Modifier.SUPER_SPEED);
        webs = hero.getModifiers()
            .contains(Modifier.WEB_SWINGING)
            || hero.getModifiers()
                .contains(Modifier.WEB_ZIP);
        fastReflexes = superSpeed || hero.getModifiers()
            .contains(Modifier.SLOW_MOTION);
        punchDamage = FiskBridge.punchDamage(mob, 3.0F);

        float bestRanged = gun || bow ? 4.0F : 0.0F;
        int ranged = gun || bow ? 1 : 0;
        for (Power p : powers) {
            if (p.kind.ordinal() < PowerKind.SPELLS.ordinal() && p.kind != PowerKind.AREA && p.range >= 8.0F) {
                ++ranged;
                bestRanged = Math.max(bestRanged, p.damage);
            }
        }
        // Many ways to hurt from afar, or a much stronger one than its fists: better off at a distance.
        style = ranged == 0 ? Style.MELEE
            : ranged >= 3 || bestRanged > punchDamage * 1.25F ? Style.RANGED : Style.MIXED;
        keepsRange = style == Style.MELEE ? 0 : style == Style.RANGED ? 75 : gun || bow ? 70 : 40;
    }

    Power find(Modifier modifier) {
        for (Power p : powers) {
            if (p.modifier == modifier) return p;
        }
        return null;
    }

    private void add(ModifierEntry e, PowerKind kind, float range) {
        powers.add(new Power(e.modifier, kind, range, FiskBridge.powerDamage(e, 2.0F)));
    }

    /** Null while the character wears no suit. */
    static CombatProfile of(EntityFiskHero mob) {
        HeroIteration iter = mob.getWornSuit();
        return iter != null ? new CombatProfile(mob, iter) : null;
    }

    @Override
    public String toString() {
        return String.format(
            "%s punch=%.1f shield=%s%s%s%s%s%s%s powers=%s",
            style,
            punchDamage,
            shield,
            flies ? " flies" : "",
            superSpeed ? " super-speed" : "",
            fastReflexes ? " fast-reflexes" : "",
            webs ? " webs" : "",
            gun ? " gun" : "",
            bow ? " bow" : "",
            powers);
    }
}
