package com.dchebakov.fiskcompanions.entity;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.command.IEntitySelector;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityCreature;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.EntityAILookIdle;
import net.minecraft.entity.ai.EntityAISwimming;
import net.minecraft.entity.ai.EntityAIWander;
import net.minecraft.entity.ai.EntityAIWatchClosest;
import net.minecraft.entity.ai.attributes.IAttribute;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.boss.EntityDragon;
import net.minecraft.entity.monster.EntityGolem;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.util.StatCollector;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.World;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.ai.AIFollowOwner;
import com.dchebakov.fiskcompanions.entity.ai.AIGuardOwner;
import com.dchebakov.fiskcompanions.entity.ai.AIHurtByTarget;
import com.dchebakov.fiskcompanions.entity.ai.AIMeleeAttack;
import com.dchebakov.fiskcompanions.entity.ai.AINearestTarget;
import com.dchebakov.fiskcompanions.entity.ai.AIOwnerHurtByTarget;
import com.dchebakov.fiskcompanions.entity.ai.AIOwnerHurtTarget;
import com.dchebakov.fiskcompanions.entity.ai.FlightController;
import com.dchebakov.fiskcompanions.entity.ai.PowerController;
import com.dchebakov.fiskcompanions.entity.ai.ShieldController;
import com.dchebakov.fiskcompanions.entity.ai.SizeController;
import com.dchebakov.fiskcompanions.entity.ai.SpeedController;
import com.dchebakov.fiskcompanions.entity.ai.WeaponController;
import com.dchebakov.fiskcompanions.entity.ai.WebController;
import com.dchebakov.fiskcompanions.entity.ai.combat.CombatBrain;
import com.dchebakov.fiskcompanions.entity.ai.combat.CombatTuning;
import com.dchebakov.fiskcompanions.item.ItemHeroConfigurator;
import com.dchebakov.fiskcompanions.world.CompanionSettings;
import com.fiskmods.heroes.common.data.IDataHolder;
import com.fiskmods.heroes.common.data.var.DataContainer;
import com.fiskmods.heroes.common.data.var.DataSyncer;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.entity.IHeroTrackedEntity;
import com.fiskmods.heroes.common.entity.INonBreathing;
import com.fiskmods.heroes.common.entity.attribute.ArmorAttribute;
import com.fiskmods.heroes.common.hero.HeroIteration;
import com.fiskmods.heroes.common.item.weapon.ItemCompoundBow;

import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * A mob that wears any Fisk's Heroes suit. Modelled on Fisk's own {@code EntityIronMan}: it is an
 * {@link IHeroTrackedEntity} + {@link IDataHolder}, so Fisk ticks the suit's modifiers and syncs its vars.
 */
public class EntityFiskHero extends EntityCreature implements IHeroTrackedEntity, IDataHolder, INonBreathing {

    /** Dev: {@code -Dfiskcompanions.trace=<hero key part>} logs that mob's AI state every second. */
    private static final String TRACE = System.getProperty("fiskcompanions.trace");
    private static final int DW_HERO = 16;
    private static final int DW_ALIGNMENT = 17;
    private static final int DW_OWNER = 18;
    private static final int DW_SITTING = 19;
    private static final int DW_SKIN = 20;
    private static final int DW_SKIN_PLAYER = 21;
    private static final int DW_BLOCKING = 22;
    /** Arrow on the drawn bow (its id + 1), 0 = not drawing. */
    private static final int DW_DRAWN_ARROW = 23;

    public final DataContainer data = new DataContainer(DataSyncer.PLAYER);
    private HeroIteration wornSuit;
    private final CombatBrain combat = new CombatBrain(this);
    private final PowerController powers = new PowerController(this);
    private final FlightController flight = new FlightController(this);
    private final SizeController size = new SizeController(this);
    private final WeaponController weapons = new WeaponController(this);
    private final SpeedController speed = new SpeedController(this);
    private final ShieldController shield = new ShieldController(this);
    private final WebController web = new WebController(this);
    private float appliedScale = 1.0F;

