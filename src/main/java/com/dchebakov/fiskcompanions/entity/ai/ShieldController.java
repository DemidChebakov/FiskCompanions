package com.dchebakov.fiskcompanions.entity.ai;

import net.minecraft.entity.Entity;

import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.common.data.var.DataVar;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.hero.Hero;
import com.fiskmods.heroes.common.hero.modifier.Modifier;

/**
 * Raises and lowers the character's shield. Two kinds of shield:
 * <ul>
 * <li>Suit shields ({@code fiskheroes:shield}: Mk50/Mk85 nanite shields, Doctor Strange's shield, wide protective
 * fields). A player holds a key, which sets Fisk's {@code SHIELD} and {@code SHIELD_BLOCKING}. With those set, Fisk's
 * own attack handler blocks, damages and breaks the shield, and knocks melee attackers back, for any entity. The
 * coverage is relative to the look direction, so the character faces the threat.</li>
 * <li>Captain America's shield item. Fisk only lets players block with an item shield, so
 * {@link EntityFiskHero#attackEntityFrom} runs Fisk's block steps itself ({@code FiskBridge.blockWithItem}).</li>
 * </ul>
 * When to guard is decided by {@code combat.CombatGuard}; this class only holds the shield. Server side.
 */
public class ShieldController {

    private final EntityFiskHero hero;
    private boolean blocking;
    private boolean suitShield;
    private boolean canGuard;
    private Entity threat;
    private int forcedTicks;

    public ShieldController(EntityFiskHero hero) {
        this.hero = hero;
    }

    public boolean isBlocking() {
        return blocking;
    }

    /** True while blocking with an item shield (Captain America's), which this mod applies itself. */
    public boolean isBlockingWithItem() {
        return blocking && !suitShield;
    }

    /** There is a shield in the hand or on the suit, and it works right now. */
    public boolean canGuard() {
        return canGuard;
    }

    public void raise(Entity against) {
        threat = against;
        if (canGuard && setBlocking(true)) {
            hero.getPowers()
                .record(suitShield ? "shield_block" : "shield_block:item");
        }
    }

    public void lower() {
        setBlocking(false);
        threat = null;
    }

    /** What the raised shield is held against. */
    public void face(Entity against) {
        threat = against;
    }

    public void reset() {
        lower();
        canGuard = false;
    }

    /** Dev self-test: hold the shield up for the next few ticks regardless of threats (for a posed screenshot). */
    public void forceBlockForTest() {
        forcedTicks = 5;
    }

    public boolean isForcedForTest() {
        return forcedTicks > 0;
    }

    public void update() {
        Hero h = FiskBridge.hero(hero);
        suitShield = h != null && h.getModifiers()
            .contains(Modifier.SHIELD);
        if (forcedTicks > 0) {
            --forcedTicks;
            setBlocking(forcedTicks > 0);
            return;
        }
        // A suit shield only counts while the suit enables it (Mk50: nanites on; Mk85: not aiming or flying).
        boolean ready = suitShield ? h.getEnabledModifier(hero, Modifier.SHIELD) != null
            : hero.getWeapons()
                .holdsShield();
        canGuard = ready && Vars.SHIELD_COOLDOWN.get(hero) <= 0;
        if (blocking) {
            if (!canGuard) {
                lower();
            } else {
                setBlocking(true); // Fisk clears its flags now and then
                if (threat != null && threat.isEntityAlive()) {
                    hero.aimAt(threat); // shield coverage is measured from the look direction
                }
            }
        }
    }

    /** Returns true if the state changed. */
    private boolean setBlocking(boolean value) {
        boolean changed = blocking != value;
        blocking = value;
        hero.setBlockingFlag(value && !suitShield); // client: Captain America's blocking arm pose
        if (suitShield || !value) {
            setVar(Vars.SHIELD, value && suitShield);
            setVar(Vars.SHIELD_BLOCKING, value && suitShield);
        }
        return changed;
    }

    private void setVar(DataVar<Boolean> var, boolean value) {
        if (var.get(hero) != value) {
            var.set(hero, value)
                .sync();
        }
    }
}
