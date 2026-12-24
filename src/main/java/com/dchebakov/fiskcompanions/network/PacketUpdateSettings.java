package com.dchebakov.fiskcompanions.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentTranslation;

import com.dchebakov.fiskcompanions.CommonProxy;
import com.dchebakov.fiskcompanions.world.CompanionSettings;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Client → server: change the world's rules (singleplayer host or ops only). Values are clamped on the server. */
public class PacketUpdateSettings implements IMessage {

    private boolean fightBackPlayers;
    private boolean allyFriendlyFire;
    private int heroRange, villainRange, heroHealth, villainHealth, suitDropChance;

    public PacketUpdateSettings() {}

    public PacketUpdateSettings(boolean fightBackPlayers, boolean allyFriendlyFire, int heroRange, int villainRange,
        int heroHealth, int villainHealth, int suitDropChance) {
        this.fightBackPlayers = fightBackPlayers;
        this.allyFriendlyFire = allyFriendlyFire;
        this.heroRange = heroRange;
        this.villainRange = villainRange;
        this.heroHealth = heroHealth;
        this.villainHealth = villainHealth;
        this.suitDropChance = suitDropChance;
    }

    public static boolean canEdit(EntityPlayerMP player) {
        MinecraftServer server = MinecraftServer.getServer();
        return server != null && server.isSinglePlayer() || player.canCommandSenderUseCommand(2, "fiskcompanions");
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        fightBackPlayers = buf.readBoolean();
        allyFriendlyFire = buf.readBoolean();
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
        buf.writeShort(heroRange);
        buf.writeShort(villainRange);
        buf.writeShort(heroHealth);
        buf.writeShort(villainHealth);
        buf.writeByte(suitDropChance);
    }

    public static class Handler implements IMessageHandler<PacketUpdateSettings, IMessage> {

        @Override
        public IMessage onMessage(PacketUpdateSettings msg, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            if (!canEdit(player)) {
                player.addChatMessage(new ChatComponentTranslation("fiskcompanions.msg.no_permission"));
                return null;
            }
            CompanionSettings settings = CompanionSettings.get(player.worldObj);
            settings.set(msg.fightBackPlayers, msg.allyFriendlyFire);
            settings.setLimits(msg.heroRange, msg.villainRange, msg.heroHealth, msg.villainHealth);
            settings.setSuitDropChance(msg.suitDropChance);
            for (Object o : MinecraftServer.getServer()
                .getConfigurationManager().playerEntityList) {
                EntityPlayerMP p = (EntityPlayerMP) o;
                CommonProxy.network.sendTo(PacketSettingsSync.of(p), p);
            }
            return null;
        }
    }
}