    public EntityFiskHero(World world) {
        super(world);
        setSize(0.6F, 1.8F);
        getNavigator().setCanSwim(true);
        getNavigator().setAvoidsWater(false);
        setCanPickUpLoot(false);
        for (int i = 0; i < equipmentDropChances.length; ++i) {
            equipmentDropChances[i] = 0.0F; // see dropEquipment
        }

        tasks.addTask(1, new EntityAISwimming(this));
        tasks.addTask(2, new AIMeleeAttack(this, 1.2D));
        tasks.addTask(3, new AIFollowOwner(this, 1.1D));
        tasks.addTask(5, new EntityAIWander(this, 0.8D));
        tasks.addTask(6, new EntityAIWatchClosest(this, EntityPlayer.class, 8.0F));
        tasks.addTask(7, new EntityAILookIdle(this));

        // Each target task is gated by alignment, so switching alignment needs no task rebuild.
        targetTasks.addTask(1, new AIOwnerHurtByTarget(this));
        targetTasks.addTask(2, new AIOwnerHurtTarget(this));
        targetTasks.addTask(3, new AIHurtByTarget(this));
        targetTasks.addTask(
            4,
            new AINearestTarget(
                this,
                EntityFiskHero.class,
                e -> e instanceof EntityFiskHero && ((EntityFiskHero) e).getAlignment() != getAlignment()));
        targetTasks.addTask(5, new AIGuardOwner(this, 12.0D));
        targetTasks.addTask(6, villainTarget(EntityPlayer.class));
        targetTasks.addTask(7, villainTarget(EntityVillager.class));
        targetTasks.addTask(7, villainTarget(EntityGolem.class));
        targetTasks.addTask(8, villainTarget(EntityAnimal.class));
        // EntityLiving, not EntityCreature: ghasts, slimes and the Ender Dragon are hostile but not creatures.
        targetTasks.addTask(
            9,
            new AINearestTarget(
                this,
                EntityLiving.class,
                e -> e instanceof IMob && getAlignment() == Alignment.HERO && getOwner() == null));
    }

    private AINearestTarget villainTarget(Class<? extends Entity> type) {
        IEntitySelector selector = e -> getAlignment() == Alignment.VILLAIN
            && worldObj.difficultySetting != EnumDifficulty.PEACEFUL;
        return new AINearestTarget(this, type, selector);
    }

    @Override
    protected void entityInit() {
        super.entityInit();
        dataWatcher.addObject(DW_HERO, "");
        dataWatcher.addObject(DW_ALIGNMENT, (byte) Alignment.HERO.ordinal());
        dataWatcher.addObject(DW_OWNER, "");
        dataWatcher.addObject(DW_SITTING, (byte) 0);
        dataWatcher.addObject(DW_SKIN, BaseSkin.PLAYER.name());
        dataWatcher.addObject(DW_SKIN_PLAYER, "");
        dataWatcher.addObject(DW_BLOCKING, (byte) 0);
        dataWatcher.addObject(DW_DRAWN_ARROW, (byte) 0);
    }

