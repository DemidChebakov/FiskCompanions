package com.dchebakov.fiskcompanions.network;

import net.minecraft.entity.player.EntityPlayerMP;

import com.dchebakov.fiskcompanions.world.CompanionSettings;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Server → client: the world's rules and whether this player may change them (for the Settings tab). */
public class PacketSettingsSync implements IMessage {

    /** Last values received; read by the spawner GUI. */
    public static volatile boolean clientFightBackPlayers, clientAllyFriendlyFire, clientCanEdit;
    public static volatile int clientHeroRange = CompanionSettings.DEFAULT_RANGE,
        clientVillainRange = CompanionSettings.DEFAULT_RANGE, clientHeroHealth = CompanionSettings.DEFAULT_HEALTH,
        clientVillainHealth = CompanionSettings.DEFAULT_HEALTH, clientSuitDropChance;

    private boolean fightBackPlayers, allyFriendlyFire, canEdit;
    private int heroRange, villainRange, heroHealth, villainHealth, suitDropChance;

    public PacketSettingsSync() {}

    public static PacketSettingsSync of(EntityPlayerMP player) {
        CompanionSettings s = CompanionSettings.get(player.worldObj);
        PacketSettingsSync p = new PacketSettingsSync();
        p.fightBackPlayers = s.fightBackPlayers;
        p.allyFriendlyFire = s.allyFriendlyFire;
        p.canEdit = PacketUpdateSettings.canEdit(player);
        p.heroRange = s.heroRange;
        p.villainRange = s.villainRange;
        p.heroHealth = s.heroHealth;
        p.villainHealth = s.villainHealth;
        p.suitDropChance = s.suitDropChance;
        return p;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        fightBackPlayers = buf.readBoolean();
        allyFriendlyFire = buf.readBoolean();
        canEdit = buf.readBoolean();
        heroRange = buf.readShort();
        villainRange = buf.readShort();
        heroHealth = buf.readShort();
        villainHealth = buf.readShort();
        suitDropChance = buf.readByte();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeBoolean(fightBackPlayers);
        buf.writeBoolean(allyFriendlyFire);
        buf.writeBoolean(canEdit);
        buf.writeShort(heroRange);
        buf.writeShort(villainRange);
        buf.writeShort(heroHealth);
        buf.writeShort(villainHealth);
        buf.writeByte(suitDropChance);
    }

    public static class Handler implements IMessageHandler<PacketSettingsSync, IMessage> {

        @Override
        public IMessage onMessage(PacketSettingsSync msg, MessageContext ctx) {
            clientFightBackPlayers = msg.fightBackPlayers;
            clientAllyFriendlyFire = msg.allyFriendlyFire;
            clientCanEdit = msg.canEdit;
            clientHeroRange = msg.heroRange;
            clientVillainRange = msg.villainRange;
            clientHeroHealth = msg.heroHealth;
            clientVillainHealth = msg.villainHealth;
            clientSuitDropChance = msg.suitDropChance;
            return null;
        }
    }
}