    @Override
    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        getAttributeMap().registerAttribute(SharedMonsterAttributes.attackDamage)
            .setBaseValue(3.0D);
        // Fisk's suit tick writes step-height modifiers to this instance (EntityIronMan registers it too).
        getAttributeMap().registerAttribute((IAttribute) ArmorAttribute.STEP_HEIGHT);
        getEntityAttribute(SharedMonsterAttributes.maxHealth).setBaseValue(40.0D);
        getEntityAttribute(SharedMonsterAttributes.movementSpeed).setBaseValue(0.3D);
        getEntityAttribute(SharedMonsterAttributes.followRange).setBaseValue(32.0D);
    }

    @Override
    public boolean isAIEnabled() {
        return true;
    }

    // ---- Fisk integration ----

    @Override
    public DataContainer getData() {
        return data;
    }

    @Override
    public HeroIteration getWornSuit() {
        return wornSuit;
    }

    private double safeX, safeY, safeZ;
    /** Suits whose script already failed on a character (logged once each). */
    private static final Set<String> REPORTED_SCRIPT_ERRORS = ConcurrentHashMap.newKeySet();
    private boolean suitScriptBroken, controllersBroken;

    /**
     * Fisk's suit tick runs the heropack's scripts; some assume a player wearer and throw on a mob. Rather than crash
     * the game, the suit's per-tick scripts are switched off for this character (it keeps its looks and fights on).
     */
    private void tickSuitSafely(TickEvent.Phase phase) {
        if (suitScriptBroken) {
            return;
        }
        try {
            FiskBridge.tickSuit(this, wornSuit, phase);
        } catch (RuntimeException e) {
            suitScriptBroken = true;
            reportScriptError("suit tick", e);
        }
    }

    private void reportScriptError(String where, RuntimeException e) {
        powers.record("script-error");
        if (REPORTED_SCRIPT_ERRORS.add(getHeroKey() + "|" + where)) {
            FiskCompanions.LOG.warn(
                "Suit {} threw in its {} script on a character (it probably expects a player); turned off for characters: {}",
                getHeroKey(),
                where,
                e.toString());
        }
    }

    @Override
    public void onUpdate() {
        // A NaN motion from any pack power (e.g. a zero-strength knockback) would send the mob out of the world.
        if (Double.isNaN(posX) || Double.isNaN(
            posY) || Double.isNaN(posZ) || Double.isNaN(motionX) || Double.isNaN(motionY) || Double.isNaN(motionZ)) {
            motionX = motionY = motionZ = 0.0D;
            setPosition(safeX, safeY, safeZ);
        } else {
            safeX = posX;
            safeY = posY;
            safeZ = posZ;
        }
        if (isEntityAlive()) {
            wornSuit = FiskBridge.computeWornSuit(this);
            if (!worldObj.isRemote) brace();
            tickSuitSafely(TickEvent.Phase.START);
        }
        super.onUpdate();
        if (!isEntityAlive()) {
            return;
        }
        data.onUpdate(this);
        if (worldObj.isRemote) {
            tickBowPose();
        } else {
            applyWorldSettings();
            restoreSuitIfMissing();
            unstickFromBlocks();
            combat.update();
            if (!controllersBroken) {
                try {
                    size.update();
                    flight.update();
                    web.update();
                    speed.update();
                    weapons.update();
                    shield.update();
                    powers.update();
                } catch (RuntimeException e) {
                    setDrawnArrow(-1);
                    controllersBroken = true; // usually a heropack script that only works on players
                    reportScriptError("powers", e);
                }
            }
            if (TRACE != null && ticksExisted % 20 == 0 && getHeroKey().contains(TRACE)) {
                EntityLivingBase t = getAttackTarget();
                FiskCompanions.LOG.info(
                    "[trace] {} {} pos=({}, {}, {}) mot=({}, {}, {}) flying={} onGround={} target={} dist={} path={}",
                    getHeroKey(),
                    getAlignment(),
                    String.format("%.1f", posX),
                    String.format("%.1f", posY),
                    String.format("%.1f", posZ),
                    String.format("%.2f", motionX),
                    String.format("%.2f", motionY),
                    String.format("%.2f", motionZ),
                    flight.isFlying(),
                    onGround,
                    t == null ? "-" : t.getCommandSenderName() + "@" + String.format("%.1f", t.posY),
                    t == null ? "-" : String.format("%.1f", getDistanceToEntity(t)),
                    !getNavigator().noPath());
            }
        }
        applyScale();
        double mx = motionX, my = motionY, mz = motionZ;
        tickSuitSafely(TickEvent.Phase.END);
        if (!worldObj.isRemote && flight.isFlying()) {
            // Fisk's flight powers end with a player's hover: falling is slowed, lift is added. On top of the flight
            // controller's own steering that let fliers climb at will but hardly ever come down.
            motionX = mx;
            motionY = my;
            motionZ = mz;
        }
        ownX = motionX;
        ownY = motionY;
        ownZ = motionZ;
    }

    /** A push (blocks per tick) from here on throws a character off its feet; less is jostling. */
    private static final double HARD_PUSH = 0.2D;
    /** What is left of the second and of every later push in a row. */
    private static final double SECOND_PUSH = 0.5D, LATER_PUSH = 0.3D;
    /** Motion at the end of the last tick; whatever differs at the start of the next came from someone else. */
    private double ownX, ownY, ownZ;
    private int lastPush = -1000, pushes;

    /**
     * The first hit throws a character back in full; hit again before it has recovered, it braces itself. Otherwise
     * blasts that push hard keep an opponent in the air for the whole fight, unable to do anything. Damage is the same.
     */
    private void brace() {
        double x = motionX - ownX, y = motionY - ownY, z = motionZ - ownZ;
        if (ticksExisted < 2 || CombatTuning.braceTicks <= 0 || !(x * x + y * y + z * z >= HARD_PUSH * HARD_PUSH)) {
            return;
        }
        pushes = ticksExisted - lastPush <= CombatTuning.braceTicks ? pushes + 1 : 0;
        lastPush = ticksExisted;
        if (pushes > 0) {
            double keep = pushes == 1 ? SECOND_PUSH : LATER_PUSH;
            motionX = ownX + x * keep;
            motionY = ownY + y * keep;
            motionZ = ownZ + z * keep;
        }
    }

    /**
     * Vanilla only advances the arm swing of players and {@code EntityMob}s. Without this a character's first punch
     * would never end: no punch animation, and opponents would see it swinging at them forever.
     */
    @Override
    public void onLivingUpdate() {
        updateArmSwingProgress();
        super.onLivingUpdate();
    }

    /**
     * Fisk aims beams, projectiles, gadgets and guns along the look vector: turn body, head and pitch to the target.
     */
    public void faceEntity(Entity target) {
        faceEntity(target, 0.0D);
    }

    /** As {@link #faceEntity(Entity)}, aiming {@code extraY} blocks higher (e.g. for an arrow's drop). */
    public void faceEntity(Entity target, double extraY) {
        double dx = target.posX - posX;
        double dy = target.boundingBox.minY + target.height * 0.6D + extraY - (posY + getEyeHeight());
        double dz = target.posZ - posZ;
        double horiz = MathHelper.sqrt_double(dx * dx + dz * dz);
        float yaw = (float) (Math.atan2(dz, dx) * 180.0D / Math.PI) - 90.0F;
        rotationYaw = rotationYawHead = renderYawOffset = yaw;
        rotationPitch = (float) -(Math.atan2(dy, horiz) * 180.0D / Math.PI);
    }

    /** In a fight on foot the character may walk sideways and backwards; vanilla mobs only walk forwards. */
    @Override
    public void moveEntityWithHeading(float strafe, float forward) {
        if (!worldObj.isRemote && flight.isFlying()) {
            flyAlong();
        } else if (!worldObj.isRemote && combat.mover.isSteering()) {
            super.moveEntityWithHeading(combat.mover.strafe(), combat.mover.forward());
        } else {
            super.moveEntityWithHeading(strafe, forward);
        }
    }

    /**
     * Flight moves by the flight controller's motion alone: no gravity, and only sideways drag. Fisk replaces this step
     * for whoever has its FLYING flag with a player's hover, which lifts but hardly ever sinks; two characters fighting
     * in the air rose without end that way.
     */
    private void flyAlong() {
        moveEntity(motionX, motionY, motionZ);
        motionX *= 0.91D;
        motionZ *= 0.91D;
        prevLimbSwingAmount = limbSwingAmount;
        double dx = posX - prevPosX, dz = posZ - prevPosZ;
        float moved = Math.min(1.0F, MathHelper.sqrt_double(dx * dx + dz * dz) * 4.0F);
        limbSwingAmount += (moved - limbSwingAmount) * 0.4F;
        limbSwing += limbSwingAmount;
    }

    private static final float MAX_AIM_PITCH_STEP = 18.0F;

    /**
     * Keeps facing {@code target} for a while (a beam, a wind-up, a raised shield): the head turns, it doesn't snap.
     */
    public void aimAt(Entity target) {
        faceEntity(target);
        float step = rotationPitch - prevRotationPitch; // from what was shown last tick
        rotationPitch = prevRotationPitch + Math.max(-MAX_AIM_PITCH_STEP, Math.min(MAX_AIM_PITCH_STEP, step));
    }

    private int appliedRevision = -1;
    private Alignment appliedAlignment;
    /** Max health chosen on the spawner's Spawn tab for this character, or 0 to follow the world setting. */
    private int customHealth;

    /** Chance (percent) to drop the suit on death, fixed when the character was spawned; 0 = never. */
    private int suitDropChance;

    public int getSuitDropChance() {
        return suitDropChance;
    }

    public void setSuitDropChance(int percent) {
        suitDropChance = CompanionSettings.clampPercent(percent);
    }

    public int getCustomHealth() {
        return customHealth;
    }

    /** Fixes this character's max health (0 = follow the world setting); applied on the next tick. */
    public void setCustomHealth(int health) {
        customHealth = health > 0 ? CompanionSettings.clampHealth(health) : 0;
        appliedRevision = -1;
    }

    /**
     * The world's detection range and max health for this character's side (Settings tab). Re-applied when the
     * settings or the alignment change. Health keeps its share of the maximum, so a full-health character stays full.
     */
    private void applyWorldSettings() {
        CompanionSettings settings = CompanionSettings.get(worldObj);
        Alignment alignment = getAlignment();
        if (settings.revision == appliedRevision && alignment == appliedAlignment) {
            return;
        }
        appliedRevision = settings.revision;
        appliedAlignment = alignment;
        boolean hero = alignment == Alignment.HERO;
        getEntityAttribute(SharedMonsterAttributes.followRange).setBaseValue(settings.range(hero));
        double max = customHealth > 0 ? customHealth : settings.health(hero);
        IAttributeInstance health = getEntityAttribute(SharedMonsterAttributes.maxHealth);
        if (health.getBaseValue() != max) {
            float share = getMaxHealth() > 0.0F ? getHealth() / getMaxHealth() : 1.0F;
            health.setBaseValue(max);
            setHealth(Math.max(1.0F, share * getMaxHealth()));
        }
    }

    /** Fisk only resizes players, so scale this mob's hitbox from the synced scale var on both sides. */
    private void applyScale() {
        float scale = Vars.SCALE.get(this);
        if (scale != appliedScale) {
            appliedScale = scale;
            setSize(0.6F * scale, 1.8F * scale);
        }
    }

    public SpeedController getSpeed() {
        return speed;
    }

    public WebController getWeb() {
        return web;
    }

    public CombatBrain getCombat() {
        return combat;
    }

    public ShieldController getShield() {
        return shield;
    }

    /** Synced for the renderer: blocking with an item shield (Captain America's raised-shield arm pose). */
    public boolean isBlockingWithItem() {
        return dataWatcher.getWatchableObjectByte(DW_BLOCKING) != 0;
    }

    public void setBlockingFlag(boolean blocking) {
        if (isBlockingWithItem() != blocking) {
            dataWatcher.updateObject(DW_BLOCKING, (byte) (blocking ? 1 : 0));
        }
    }

    /** Id of the arrow on the bow the character is drawing, or -1. Synced for the renderer. */
    public int getDrawnArrow() {
        return dataWatcher.getWatchableObjectByte(DW_DRAWN_ARROW) - 1;
    }

    public void setDrawnArrow(int arrowId) {
        if (getDrawnArrow() != arrowId) {
            dataWatcher.updateObject(DW_DRAWN_ARROW, (byte) (arrowId + 1));
        }
    }

    /** Client: ticks until the string is fully back, and how long the arms stay up after the shot. */
    private static final float FULL_DRAW_TICKS = 14.0F;
    private static final int FOLLOW_THROUGH_TICKS = 8;
    private int drawTicks, bowArmTicks;

    private void tickBowPose() {
        if (getDrawnArrow() >= 0) {
            ++drawTicks;
            bowArmTicks = FOLLOW_THROUGH_TICKS;
        } else {
            drawTicks = 0;
            if (bowArmTicks > 0) --bowArmTicks;
        }
    }

    /** Client: arms raised with the bow, drawing or just after the shot. */
    public boolean isAimingBow() {
        ItemStack held = getHeldItem();
        return bowArmTicks > 0 && held != null && held.getItem() instanceof ItemCompoundBow;
    }

    /** Client: how far the string is pulled back, 0 to 1. */
    public float getBowPull(float partialTicks) {
        return drawTicks <= 0 ? 0.0F : Math.min(1.0F, (drawTicks - 1 + partialTicks) / FULL_DRAW_TICKS);
    }

    public WeaponController getWeapons() {
        return weapons;
    }

    public SizeController getSize() {
        return size;
    }

    /** Re-equips the configured suit if a piece broke or the hero key changed while unloaded. */
    private void restoreSuitIfMissing() {
        if (wornSuit == null && ticksExisted % 20 == 0) {
            HeroIteration iter = FiskBridge.lookup(getHeroKey());
            if (iter != null) {
                FiskBridge.equip(this, iter);
            }
        }
    }

    // ---- configuration ----

    public String getHeroKey() {
        return dataWatcher.getWatchableObjectString(DW_HERO);
    }

    public void setHero(HeroIteration iter) {
        dataWatcher.updateObject(DW_HERO, FiskBridge.keyOf(iter));
        FiskBridge.equip(this, iter);
        wornSuit = FiskBridge.computeWornSuit(this);
        powers.reset();
        shield.reset();
        combat.forget();
        web.stop();
        setHealth(getMaxHealth());
    }

    /** Client-only preview (configurator GUI): wear the suit without syncing anything or touching the AI. */
    public void showSuit(HeroIteration iter) {
        FiskBridge.equip(this, iter);
        wornSuit = FiskBridge.computeWornSuit(this);
    }

    /**
     * Client-only preview tick for the never-spawned stand-in: advances Fisk's data vars locally (each interpolated
     * timer's previous value catches up), as Fisk does for real non-player entities. Without it, renderers that read
     * interpolated transformation timers (Mk50/Mk85 nanites) draw the suit half-built. Deliberately not the suit tick
     * or {@code data.onUpdate}: those can sync over the network, and this entity's id means nothing to the server.
     */
    public void tickPreview() {
        ++ticksExisted;
        if (suitScriptBroken) {
            return;
        }
        try {
            wornSuit = FiskBridge.computeWornSuit(this);
            FiskBridge.updateDataLocally(this);
        } catch (RuntimeException e) {
            suitScriptBroken = true;
            reportScriptError("preview", e);
        }
    }

    public Alignment getAlignment() {
        return Alignment.byId(dataWatcher.getWatchableObjectByte(DW_ALIGNMENT));
    }

    public void setAlignment(Alignment alignment) {
        if (alignment != getAlignment()) {
            dataWatcher.updateObject(DW_ALIGNMENT, (byte) alignment.ordinal());
            setAttackTarget(null);
            setRevengeTarget(null);
            powers.reset();
            combat.forget();
        }
    }

    public UUID getOwnerId() {
        String s = dataWatcher.getWatchableObjectString(DW_OWNER);
        try {
            return s.isEmpty() ? null : UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public void setOwnerId(UUID id) {
        dataWatcher.updateObject(DW_OWNER, id != null ? id.toString() : "");
    }

    /** The owning player if a HERO and the owner is in this world, else null. Villains have no owner. */
    public EntityPlayer getOwner() {
        UUID id = getOwnerId();
        if (id == null || getAlignment() != Alignment.HERO) {
            return null;
        }
        for (Object o : worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) o;
            if (id.equals(player.getUniqueID())) {
                return player;
            }
        }
        return null;
    }

    public BaseSkin getSkin() {
        return BaseSkin.byName(dataWatcher.getWatchableObjectString(DW_SKIN));
    }

    /** Name of the player whose skin {@link BaseSkin#PLAYER} shows (whoever spawned or last configured it). */
    public String getSkinPlayer() {
        return dataWatcher.getWatchableObjectString(DW_SKIN_PLAYER);
    }

    public void setSkin(BaseSkin skin, String playerName) {
        dataWatcher.updateObject(DW_SKIN, skin.name());
        if (playerName != null) {
            dataWatcher.updateObject(DW_SKIN_PLAYER, playerName);
        }
    }

    public boolean isSitting() {
        return dataWatcher.getWatchableObjectByte(DW_SITTING) != 0;
    }

    public void setSitting(boolean sitting) {
        dataWatcher.updateObject(DW_SITTING, (byte) (sitting ? 1 : 0));
        if (sitting) {
            getNavigator().clearPathEntity();
        }
    }

    // ---- interaction ----

    @Override
    protected boolean interact(EntityPlayer player) {
        ItemStack held = player.getCurrentEquippedItem();
        if (held != null && held.getItem() instanceof ItemHeroConfigurator) {
            if (worldObj.isRemote) {
                FiskCompanions.proxy.openConfigurator(this);
            }
            return true;
        }
        if (held == null && player.isSneaking()
            && player.getUniqueID()
                .equals(getOwnerId())
            && getAlignment() == Alignment.HERO) {
            if (!worldObj.isRemote) {
                setSitting(!isSitting());
                player.addChatMessage(
                    new ChatComponentTranslation(
                        isSitting() ? "fiskcompanions.msg.stay" : "fiskcompanions.msg.follow",
                        getCommandSenderName()));
            }
            return true;
        }
        return super.interact(player);
    }

    // ---- combat ----

    @Override
    public boolean attackEntityAsMob(Entity target) {
        // Base damage only: for a suited non-player attacker Fisk cancels this hit and re-applies it through its own
        // punch system (SHHelper.attackEntityMelee, with the hero's punchDamage), so `hit` is false even when it lands.
        float damage = (float) getEntityAttribute(SharedMonsterAttributes.attackDamage).getAttributeValue();
        swingItem();
        powers.record("melee");
        EntityDragon dragon = FiskBridge.dragonOf(target);
        if (dragon != null) {
            // The dragon ignores mob hits, and Fisk's punch re-application never sees it: deal the punch ourselves.
            boolean head = boundingBox.expand(1.0D, 1.5D, 1.0D)
                .intersectsWith(dragon.dragonPartHead.boundingBox);
            boolean landed = FiskBridge.damageDragon(dragon, this, FiskBridge.punchDamage(this, damage), head);
            if (landed) {
                powers.record("dragon-hit");
            }
            return landed;
        }
        boolean hit;
        try {
            hit = target.attackEntityFrom(DamageSource.causeMobDamage(this), damage);
        } catch (RuntimeException e) {
            reportScriptError("melee", e); // a suit script in Fisk's damage handlers
            return false;
        }
        if (hit) {
            float yaw = rotationYaw * (float) Math.PI / 180.0F;
            target.addVelocity(-MathHelper.sin(yaw) * 0.4D, 0.1D, MathHelper.cos(yaw) * 0.4D);
        }
        return hit;
    }

    private static final int GRUDGE_TICKS = 600;
    /** Someone this character fights back against despite being "on the same team" (see the friendly-fire rules). */
    private UUID grudgeId;
    private int grudgeUntil;

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        Entity attacker = source.getEntity();
        boolean grudge = false;
        if (!worldObj.isRemote && attacker instanceof EntityLivingBase && attacker != this) {
            CompanionSettings rules = CompanionSettings.get(worldObj);
            if (attacker instanceof EntityFiskHero && ((EntityFiskHero) attacker).getAlignment() == getAlignment()) {
                if (!rules.allyFriendlyFire) {
                    return false; // an ally's stray hit or blast: no damage, no infighting
                }
                grudge = true;
            } else if (attacker instanceof EntityPlayer && rules.fightBackPlayers
                && !((EntityPlayer) attacker).capabilities.isCreativeMode) {
                    grudge = true;
                }
        }
        if (!worldObj.isRemote) {
            combat.hurtBy(attacker);
            if (shield.isBlockingWithItem() && getHeldItem() != null) {
                FiskBridge.Block block = FiskBridge.blockWithItem(this, source, amount, getHeldItem());
                if (block == FiskBridge.Block.BLOCKED) {
                    tellBlocked(attacker);
                    if (grudge) {
                        holdGrudge(attacker);
                    }
                    return false;
                }
            }
        }
        try {
            if (!super.attackEntityFrom(source, amount)) {
                if (shield.isBlocking()) {
                    tellBlocked(attacker);
                    if (grudge) {
                        holdGrudge(attacker); // a suit shield blocked it: still counts as an attack
                    }
                }
                return false;
            }
        } catch (RuntimeException e) {
            reportScriptError("damage", e); // a suit script in Fisk's damage handlers
            return false;
        }
        powers.onHurt();
        if (grudge) {
            holdGrudge(attacker);
        }
        return true;
    }

    private static void tellBlocked(Entity attacker) {
        if (attacker instanceof EntityFiskHero) {
            ((EntityFiskHero) attacker).combat.memory.blocked(attacker.ticksExisted);
        }
    }

    private void holdGrudge(Entity attacker) {
        grudgeId = attacker.getUniqueID();
        grudgeUntil = ticksExisted + GRUDGE_TICKS;
        setAttackTarget((EntityLivingBase) attacker);
    }

    private boolean holdsGrudge(Entity other) {
        return grudgeId != null && ticksExisted < grudgeUntil && grudgeId.equals(other.getUniqueID());
    }

    /**
     * Vanilla mobs never target creepers or ghasts ({@code EntityLiving.canAttackClass}), so heroes ignored them.
     * Who is an enemy is decided by the target tasks and {@link #isOnSameTeam}; any class may be fought.
     */
    @Override
    public boolean canAttackClass(Class<? extends Entity> type) {
        return true;
    }

    /**
     * Every target source (AI tasks, owner assist, guard, Fisk code) ends here: never target someone on our side
     * unless they earned a grudge under the friendly-fire settings.
     */
    @Override
    public void setAttackTarget(EntityLivingBase target) {
        super.setAttackTarget(target != null && isOnSameTeam(target) ? null : target);
    }

    @Override
    public boolean isOnSameTeam(EntityLivingBase other) {
        if (holdsGrudge(other)) {
            return false;
        }
        if (other instanceof EntityFiskHero) {
            return ((EntityFiskHero) other).getAlignment() == getAlignment();
        }
        if (getAlignment() == Alignment.HERO && other instanceof EntityPlayer) {
            return true; // heroes never fight players
        }
        return super.isOnSameTeam(other);
    }

    // ---- staying out of walls ----

    private static final int STUCK_TICKS = 10;
    private static final int UNSTUCK_RADIUS = 8;
    private int embeddedTicks;

    /** True if this character's hitbox, at its current size, overlaps solid blocks. */
    public boolean isEmbedded() {
        return !worldObj.func_147461_a(boundingBox.contract(0.05D, 0.05D, 0.05D))
            .isEmpty();
    }

    /** True if this character's hitbox, at its current size, fits with its feet at (x, y, z). */
    public boolean fitsAt(double x, double y, double z) {
        double hw = width / 2.0D;
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(x - hw, y, z - hw, x + hw, y + height, z + hw)
            .contract(0.05D, 0.05D, 0.05D);
        return worldObj.func_147461_a(box)
            .isEmpty() && !worldObj.isAnyLiquid(box);
    }

    private boolean standable(int x, int y, int z) {
        return World.doesBlockHaveSolidTopSurface(worldObj, x, y - 1, z) && fitsAt(x + 0.5D, y, z + 0.5D);
    }

    /**
     * Moves next to {@code anchor} on a spot where the whole (possibly grown) hitbox fits, nearest first and not right
     * on top of it. Returns false if there is none within 3 blocks.
     */
    public boolean teleportNear(Entity anchor) {
        int ax = MathHelper.floor_double(anchor.posX);
        int ay = MathHelper.floor_double(anchor.boundingBox.minY);
        int az = MathHelper.floor_double(anchor.posZ);
        for (int r = 2; r <= 3; ++r) {
            for (int dy : new int[] { 0, 1, -1, 2 }) {
                for (int dx = -r; dx <= r; ++dx) {
                    for (int dz = -r; dz <= r; ++dz) {
                        if ((Math.abs(dx) == r || Math.abs(dz) == r) && standable(ax + dx, ay + dy, az + dz)) {
                            moveTo(ax + dx + 0.5D, ay + dy, az + dz + 0.5D);
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private void moveTo(double x, double y, double z) {
        setLocationAndAngles(x, y, z, rotationYaw, rotationPitch);
        motionX = motionY = motionZ = 0.0D;
        getNavigator().clearPathEntity();
    }

    /**
     * Vanilla never pushes a mob out of blocks. A character can end up inside them by growing (Hulk, Hulkbuster) or a
     * size script under a low ceiling, or by being knocked into a wall: after half a second, step to the nearest spot
     * where the hitbox fits, or back to the owner.
     */
    private void unstickFromBlocks() {
        if (!isEmbedded()) {
            embeddedTicks = 0;
            return;
        }
        if (++embeddedTicks < STUCK_TICKS) {
            return;
        }
        embeddedTicks = 0;
        int bx = MathHelper.floor_double(posX);
        int by = MathHelper.floor_double(boundingBox.minY);
        int bz = MathHelper.floor_double(posZ);
        for (int r = 1; r <= UNSTUCK_RADIUS; ++r) {
            for (int dy = -1; dy <= Math.min(r, 4); ++dy) {
                for (int dx = -r; dx <= r; ++dx) {
                    for (int dz = -r; dz <= r; ++dz) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r && Math.abs(dy) != r) continue;
                        int x = bx + dx, y = by + dy, z = bz + dz;
                        boolean ok = flight.isFlying() ? fitsAt(x + 0.5D, y, z + 0.5D) : standable(x, y, z);
                        if (ok) {
                            moveTo(x + 0.5D, y, z + 0.5D);
                            powers.record("unstuck");
                            return;
                        }
                    }
                }
            }
        }
        EntityPlayer owner = getOwner();
        if (owner != null && teleportNear(owner)) {
            powers.record("unstuck");
        }
    }

    @Override
    protected void fall(float distance) {
        if (!flight.isFlying() && !web.recentlyOnWeb()) {
            super.fall(distance * 0.25F); // suited characters shrug off most falls
        }
    }

    private static final float MIN_WEAR = 0.1F, MAX_WEAR = 0.4F;

    /**
     * Drops the whole suit with the chance this character was spawned with, each piece 10-40% worn. Replaces
     * vanilla's per-slot drops: those also let a Looting weapon drop pieces and held weapons at a chance of 0. Only
     * called for a real death with the doMobLoot rule on, so Remove all never drops anything.
     */
    @Override
    protected void dropEquipment(boolean recentlyHit, int looting) {
        if (rand.nextInt(100) >= suitDropChance) {
            return;
        }
        HeroIteration suit = FiskBridge.lookup(getHeroKey());
        if (suit == null) {
            return;
        }
        for (ItemStack piece : suit.createArmorStacks()) {
            if (piece != null) {
                float wear = MIN_WEAR + rand.nextFloat() * (MAX_WEAR - MIN_WEAR);
                piece.setItemDamage(Math.round(piece.getMaxDamage() * wear));
                entityDropItem(piece, 0.0F);
            }
        }
    }

    @Override
    public void setDead() {
        if (!worldObj.isRemote) {
            weapons.discardThrownShield(); // a shield in flight must not drop as a free item
            powers.getGrab()
                .release();
        }
        super.setDead();
    }

    @Override
    protected boolean canDespawn() {
        return false;
    }

    @Override
    public String getCommandSenderName() {
        if (hasCustomNameTag()) {
            return getCustomNameTag();
        }
        HeroIteration iter = FiskBridge.lookup(getHeroKey());
        return iter != null ? FiskBridge.displayName(iter)
            : StatCollector.translateToLocal("entity.fiskcompanions.FiskHero.name");
    }

    public PowerController getPowers() {
        return powers;
    }

    public FlightController getFlight() {
        return flight;
    }

    // ---- persistence ----

    @Override
    public void writeEntityToNBT(NBTTagCompound nbt) {
        super.writeEntityToNBT(nbt);
        nbt.setTag("FiskData", data.writeToNBT(new NBTTagCompound()));
        nbt.setString("Hero", getHeroKey());
        nbt.setByte("Alignment", (byte) getAlignment().ordinal());
        nbt.setString("Owner", dataWatcher.getWatchableObjectString(DW_OWNER));
        nbt.setBoolean("Sitting", isSitting());
        nbt.setString("Skin", getSkin().name());
        nbt.setString("SkinPlayer", getSkinPlayer());
        if (customHealth > 0) {
            nbt.setInteger("CustomHealth", customHealth);
        }
        nbt.setByte("SuitDropChance", (byte) suitDropChance);
    }

    @Override
    public void readEntityFromNBT(NBTTagCompound nbt) {
        super.readEntityFromNBT(nbt);
        data.readFromNBT(nbt.getCompoundTag("FiskData"));
        dataWatcher.updateObject(DW_HERO, nbt.getString("Hero"));
        dataWatcher.updateObject(DW_ALIGNMENT, nbt.getByte("Alignment"));
        dataWatcher.updateObject(DW_OWNER, nbt.getString("Owner"));
        setSitting(nbt.getBoolean("Sitting"));
        setSkin(BaseSkin.byName(nbt.getString("Skin")), nbt.getString("SkinPlayer"));
        setCustomHealth(nbt.getInteger("CustomHealth"));
        setSuitDropChance(nbt.getByte("SuitDropChance")); // spawned before this existed: 0, never
    }
}
